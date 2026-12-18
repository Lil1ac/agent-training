package com.agent.training.task.service;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.model.dto.PlatformModelBinding;
import com.agent.training.task.dto.GenericGradingConfig;
import com.agent.training.task.dto.GenericGradingPreview;
import com.agent.training.task.dto.PracticeTrial;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.TextNode;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import static com.agent.training.task.service.TaskConfigImportService.require;

/** 以题为单位保存后台任务。数据库只在领取、写检查点和关联草稿时加锁，长耗时操作由 Runner 在事务外执行。 */
@Service
@RequiredArgsConstructor
public class PracticeJobs {
    private final NamedParameterJdbcTemplate db;
    private final ObjectMapper json;
    private final GenericGradingService grading;
    private final PracticeTemplates drafts;
    private final TransactionTemplate transaction;

    public record Request(UUID requestId, String requirement, UUID modelId, UUID datasetId, Integer count,
                          Boolean autoRepair, UUID taskId) {}
    public record Job(UUID id, UUID requestId, int ordinal, int count, UUID taskId, String title, String status,
                      String stage, boolean stopping, int completed, int passed, int total, String message,
                      boolean generated, boolean repaired, boolean stale, OffsetDateTime updatedAt) {}
    public record Report(Job job, List<PracticeTrial.Answer> answers, List<PracticeTrial.Answer> retryAnswers,
                         String analysis) {}

    enum Stage { GENERATING, PREPARING, TESTING, REPAIRING, RETESTING }

    // 不对浏览器序列化检查点。报告只投影教师需要的结果，不返回生成提示词或内部试评凭据。
    static final class Progress {
        public UUID taskId;
        public String fingerprint;
        public GenericGradingService.TrialSnapshot snapshot;
        public GenericGradingConfig config;
        public String corpus;
        public PlatformModelBinding model;
        public PracticeAiService.Correction correction;
        public JsonNode spec;
        public List<PracticeTrial.Answer> answers = new ArrayList<>();
        public List<PracticeTrial.Answer> retryAnswers = new ArrayList<>();
        public String analysis;
        public JsonNode candidate;
        public boolean repaired;

        List<PracticeTrial.Answer> results(Stage stage) {
            return stage == Stage.RETESTING ? retryAnswers : answers;
        }
    }

    record Claim(UUID id, UUID owner, UUID lease, Request request, int ordinal, Stage stage, Progress data) {}

    private static final String FINGERPRINT = """
            encode(sha256(convert_to(jsonb_build_array(t.name,t.description,t.template_graph,t.reference_graph,
                t.generic_grading,t.workflow_mode,t.standard_step_protocol)::text,'UTF8')),'hex')
            """;
    private static final String JOB_COLUMNS = """
            j.id,j.request_id,j.ordinal,CAST(j.request->>'count' AS integer) AS batch_size,j.task_id,t.name,
                   j.status,j.stage,j.stop_requested,j.message,j.updated_at,j.request->>'taskId' IS NULL AS generated,
                   COALESCE((j.progress->>'repaired')::boolean,false) AS repaired,
                   COALESCE(jsonb_array_length(j.progress#>'{snapshot,grading,cases}'),0) AS total,
                   COALESCE(jsonb_array_length(v.answers),0) AS completed,
                   (SELECT count(*) FROM jsonb_array_elements(v.answers) a WHERE a#>>'{result,status}'='PASSED') AS passed,
                   j.task_id IS NOT NULL AND (t.id IS NULL OR j.progress->>'fingerprint' IS DISTINCT FROM
            """ + FINGERPRINT + """
                   ) AS stale
            FROM practice_authoring_job j
            LEFT JOIN task_repository t ON t.id=j.task_id AND t.deleted=0
            CROSS JOIN LATERAL (SELECT CASE WHEN j.stage='RETESTING' THEN j.progress->'retryAnswers'
                                        ELSE j.progress->'answers' END AS answers) v
            WHERE j.owner_id=:owner
            """;
    private static final String SUMMARY = "SELECT " + JOB_COLUMNS;

    public List<Job> submit(UUID owner, Request raw) {
        require(raw != null && raw.requestId() != null, "请提供本次出题的请求编号");
        int count = raw.count() == null ? 1 : raw.count();
        require(count >= 1 && count <= 5, "每次可生成 1 至 5 道题");
        boolean generating = raw.taskId() == null;
        if (generating) {
            require(raw.requirement() != null && !raw.requirement().isBlank() && raw.requirement().length() <= 2000,
                    "请输入 1 至 2000 字的出题需求");
            TaskConfigGraph.rejectSensitiveData(TextNode.valueOf(raw.requirement()));
        } else {
            require(count == 1 && raw.requirement() == null && raw.datasetId() == null && raw.modelId() == null
                    && !Boolean.TRUE.equals(raw.autoRepair()), "重新试评只接受已保存的题目");
        }
        var request = new Request(raw.requestId(), generating ? raw.requirement().strip() : null,
                raw.modelId(), raw.datasetId(), count, generating && !Boolean.FALSE.equals(raw.autoRepair()), raw.taskId());
        return transaction.execute(tx -> {
            var args = new MapSqlParameterSource("owner", owner).addValue("batch", request.requestId())
                    .addValue("request", grading.serialize(request));
            // 同一教师的重发请求和并发批量请求必须串行核算，重复投递不能产生第二份题目。
            lockOwner(owner);
            var existing = db.queryForList("""
                    SELECT request=CAST(:request AS jsonb) FROM practice_authoring_job
                    WHERE owner_id=:owner AND request_id=:batch
                    """, args, Boolean.class);
            if (existing.isEmpty()) {
                checkCapacity(owner, count);
                var p = new Progress();
                if (!generating) capture(p, request.taskId());
                args.addValue("task", p.taskId).addValue("state", grading.serialize(p))
                        .addValue("stage", generating ? "GENERATING" : "PREPARING");
                for (int n = 1; n <= count; n++) {
                    db.update("""
                            INSERT INTO practice_authoring_job(id,owner_id,request_id,ordinal,task_id,request,progress,stage,status)
                            VALUES (:id,:owner,:batch,:n,:task,CAST(:request AS jsonb),CAST(:state AS jsonb),:stage,'QUEUED')
                            """, args.addValue("id", UUID.randomUUID()).addValue("n", n));
                }
            } else if (existing.size() != count || existing.contains(false)) {
                throw new BusinessException(409, "此请求编号已用于另一份出题需求");
            }
            return db.query(SUMMARY + " AND j.request_id=:batch ORDER BY j.ordinal", args, this::job);
        });
    }

    private void lockOwner(UUID owner) {
        db.getJdbcTemplate().queryForObject("SELECT pg_advisory_xact_lock(hashtextextended(?, 17))", Object.class, owner.toString());
    }

    private void checkCapacity(UUID owner, int extra) {
        Integer n = db.queryForObject("""
                SELECT count(*) FROM practice_authoring_job WHERE owner_id=:owner AND status IN ('QUEUED','RUNNING')
                """, Map.of("owner", owner), Integer.class);
        if (n == null || n + extra > 10) throw new BusinessException(429, "待处理题目已达上限，请等待当前批次完成");
    }

    public List<Job> list(UUID owner, UUID task) {
        return db.query(SUMMARY + (task == null ? "" : " AND j.task_id=:task")
                        + " ORDER BY j.created_at DESC,j.ordinal LIMIT 30",
                new MapSqlParameterSource("owner", owner).addValue("task", task), this::job);
    }

    public Report detail(UUID owner, UUID id) {
        var rows = db.query("SELECT j.progress," + JOB_COLUMNS + " AND j.id=:id",
                Map.of("id", id, "owner", owner), (rs, row) -> {
                    var p = read(rs.getString("progress"), Progress.class);
                    return new Report(job(rs, row), p.answers, p.retryAnswers, p.analysis);
                });
        if (rows.isEmpty()) throw new BusinessException(404, "出题任务不存在");
        return rows.get(0);
    }

    private Job job(ResultSet rs, int i) throws SQLException {
        return new Job(rs.getObject("id", UUID.class), rs.getObject("request_id", UUID.class),
                rs.getInt("ordinal"), rs.getInt("batch_size"), rs.getObject("task_id", UUID.class),
                rs.getString("name"), rs.getString("status"), rs.getString("stage"), rs.getBoolean("stop_requested"),
                rs.getInt("completed"), rs.getInt("passed"), rs.getInt("total"), rs.getString("message"),
                rs.getBoolean("generated"), rs.getBoolean("repaired"), rs.getBoolean("stale"),
                rs.getObject("updated_at", OffsetDateTime.class));
    }

    public Job stop(UUID owner, UUID id) {
        db.update("""
                UPDATE practice_authoring_job SET stop_requested=(status='RUNNING'),
                    status=CASE WHEN status='RUNNING' THEN status ELSE 'CANCELLED' END,
                    updated_at=clock_timestamp()
                WHERE owner_id=:owner AND id=:id AND status IN ('QUEUED','RUNNING')
                """, Map.of("id", id, "owner", owner));
        return detail(owner, id).job();
    }

    public Job resume(UUID owner, UUID id) {
        return transaction.execute(tx -> {
            lockOwner(owner);
            var job = detail(owner, id).job();
            require(!job.stale(), "草稿已更改，请重新试评当前版本");
            if (List.of("CANCELLED", "UNKNOWN", "ERROR").contains(job.status())) {
                checkCapacity(owner, 1);
                db.update("""
                        UPDATE practice_authoring_job SET stop_requested=false,status='QUEUED',message=NULL,
                            updated_at=clock_timestamp()
                        WHERE owner_id=:owner AND id=:id AND status IN ('CANCELLED','ERROR','UNKNOWN')
                        """, Map.of("id", id, "owner", owner));
            }
            return detail(owner, id).job();
        });
    }

    Claim claim() {
        return transaction.execute(tx -> {
            // 崩溃时远端可能已收到了付费请求。清理失效租约，但只允许教师主动恢复未确认的一步。
            db.update("""
                    UPDATE practice_authoring_job SET status='UNKNOWN',lease_id=NULL,lease_until=NULL,
                        stop_requested=false,message='上一步结果未确认，继续会重新请求该步',updated_at=clock_timestamp()
                    WHERE status='RUNNING' AND lease_until < clock_timestamp()
                    """, Map.of());
            var rows = db.query("""
                    WITH ready AS (
                        SELECT j.id FROM practice_authoring_job j
                        WHERE j.status='QUEUED' AND NOT EXISTS (
                            SELECT 1 FROM practice_authoring_job p WHERE p.owner_id=j.owner_id AND
                            (p.status='RUNNING' OR p.status='QUEUED' AND (p.created_at,p.ordinal,p.id)<(j.created_at,j.ordinal,j.id)))
                        ORDER BY j.created_at,j.ordinal,j.id FOR UPDATE SKIP LOCKED LIMIT 1
                    )
                    UPDATE practice_authoring_job j SET status='RUNNING',lease_id=:lease,
                        lease_until=clock_timestamp()+interval '5 minutes',updated_at=clock_timestamp()
                    FROM ready WHERE j.id=ready.id RETURNING j.*
                    """, Map.of("lease", UUID.randomUUID()), (rs, index) -> new Claim(rs.getObject("id", UUID.class),
                    rs.getObject("owner_id", UUID.class), rs.getObject("lease_id", UUID.class),
                    read(rs.getString("request"), Request.class), rs.getInt("ordinal"), Stage.valueOf(rs.getString("stage")),
                    read(rs.getString("progress"), Progress.class)));
            return rows.isEmpty() ? null : rows.get(0);
        });
    }

    List<String> previous(Claim job) {
        return db.queryForList("""
                SELECT t.name FROM practice_authoring_job j JOIN task_repository t ON t.id=j.task_id
                WHERE j.owner_id=:owner AND j.request_id=:batch AND j.id<>:id AND t.deleted=0 ORDER BY j.ordinal
                """, Map.of("owner", job.owner(), "batch", job.request().requestId(), "id", job.id()), String.class);
    }

    void generated(Claim job, PracticeAiService.Proposal proposal, String corpus) {
        advance(job, Stage.PREPARING, p -> {
            var taskId = drafts.savePackage(proposal.draft(), job.owner());
            capture(p, taskId);
            p.model = proposal.model();
            p.spec = proposal.workflow();
            p.corpus = corpus;
        });
    }

    void correctFormat(Claim job, PracticeAiService.InvalidPlan failure) {
        // 只针对收到确定响应但结构不合规的情况修正一次。保留原模型绑定，原始无效响应不入库。
        advance(job, Stage.GENERATING, p -> p.correction =
                new PracticeAiService.Correction(failure.model, failure.getMessage()));
    }

    private void capture(Progress p, UUID id) {
        p.taskId = id;
        p.snapshot = grading.freezeTrial(id, null);
        p.fingerprint = fingerprint(id);
    }

    private String fingerprint(UUID id) {
        var values = db.queryForList("SELECT " + FINGERPRINT + " FROM task_repository t WHERE id=:id AND deleted=0",
                Map.of("id", id), String.class);
        return values.isEmpty() ? null : values.get(0);
    }

    void prepare(Claim job) {
        var p = job.data();
        var config = grading.pinResources(p.snapshot.grading());
        if (p.corpus != null && !p.corpus.equals(config.datasetRevision())) {
            throw new BusinessException(409, "出题期间共享知识库已更新，请核对资料后重新试评");
        }
        advance(job, Stage.TESTING, state -> state.config = config);
    }

    void repaired(Claim job, PracticeAiService.Repair proposal) {
        transaction.executeWithoutResult(tx -> {
            var stop = lock(job);
            var p = job.data();
            p.analysis = proposal.analysis();
            if (proposal.graph() == null || stop) {
                save(job, job.stage(), "REVIEW", "已保留原始参考图，请根据试评结果检查题目");
                return;
            }
            var snapshot = grading.freezeTrial(p.taskId, proposal.graph());
            if (!p.fingerprint.equals(fingerprint(p.taskId))) {
                save(job, job.stage(), "REVIEW", "草稿已更改，未覆盖教师编辑");
                return;
            }
            p.candidate = snapshot.reference();
            save(job, Stage.RETESTING, "QUEUED", null);
        });
    }

    boolean ready(Claim job) {
        return Boolean.TRUE.equals(transaction.execute(tx -> checkDispatch(job)));
    }

    // 领取到发送请求之间，用户仍可能停止或编辑题目。尚未发送的步骤不应消费额度或清除原有试评凭据。
    private boolean checkDispatch(Claim job) {
        if (lock(job)) {
            save(job, job.stage(), "CANCELLED", null);
            return false;
        }
        var p = job.data();
        if (p.taskId != null && !p.fingerprint.equals(fingerprint(p.taskId))) {
            save(job, job.stage(), "REVIEW", "草稿已更改，未继续运行旧版本");
            return false;
        }
        return true;
    }

    GenericGradingPreview.Receipt begin(Claim job, JsonNode graph, int index) {
        return transaction.execute(tx -> {
            if (!checkDispatch(job)) return null;
            var p = job.data();
            return PracticeTrials.begin(db, p.taskId, PracticeTrials.digest(json, graph, p.config, p.config.cases().get(index)));
        });
    }

    void recorded(Claim job, GenericGradingPreview.Receipt receipt, PracticeTrial.Answer answer) {
        transaction.executeWithoutResult(tx -> {
            var stop = lock(job);
            var p = job.data();
            var results = p.results(job.stage());
            String status = answer.result().path("status").asText();
            PracticeTrials.finish(db, p.taskId, new GenericGradingPreview.Completion(receipt, "PASSED".equals(status)));
            if (!List.of("PASSED", "FAILED").contains(status)) {
                save(job, job.stage(), "UNKNOWN", "本例未取得确定结果，已保留之前的进度。请检查资料或服务后再继续");
                return;
            }
            results.add(answer);
            if (results.size() < p.config.cases().size()) {
                save(job, job.stage(), stop ? "CANCELLED" : "QUEUED", null);
                return;
            }
            boolean passed = results.stream().allMatch(r -> "PASSED".equals(r.result().path("status").asText()));
            if (!p.fingerprint.equals(fingerprint(p.taskId))) {
                save(job, job.stage(), "REVIEW", "试评期间草稿已更改，请重新试评当前版本");
                return;
            }
            if (!passed && job.stage() == Stage.TESTING && job.request().autoRepair()) {
                save(job, Stage.REPAIRING, stop ? "CANCELLED" : "QUEUED", null);
            } else if (!passed || stop && job.stage() == Stage.RETESTING) {
                save(job, job.stage(), "REVIEW", job.stage() == Stage.RETESTING
                        ? "修正未采用，已保留原参考图" : "参考图未通过全部用例，请检查题目与解法");
            } else if (job.stage() == Stage.RETESTING && !applyRepair(job)) {
                save(job, job.stage(), "REVIEW", "草稿状态已更改，修正未写入");
            } else {
                save(job, job.stage(), "PASSED", "参考工作流通过全部用例");
            }
        });
    }

    private boolean applyRepair(Claim job) {
        var p = job.data();
        // 先在同一事务内核验凭据，再按原草稿内容和归属做条件写入。绝不改动题面、起始图、用例或发布快照。
        PracticeTrials.requirePassed(db, json, p.taskId, p.candidate, p.config);
        int n = db.update("""
                UPDATE task_repository t SET reference_graph=CAST(:graph AS jsonb), updated_at=clock_timestamp()
                WHERE id=:task AND deleted=0 AND publish_status='DRAFT' AND runtime_monitor_teacher_id=:owner
                AND :original =
                """ + FINGERPRINT, Map.of("graph", grading.serialize(p.candidate), "task", p.taskId,
                "owner", job.owner(), "original", p.fingerprint));
        if (n != 1) return false;
        p.fingerprint = fingerprint(p.taskId);
        p.repaired = true;
        return true;
    }

    private void advance(Claim job, Stage next, Consumer<Progress> change) {
        transaction.executeWithoutResult(tx -> {
            boolean stop = lock(job);
            change.accept(job.data());
            save(job, next, stop ? "CANCELLED" : "QUEUED", null);
        });
    }

    private boolean lock(Claim job) {
        var rows = db.queryForList("""
                SELECT stop_requested FROM practice_authoring_job WHERE id=:id AND lease_id=:lease
                   AND status='RUNNING' AND lease_until>clock_timestamp() FOR UPDATE
                """, Map.of("id", job.id(), "lease", job.lease()), Boolean.class);
        if (rows.isEmpty()) throw new BusinessException(409, "任务已失去领取资格");
        return rows.get(0);
    }

    private void save(Claim job, Stage stage, String status, String message) {
        var p = job.data();
        int n = db.update("""
                UPDATE practice_authoring_job SET task_id=:task,progress=CAST(:progress AS jsonb),stage=:stage,
                    status=:status,message=:message,lease_id=NULL,lease_until=NULL,stop_requested=false,updated_at=clock_timestamp()
                WHERE id=:id AND lease_id=:lease AND status='RUNNING'
                """, new MapSqlParameterSource("id", job.id()).addValue("task", p.taskId)
                .addValue("progress", grading.serialize(p)).addValue("stage", stage.name())
                .addValue("status", status).addValue("message", message).addValue("lease", job.lease()));
        if (n != 1) throw new BusinessException(409, "出题任务已更新");
    }

    void fail(Claim job, String status, String message) {
        // 失败事务可能已修改内存中的对象，只变更状态，不能用未提交的数据覆盖最后一次有效检查点。
        db.update("""
                UPDATE practice_authoring_job SET status=:status,message=:message,lease_id=NULL,
                    lease_until=NULL,stop_requested=false,updated_at=clock_timestamp()
                WHERE id=:id AND lease_id=:lease AND status='RUNNING'
                """, Map.of("id", job.id(), "lease", job.lease(), "status", status, "message", message));
    }

    private <T> T read(String raw, Class<T> type) {
        try {
            return json.readValue(raw, type);
        } catch (JsonProcessingException error) {
            throw new IllegalStateException("无法读取出题检查点", error);
        }
    }
}
