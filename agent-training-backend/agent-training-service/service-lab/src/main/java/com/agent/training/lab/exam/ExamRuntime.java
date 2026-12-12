package com.agent.training.lab.exam;

import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.model.PageResult;
import com.agent.training.task.client.ExamClient;
import com.agent.training.task.dto.ExamDefinition;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.OffsetDateTime;
import java.util.*;

@Service
public class ExamRuntime {
    private final JdbcTemplate db;
    private final TransactionTemplate transaction;
    private final ExamClient definitions;
    // 固定数量的锁仅用于首次装入，避免同一场开考时并发下载整份名单。
    private final Object[] installLocks =
            java.util.stream.IntStream.range(0, 64).mapToObj(i -> new Object()).toArray();

    public ExamRuntime(JdbcTemplate db, TransactionTemplate transaction, ExamClient definitions) {
        this.db = db;
        this.transaction = transaction;
        this.definitions = definitions;
    }

    public record Access(
            UUID id,
            String title,
            UUID owner,
            OffsetDateTime startsAt,
            OffsetDateTime endsAt,
            OffsetDateTime freezeAt,
            OffsetDateTime finalizedAt,
            long version,
            boolean publicTest,
            Integer seat,
            boolean teacher) {
        public boolean frozen() {
            return !publicTest && !teacher
                    && finalizedAt == null
                    && freezeAt != null
                    && !OffsetDateTime.now().isBefore(freezeAt);
        }

        public void requirePublicParticipation() {
            if (!publicTest) throw new BusinessException(410, "旧考试已归档，可从原页面查看已有成绩");
            if (finalizedAt != null) throw new BusinessException(409, "测试已结束");
        }
    }

    public record Question(
            UUID taskId,
            String title,
            int maxPoints,
            UUID submittedRunId,
            Integer points,
            String status) {}

    public record Paper(
            UUID id,
            String title,
            OffsetDateTime startsAt,
            OffsetDateTime endsAt,
            OffsetDateTime freezeAt,
            OffsetDateTime finalizedAt,
            boolean publicTest,
            boolean teacher,
            Integer seat,
            List<Question> questions) {}

    public record ScriptRow(
            int seat,
            UUID taskId,
            String title,
            UUID submittedRunId,
            Integer points,
            String status,
            boolean retryable) {}

    public Access access(UUID id, RequestIdentity who) {
        Access existing = localAccess(id, who);
        if (existing != null) return existing;
        synchronized (installLocks[Math.floorMod(id.hashCode(), installLocks.length)]) {
            existing = localAccess(id, who);
            if (existing != null) return existing;
            // 网络请求在事务外。不可变试卷允许多实例同时入场时只落一份完整运行副本。
            var definition = definitions.get(id);
            boolean owner =
                    who.isTeacher() && (who.isAdmin() || who.userId().equals(definition.ownerId()));
            if (!definition.publicTest()
                    && !owner
                    && (who.isTeacher()
                            || definition.candidates().stream()
                                    .noneMatch(c -> c.studentId().equals(who.userId()))))
                throw denied();
            transaction.executeWithoutResult(status -> install(definition));
            return Objects.requireNonNull(localAccess(id, who));
        }
    }

    Access localAccess(UUID id, RequestIdentity who) {
        var rows = lookup(id, who);
        if (rows.isEmpty()) return null;
        Access a = rows.get(0);
        if (!a.publicTest() && !a.teacher() && (who.isTeacher() || a.seat() == null))
            throw denied();
        return a;
    }

    private List<Access> lookup(UUID id, RequestIdentity who) {
        return db.query(
                """
                SELECT e.*,c.seat FROM lab_exam e LEFT JOIN lab_exam_candidate c ON c.exam_id=e.id AND c.student_id=? WHERE e.id=?
                """,
                (r, n) ->
                        new Access(
                                id,
                                r.getString("title"),
                                r.getObject("owner_id", UUID.class),
                                r.getObject("starts_at", OffsetDateTime.class),
                                r.getObject("ends_at", OffsetDateTime.class),
                                r.getObject("freeze_at", OffsetDateTime.class),
                                r.getObject("finalized_at", OffsetDateTime.class),
                                r.getLong("board_version"),
                                r.getBoolean("public_test"),
                                r.getObject("seat", Integer.class),
                                who.isTeacher()
                                        && (who.isAdmin()
                                                || who.userId()
                                                        .equals(
                                                                r.getObject(
                                                                        "owner_id", UUID.class)))),
                who.self(null),
                id);
    }

    private void install(ExamDefinition d) {
        if (db.update(
                        "INSERT INTO"
                            + " lab_exam(id,owner_id,title,starts_at,ends_at,freeze_at,public_test)"
                            + " VALUES(?,?,?,?,?,?,?) ON CONFLICT DO NOTHING",
                        d.id(),
                        d.ownerId(),
                        d.title(),
                        d.startsAt(),
                        d.endsAt(),
                        d.freezeAt(),
                        d.publicTest())
                == 0) return;
        List<Object[]> items = new ArrayList<>();
        for (int i = 0; i < d.questions().size(); i++) {
            var q = d.questions().get(i);
            items.add(
                    new Object[] {d.id(), q.taskId(), q.versionId(), q.title(), i, q.maxPoints()});
        }
        db.batchUpdate(
                "INSERT INTO lab_exam_question(exam_id,task_id,version_id,title,ordinal,max_points)"
                        + " VALUES(?,?,?,?,?,?)",
                items);
        if (d.publicTest()) return;
        db.batchUpdate(
                "INSERT INTO lab_exam_candidate(exam_id,student_id,seat) VALUES(?,?,?)",
                d.candidates().stream()
                        .map(c -> new Object[] {d.id(), c.studentId(), c.seat()})
                        .toList());
    }

    public int join(UUID test, RequestIdentity who) {
        Access a = access(test, who);
        a.requirePublicParticipation();
        if (a.seat() != null) return a.seat();
        UUID user = who.self(null);
        // 主键保证同一账号只有一个参与编号。并发的重复请求等待首笔写入后读到同一个结果。
        return transaction.execute(
                status -> {
                    db.update(
                            """
                    INSERT INTO lab_exam_candidate(exam_id,student_id,entered_at) VALUES(?,?,clock_timestamp())
                    ON CONFLICT (exam_id,student_id) DO NOTHING
                    """,
                            test,
                            user);
                    return db.queryForObject(
                            "SELECT seat FROM lab_exam_candidate WHERE exam_id=? AND student_id=?",
                            Integer.class,
                            test,
                            user);
                });
    }

    public Paper paper(Access a, UUID student) {
        List<Question> questions =
                !a.publicTest() && !a.teacher() && OffsetDateTime.now().isBefore(a.startsAt())
                        ? List.of()
                        : db.query(
                                """
                SELECT q.task_id,q.title,q.max_points,b.submitted_run_id,b.points,v.status FROM lab_exam_question q
                LEFT JOIN lab_exam_answer b ON b.exam_id=q.exam_id AND b.task_id=q.task_id AND b.student_id=?
                LEFT JOIN lab_workflow_evaluation v ON v.submitted_run_id=b.submitted_run_id
                WHERE q.exam_id=? ORDER BY q.ordinal
                """,
                                (r, n) ->
                                        new Question(
                                                r.getObject(1, UUID.class),
                                                r.getString(2),
                                                r.getInt(3),
                                                r.getObject(4, UUID.class),
                                                r.getObject(5, Integer.class),
                                                r.getString(6)),
                                student,
                                a.id());
        return new Paper(
                a.id(),
                a.title(),
                a.startsAt(),
                a.endsAt(),
                a.freezeAt(),
                a.finalizedAt(),
                a.publicTest(),
                a.teacher(),
                a.seat(),
                questions);
    }

    public UUID workspaceVersion(Access a, UUID student, UUID task, boolean mutation) {
        // 旧名单只承载历史答卷，不再通过旧工作台创建进度或接受新交卷。
        a.requirePublicParticipation();
        if (a.seat() == null) throw denied();
        var rows =
                db.query(
                        """
                SELECT q.version_id, b.submitted_run_id FROM lab_exam_question q
                LEFT JOIN lab_exam_answer b ON b.exam_id=q.exam_id AND b.task_id=q.task_id AND b.student_id=?
                WHERE q.exam_id=? AND q.task_id=?
                """,
                        (r, n) -> {
                            if (mutation && r.getObject(2) != null)
                                throw new BusinessException(409, "此题已正式交卷");
                            return r.getObject(1, UUID.class);
                        },
                        student,
                        a.id(),
                        task);
        if (rows.isEmpty()) throw denied();
        db.update(
                "UPDATE lab_exam_candidate SET entered_at=clock_timestamp() WHERE exam_id=? AND"
                        + " student_id=? AND entered_at IS NULL",
                a.id(),
                student);
        return rows.get(0);
    }

    public PageResult<ScriptRow> submissions(Access a, int page, int size) {
        if (!a.teacher()) throw denied();
        int number = Math.max(1, page), limit = Math.min(100, Math.max(1, size));
        long total =
                db.queryForObject(
                        "SELECT count(*) FROM lab_exam_answer WHERE exam_id=?", Long.class, a.id());
        var items =
                db.query(
                        """
                SELECT c.seat,q.task_id,q.title,b.submitted_run_id,b.points,v.status,
                    v.status='ERROR' AND (v.total_cases IS NULL OR v.total_cases<=0 OR jsonb_array_length(v.case_results)<>v.total_cases)
                FROM lab_exam_answer b JOIN lab_exam_question q ON q.exam_id=b.exam_id AND q.task_id=b.task_id
                JOIN lab_exam_candidate c ON c.exam_id=b.exam_id AND c.student_id=b.student_id
                LEFT JOIN lab_workflow_evaluation v ON v.submitted_run_id=b.submitted_run_id
                WHERE b.exam_id=? ORDER BY (b.points IS NULL) DESC,c.seat,q.ordinal LIMIT ? OFFSET ?
                """,
                        (r, n) ->
                                new ScriptRow(
                                        r.getInt(1),
                                        r.getObject(2, UUID.class),
                                        r.getString(3),
                                        r.getObject(4, UUID.class),
                                        r.getObject(5, Integer.class),
                                        r.getString(6),
                                        r.getBoolean(7)),
                        a.id(),
                        limit,
                        (long) (number - 1) * limit);
        return new PageResult<>(items, total, number, limit);
    }

    public void retryIncomplete(Access a, UUID submission) {
        if (!a.teacher()) throw denied();
        // 整份用例清单无法取得时，教师可明确重新发起一次正式判题。
        int updated =
                db.update(
                        """
            UPDATE lab_workflow_evaluation v SET status='PENDING',available_at=CURRENT_TIMESTAMP,capacity_retries=0,
                claim_token=NULL,claim_until=NULL,retry_case_index=NULL,total_cases=NULL,case_results='[]'::jsonb,reason=NULL
            FROM lab_exam_answer b WHERE v.submitted_run_id=b.submitted_run_id AND b.exam_id=? AND b.submitted_run_id=?
            AND b.points IS NULL AND v.evaluation_type='GENERIC' AND v.status='ERROR'
            AND (v.total_cases IS NULL OR v.total_cases<=0 OR jsonb_array_length(v.case_results)<>v.total_cases)
            """,
                        a.id(),
                        submission);
        if (updated != 1) throw new BusinessException(409, "答卷状态已更新，请刷新后查看");
    }

    public void finalizeExam(Access a) {
        if (!a.teacher()) throw denied();
        if (a.publicTest()) throw new BusinessException(409, "公开测试持续开放，核定成绩会自动上榜");
        transaction.executeWithoutResult(
                status -> {
                    db.queryForObject(
                            "SELECT id FROM lab_exam WHERE id=? FOR UPDATE", UUID.class, a.id());
                    if (db.update(
                                    """
                    UPDATE lab_exam SET finalized_at=COALESCE(finalized_at,clock_timestamp()) WHERE id=? AND ends_at<=clock_timestamp()
                    AND NOT EXISTS(SELECT 1 FROM lab_exam_answer WHERE exam_id=? AND points IS NULL)
                    """,
                                    a.id(),
                                    a.id())
                            != 1) throw new BusinessException(409, "考试截止且所有已交答卷完成核分后才能发布最终榜");
                });
    }

    static BusinessException denied() {
        return new BusinessException(403, "无权执行此测试操作");
    }
}
