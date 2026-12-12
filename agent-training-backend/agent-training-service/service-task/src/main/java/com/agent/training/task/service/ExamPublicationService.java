package com.agent.training.task.service;

import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.model.PageResult;
import com.agent.training.task.dto.ExamDefinition;
import com.agent.training.task.dto.ExamDefinition.*;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.*;

@Service
public class ExamPublicationService {
    private final JdbcTemplate db;

    public ExamPublicationService(JdbcTemplate db) {
        this.db = db;
    }

    public record Item(UUID taskId, int maxPoints) {}

    /** 新入口只接收公开测试的内容。名单制旧客户端有独立的退役入口。 */
    public record Publish(String title, List<Item> questions) {}

    @Transactional
    public UUID publish(UUID teacher, Publish p) {
        if (p == null
                || p.title() == null
                || p.title().isBlank()
                || p.title().strip().length() > 160)
            throw new BusinessException(400, "请填写 1 至 160 字的测试名称");
        if (p.questions() == null || p.questions().isEmpty() || p.questions().size() > 100)
            throw new BusinessException(400, "每份测试可选 1 至 100 道题");
        UUID exam = UUID.randomUUID();
        db.update(
                "INSERT INTO task_exam(id,owner_id,title,starts_at,public_test)"
                    + " VALUES(?,?,?,clock_timestamp(),true)",
                exam,
                teacher,
                p.title().strip());
        Set<UUID> seen = new HashSet<>();
        for (int i = 0; i < p.questions().size(); i++) {
            Item item = p.questions().get(i);
            if (item == null
                    || item.taskId() == null
                    || !seen.add(item.taskId())
                    || item.maxPoints() < 1
                    || item.maxPoints() > 1000) {
                throw new BusinessException(400, "试题不得重复，每题分值须在 1 到 1000 之间");
            }
            // 只接受已公开的通用判题任务，使用同一条语句冻结当时可见的版本与名称。
            if (db.update(
                            """
                    INSERT INTO task_exam_question(exam_id,task_id,version_id,title,ordinal,max_points)
                    SELECT ?,t.id,v.id,v.snapshot->>'name',?,? FROM task_repository t
                    JOIN task_publication v ON v.id=t.published_version_id AND v.task_id=t.id
                    WHERE t.id=? AND t.deleted=0 AND t.publish_status='PUBLISHED' AND v.generic_grading->>'enabled'='true'
                    """,
                            exam,
                            i,
                            item.maxPoints(),
                            item.taskId())
                    != 1) {
                throw new BusinessException(400, "只能选用已发布且已启用通用判题的任务");
            }
        }
        return exam;
    }

    public PageResult<TestSummary> catalog(
            RequestIdentity who, boolean managed, int page, int size) {
        UUID user = who.self(null);
        if (managed && !who.isTeacher()) throw new BusinessException(403, "需要发布者权限");
        int number = Math.max(1, page), limit = Math.min(100, Math.max(1, size));
        boolean own = managed && !who.isAdmin();
        String scope = " FROM task_exam e WHERE e.public_test" + (own ? " AND e.owner_id=?" : "");
        Object[] parameters = own ? new Object[] {user} : new Object[0];
        long total = db.queryForObject("SELECT count(*)" + scope, Long.class, parameters);
        List<Object> args = new ArrayList<>(Arrays.asList(parameters));
        args.add(limit);
        args.add((long) (number - 1) * limit);
        // 仅对当页测试统计题数和满分，不读取参与者列表或答卷。
        var items =
                db.query(
                        """
                SELECT e.id,e.title,q.questions,q.points FROM (SELECT e.id,e.title,e.starts_at
                """
                                + scope
                                + """
                 ORDER BY e.starts_at DESC,e.id LIMIT ? OFFSET ?) e
                CROSS JOIN LATERAL (SELECT count(*) AS questions,COALESCE(sum(max_points),0) AS points
                                    FROM task_exam_question WHERE exam_id=e.id) q
                ORDER BY e.starts_at DESC,e.id
                """,
                        (r, n) ->
                                new TestSummary(
                                        r.getObject(1, UUID.class),
                                        r.getString(2),
                                        r.getInt(3),
                                        r.getInt(4)),
                        args.toArray());
        return new PageResult<>(items, total, number, limit);
    }

    public List<Summary> list(RequestIdentity who) {
        String condition =
                who.isAdmin()
                        ? "TRUE"
                        : who.isTeacher()
                                ? "e.owner_id=?"
                                : "EXISTS (SELECT 1 FROM task_exam_candidate c WHERE c.exam_id=e.id"
                                        + " AND c.student_id=?)";
        return db.query(
                "SELECT * FROM task_exam e WHERE NOT e.public_test AND ("
                        + condition
                        + ") ORDER BY starts_at DESC,id",
                (r, n) ->
                        new Summary(
                                r.getObject("id", UUID.class),
                                r.getString("title"),
                                r.getObject("starts_at", OffsetDateTime.class),
                                r.getObject("ends_at", OffsetDateTime.class),
                                r.getObject("freeze_at", OffsetDateTime.class)),
                who.isAdmin() ? new Object[] {} : new Object[] {who.self(null)});
    }

    public ExamDefinition definition(UUID id) {
        var exams =
                db.query(
                        "SELECT * FROM task_exam WHERE id=?",
                        (r, n) ->
                                new ExamDefinition(
                                        id,
                                        r.getObject("owner_id", UUID.class),
                                        r.getString("title"),
                                        r.getObject("starts_at", OffsetDateTime.class),
                                        r.getObject("ends_at", OffsetDateTime.class),
                                        r.getObject("freeze_at", OffsetDateTime.class),
                                        r.getBoolean("public_test"),
                                        null,
                                        null),
                        id);
        if (exams.isEmpty()) throw new BusinessException(404, "测试不存在");
        var exam = exams.get(0);
        var questions =
                db.query(
                        "SELECT * FROM task_exam_question WHERE exam_id=? ORDER BY ordinal",
                        (r, n) ->
                                new Question(
                                        r.getObject("task_id", UUID.class),
                                        r.getObject("version_id", UUID.class),
                                        r.getString("title"),
                                        r.getInt("max_points")),
                        id);
        List<Candidate> candidates =
                exam.publicTest()
                        ? List.of()
                        : db.query(
                                "SELECT student_id,seat FROM task_exam_candidate WHERE exam_id=?"
                                    + " ORDER BY seat",
                                (r, n) -> new Candidate(r.getObject(1, UUID.class), r.getInt(2)),
                                id);
        return new ExamDefinition(
                id,
                exam.ownerId(),
                exam.title(),
                exam.startsAt(),
                exam.endsAt(),
                exam.freezeAt(),
                exam.publicTest(),
                questions,
                candidates);
    }
}
