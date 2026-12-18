package com.agent.training.lab.core.evaluation;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.model.PageResult;
import com.agent.training.task.dto.PracticeProblem;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 复用交卷表和原卷评测。普通演练、公开测试以及未提交的试跑均不进入题库统计。 */
@Repository
@RequiredArgsConstructor
public class PracticeStore {
    private final NamedParameterJdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public record Ticket(String code, String title, String source, List<Integer> weights,
                         List<PracticeProblem.Sample> samples) {}
    public record Attempt(UUID runId, UUID taskId, UUID versionId, UUID userId, String code, String title,
                          String source, OffsetDateTime submittedAt, String status, int passed, int total, Integer score) {}
    public record CaseStats(UUID versionId, int index, String name, boolean sample, int weight,
                            long passed, long attempts) {}
    public record Progress(Attempt latest, Integer best, long attempts) {}
    public record Standing(long rank, String alias, boolean mine, long solved, long points) {}
    record Evidence(Attempt attempt, Ticket ticket, List<MeetingNotesEvaluation.Case> results, JsonNode graph) {}

    // 只对已结算且用例齐全的提交计分。用例按发布时的顺序关联权重，补评完成后各入口同时更新。
    private static final String SCORED = """
            SELECT r.id AS run_id, r.user_id, r.task_id, r.task_version_id, r.run_sequence, s.submitted_at,
                   s.practice->>'code' AS code, s.practice->>'title' AS title, s.practice->>'source' AS source,
                   e.status, counts.passed, counts.total,
                   CASE WHEN e.status IN ('PASSED','FAILED') AND e.total_cases=counts.total
                             AND jsonb_array_length(e.case_results)=counts.total
                        THEN (100*counts.earned/NULLIF(counts.possible,0))::integer END AS score
            """;
    private static final String SOURCES = """
              FROM lab_workflow_submission s JOIN lab_workflow_run r ON r.id=s.submitted_run_id
              JOIN lab_workflow_evaluation e ON e.submitted_run_id=r.id
            """;
    private static final String WEIGHT = """
              CROSS JOIN LATERAL (
                SELECT COUNT(*) AS total,
                       COUNT(*) FILTER (WHERE test.ok) AS passed,
                       SUM(test.weight) AS possible,
                       SUM(CASE WHEN test.ok THEN test.weight ELSE 0 END) AS earned
                  FROM (SELECT w.value::int AS weight, (e.case_results->(w.idx::int-1)->>'status')='PASSED' AS ok
                          FROM jsonb_array_elements_text(s.practice->'weights') WITH ORDINALITY w(value,idx)) test
              ) counts
            """;
    private static final String WHERE = """
             WHERE s.practice IS NOT NULL AND r.exam_id IS NULL AND r.mode='experiment' AND e.evaluation_type='GENERIC'
            """;

    void submit(UUID run, Ticket ticket) {
        try {
            jdbc.update("""
                    INSERT INTO lab_workflow_submission(submitted_run_id,practice)
                    VALUES (:run,CAST(:practice AS jsonb)) ON CONFLICT (submitted_run_id) DO NOTHING
                    """, Map.of("run", run, "practice", mapper.writeValueAsString(ticket)));
        } catch (JsonProcessingException error) {
            throw new BusinessException("bad_practice", "题面快照无法保存");
        }
    }

    private static Attempt attempt(ResultSet row) throws SQLException {
        return new Attempt(row.getObject("run_id", UUID.class), row.getObject("task_id", UUID.class),
                row.getObject("task_version_id", UUID.class), row.getObject("user_id", UUID.class),
                row.getString("code"), row.getString("title"), row.getString("source"),
                row.getObject("submitted_at", OffsetDateTime.class), row.getString("status"), row.getInt("passed"),
                row.getInt("total"), row.getObject("score", Integer.class));
    }

    public PageResult<Attempt> history(UUID user, UUID task, int page, int size) {
        if (user == null && task == null) throw new BusinessException(400, "请指定题目或学员");
        checkPage(page, size);
        var params = new java.util.HashMap<String, Object>();
        String filter = WHERE;
        if (user != null) { filter += " AND r.user_id=:user"; params.put("user", user); }
        if (task != null) { filter += " AND r.task_id=:task"; params.put("task", task); }
        params.put("size", size);
        params.put("offset", (long) (page - 1) * size);
        var total = jdbc.queryForObject("SELECT COUNT(*) " + SOURCES + filter, params, Long.class);
        var rows = jdbc.query(SCORED + SOURCES + WEIGHT + filter
                        + " ORDER BY s.submitted_at DESC, r.run_sequence DESC, r.id LIMIT :size OFFSET :offset",
                params, (rs, i) -> attempt(rs));
        return new PageResult<>(rows, total == null ? 0 : total, page, size);
    }

    /** 仅供教师查看。用例名称和顺序来自提交时的版本，试跑、未结算或缺少用例的原卷不参与统计。 */
    public List<CaseStats> caseStats(UUID task) {
        return jdbc.query("""
                SELECT r.task_version_id, c.ordinal::int - 1 AS idx, c.item->>'name' AS name,
                       (s.practice->'samples') @> jsonb_build_array(jsonb_build_object('index', c.ordinal - 1)) AS sample,
                       (s.practice->'weights'->>(c.ordinal::int - 1))::int AS weight,
                       COUNT(*) FILTER (WHERE c.item->>'status'='PASSED') AS passed, COUNT(*) AS attempts
                """ + SOURCES + """
                  CROSS JOIN LATERAL jsonb_array_elements(e.case_results) WITH ORDINALITY c(item, ordinal)
                """ + WHERE + """
                   AND r.task_id=:task AND e.status IN ('PASSED','FAILED')
                   AND jsonb_array_length(e.case_results)=e.total_cases
                   AND jsonb_array_length(s.practice->'weights')=e.total_cases
                 GROUP BY 1,2,3,4,5 ORDER BY 1,2
                """, Map.of("task", task), (row, i) -> new CaseStats(row.getObject("task_version_id", UUID.class),
                row.getInt("idx"), row.getString("name"), row.getBoolean("sample"), row.getInt("weight"),
                row.getLong("passed"), row.getLong("attempts")));
    }

    public List<Progress> progress(UUID user) {
        return jdbc.query("WITH attempts AS (" + SCORED + SOURCES + WEIGHT + WHERE + """
                     AND r.user_id=:user)
                SELECT DISTINCT ON (task_version_id) *, MAX(score) OVER (PARTITION BY task_version_id) AS best,
                       COUNT(*) OVER (PARTITION BY task_version_id) AS attempts
                  FROM attempts ORDER BY task_version_id, submitted_at DESC, run_sequence DESC
                """, Map.of("user", user), (row, index) ->
                new Progress(attempt(row), row.getObject("best", Integer.class), row.getLong("attempts")));
    }

    public PageResult<Standing> standings(UUID user, List<UUID> versions, int page, int size) {
        checkPage(page, size);
        if (versions.isEmpty()) return new PageResult<>(List.of(), 0, page, size);
        var params = Map.of("user", user, "versions", versions, "offset", (long) (page - 1) * size, "size", size);
        String filter = WHERE + " AND r.task_version_id IN (:versions) AND e.status IN ('PASSED','FAILED')";
        var total = jdbc.queryForObject("SELECT COUNT(DISTINCT r.user_id) " + SOURCES + filter, params, Long.class);
        var rows = jdbc.query("WITH attempts AS (" + SCORED + SOURCES + WEIGHT + filter + """
                ), best AS (
                  SELECT user_id, task_version_id, MAX(score) AS score FROM attempts
                   WHERE score IS NOT NULL GROUP BY user_id,task_version_id
                ), totals AS (
                  SELECT user_id, COUNT(*) FILTER (WHERE score=100) AS solved, SUM(score) AS points
                    FROM best GROUP BY user_id
                )
                SELECT RANK() OVER (ORDER BY solved DESC,points DESC) AS pos, solved, points,
                       user_id=:user AS mine, upper(left(md5('practice/'||user_id::text),8)) AS alias
                  FROM totals ORDER BY pos, user_id LIMIT :size OFFSET :offset
                """, params, (row, i) -> new Standing(row.getLong("pos"), row.getString("alias"),
                row.getBoolean("mine"), row.getLong("solved"), row.getLong("points")));
        return new PageResult<>(rows, total == null ? 0 : total, page, size);
    }

    UUID previous(UUID user, UUID run) {
        return jdbc.query("""
                SELECT r.id FROM lab_workflow_run r
                  JOIN lab_workflow_submission s ON s.submitted_run_id=r.id
                  JOIN lab_workflow_run current_run ON current_run.id=:run
                  JOIN lab_workflow_submission latest ON latest.submitted_run_id=current_run.id
                 WHERE r.user_id=:user AND current_run.user_id=:user AND r.task_id=current_run.task_id
                   AND r.task_version_id=current_run.task_version_id AND s.practice IS NOT NULL
                   AND (s.submitted_at,r.run_sequence)<(latest.submitted_at,current_run.run_sequence)
                 ORDER BY s.submitted_at DESC, r.run_sequence DESC LIMIT 1
                """, Map.of("run", run, "user", user), (rs, i) -> rs.getObject(1, UUID.class))
                .stream().findFirst().orElse(null);
    }

    Evidence own(UUID user, UUID run) {
        // 在同一数据库快照读取原图和评测。按登录用户过滤后才反序列化，错误时绝不返回原始 JSON。
        return jdbc.query(SCORED + ", s.practice, e.case_results, r.graph_data " + SOURCES + WEIGHT + WHERE
                + " AND r.user_id=:user AND r.id=:run", Map.of("user", user, "run", run), (row, index) -> {
            try {
                var ticket = mapper.readValue(row.getString("practice"), Ticket.class);
                var results = mapper.readValue(row.getString("case_results"), MeetingNotesEvaluation.Case[].class);
                return new Evidence(attempt(row), ticket, List.of(results), mapper.readTree(row.getString("graph_data")));
            } catch (JsonProcessingException failure) {
                throw new BusinessException("bad_attempt", "该提交快照无法读取");
            }
        }).stream().findFirst().orElseThrow(() -> new BusinessException(404, "未找到这次提交"));
    }

    private static void checkPage(int page, int size) {
        if (page < 1 || size < 1 || size > 100) throw new BusinessException(400, "分页参数无效");
    }
}
