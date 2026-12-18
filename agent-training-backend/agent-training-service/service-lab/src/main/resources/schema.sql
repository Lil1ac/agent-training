-- 学生工作流进度表（标准演练与实验台共用，通过 mode 字段区分）
CREATE TABLE IF NOT EXISTS student_workflow (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    task_id UUID NOT NULL,
    task_version_id UUID,
    mode VARCHAR(20) DEFAULT 'standard',
    name VARCHAR(255),
    graph_data JSONB DEFAULT '{}'::jsonb,
    completed_steps JSONB DEFAULT '[]'::jsonb,
    current_step_index INTEGER DEFAULT 0,
    protocol_version VARCHAR(32),
    last_run_id VARCHAR(255),
    graph_revision BIGINT NOT NULL DEFAULT 0,
    replay_floor BIGINT NOT NULL DEFAULT 0,
    last_run_sequence BIGINT NOT NULL DEFAULT 0,
    submitted_run_id UUID,
    status VARCHAR(50),
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    deleted INTEGER DEFAULT 0
);

-- 每个 user/task/mode 组合唯一，允许同一用户在标准/实验模式各自有一条记录
-- 含考试范围的唯一索引在下方运行表初始化后创建。
-- 一次受理对应一张运行单。终态与待投递审计在同一行原子提交。
CREATE TABLE IF NOT EXISTS lab_workflow_run (
    id UUID PRIMARY KEY,
    run_sequence BIGINT GENERATED ALWAYS AS IDENTITY UNIQUE,
    progress_id UUID NOT NULL REFERENCES student_workflow(id),
    user_id UUID NOT NULL,
    task_id UUID NOT NULL,
    task_version_id UUID,
    mode VARCHAR(20) NOT NULL,
    request_id UUID NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    graph_revision BIGINT NOT NULL,
    graph_data JSONB NOT NULL,
    status VARCHAR(20) NOT NULL CHECK (status IN ('QUEUED','CLAIMED','RUNNING','SUCCEEDED','FAILED','STOPPED','UNKNOWN')),
    terminal_event JSONB,
    reconcile_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    finished_at TIMESTAMPTZ,
    stop_requested_at TIMESTAMPTZ,
    queue_deadline TIMESTAMPTZ,
    queue_available_at TIMESTAMPTZ,
    queue_claim_token UUID,
    queue_claim_until TIMESTAMPTZ,
    dispatched_at TIMESTAMPTZ,
    dispatch_attempts INTEGER NOT NULL DEFAULT 0,
    queue_event_count INTEGER NOT NULL DEFAULT 0,
    queue_event_bytes BIGINT NOT NULL DEFAULT 0,
    base_run_id UUID,
    dag_input JSONB,
    dag_bindings JSONB,
    dag_token UUID,
    dag_lease_until TIMESTAMPTZ,
    dag_attempts INTEGER NOT NULL DEFAULT 0,
    audit_payload JSONB,
    audit_delivered_at TIMESTAMPTZ,
    audit_next_at TIMESTAMPTZ,
    audit_attempts INTEGER NOT NULL DEFAULT 0,
    audit_published_at TIMESTAMPTZ,
    audit_token UUID,
    UNIQUE (user_id, task_id, mode, request_id)
);

CREATE INDEX IF NOT EXISTS ix_lab_workflow_run_revision
    ON lab_workflow_run (progress_id, graph_revision, run_sequence DESC);
CREATE INDEX IF NOT EXISTS ix_lab_workflow_run_audit
    ON lab_workflow_run (audit_next_at, run_sequence) WHERE audit_payload IS NOT NULL;
CREATE INDEX IF NOT EXISTS ix_lab_workflow_run_reconcile
    ON lab_workflow_run (reconcile_at) WHERE status = 'RUNNING';

-- 交卷独立于可重置的进度，引用受理时冻结的运行图。
-- 作答草稿独立于受理运行时冻结的 student_workflow。不同题目版本、起点或用户不能互相覆盖。
CREATE TABLE IF NOT EXISTS lab_practice_draft (
    user_id UUID NOT NULL,
    task_id UUID NOT NULL,
    version_id UUID NOT NULL,
    source TEXT NOT NULL CHECK (source IN ('starter','blank','solution')),
    revision BIGINT NOT NULL CHECK (revision > 0),
    graph JSONB NOT NULL CHECK (jsonb_typeof(graph)='object'),
    note TEXT NOT NULL DEFAULT '' CHECK (char_length(note)<=20000),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY(user_id, task_id, version_id, source)
);

-- 取消收藏也保留修订号，另一台设备不能用旧请求把已取消的收藏加回来。
CREATE TABLE IF NOT EXISTS lab_practice_favorite (
    user_id UUID NOT NULL,
    task_id UUID NOT NULL,
    active BOOLEAN NOT NULL,
    revision BIGINT NOT NULL CHECK (revision > 0),
    PRIMARY KEY(user_id, task_id)
);

CREATE TABLE IF NOT EXISTS lab_workflow_submission (
    submitted_run_id UUID PRIMARY KEY REFERENCES lab_workflow_run(id),
    submitted_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 作答快照只存题号、标题、起点、公开样例和权重。旧交卷为空，沿用原有交卷语义。
ALTER TABLE lab_workflow_submission ADD COLUMN IF NOT EXISTS practice JSONB;
CREATE INDEX IF NOT EXISTS ix_lab_practice_history
    ON lab_workflow_submission (submitted_at DESC, submitted_run_id) WHERE practice IS NOT NULL;

-- 判题单与交卷独立，隐藏用例及运行证据不会写入普通学生运行轨迹。
CREATE TABLE IF NOT EXISTS lab_workflow_evaluation (
    submitted_run_id UUID PRIMARY KEY REFERENCES lab_workflow_submission(submitted_run_id),
    evaluation_type VARCHAR(20) NOT NULL DEFAULT 'MEETING_NOTES'
        CHECK (evaluation_type IN ('MEETING_NOTES','KNOWLEDGE_QA','GENERIC')),
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING','RUNNING','PASSED','FAILED','ERROR')),
    available_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    claim_token UUID,
    claim_until TIMESTAMPTZ,
    capacity_retries INTEGER NOT NULL DEFAULT 0,
    case_results JSONB NOT NULL DEFAULT '[]'::jsonb,
    total_cases INTEGER,
    reason TEXT,
    reviewer_id UUID,
    review_reason TEXT,
    student_feedback VARCHAR(1000),
    reviewed_at TIMESTAMPTZ,
    -- 非空时复用现有判题队列，只重判一个已保存的知识问答用例。
    retry_case_index INTEGER CHECK (retry_case_index >= 0)
);
CREATE INDEX IF NOT EXISTS ix_lab_meeting_notes_evaluation_ready
    ON lab_workflow_evaluation (available_at, submitted_run_id) WHERE status = 'PENDING';

-- 全部 Lab 实例共享一个正式评测预算。下调时在途用例自然完成。
CREATE TABLE IF NOT EXISTS lab_evaluation_budget (
    id INTEGER PRIMARY KEY CHECK (id=1),
    max_active INTEGER NOT NULL CHECK (max_active >= 0)
);
INSERT INTO lab_evaluation_budget(id,max_active) VALUES (1,1) ON CONFLICT (id) DO NOTHING;

ALTER TABLE lab_workflow_evaluation ADD COLUMN IF NOT EXISTS prepared_token UUID;
ALTER TABLE lab_workflow_evaluation ADD COLUMN IF NOT EXISTS first_started_at TIMESTAMPTZ;
ALTER TABLE lab_workflow_evaluation ADD COLUMN IF NOT EXISTS auto_finished_at TIMESTAMPTZ;
ALTER TABLE lab_workflow_evaluation ADD COLUMN IF NOT EXISTS capacity_refusals INTEGER NOT NULL DEFAULT 0;
CREATE INDEX IF NOT EXISTS ix_lab_evaluation_running ON lab_workflow_evaluation(claim_until) WHERE status='RUNNING';

-- 独立隐藏用例只在自动判题期间持有明细；整卷仍保存按用例编号排列的最终证据。
CREATE TABLE IF NOT EXISTS lab_workflow_evaluation_case (
    submitted_run_id UUID NOT NULL REFERENCES lab_workflow_evaluation(submitted_run_id) ON DELETE CASCADE,
    case_index INTEGER NOT NULL CHECK (case_index >= 0),
    status VARCHAR(10) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','RUNNING','DONE','ERROR')),
    available_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    claim_token UUID,
    prepared_token UUID,
    claim_until TIMESTAMPTZ,
    capacity_retries INTEGER NOT NULL DEFAULT 0,
    result JSONB,
    error_reason TEXT,
    PRIMARY KEY (submitted_run_id, case_index)
);
CREATE INDEX IF NOT EXISTS ix_lab_evaluation_case_running
    ON lab_workflow_evaluation_case(claim_until) WHERE status='RUNNING';
CREATE INDEX IF NOT EXISTS ix_lab_evaluation_parallel_ready
    ON lab_workflow_evaluation(available_at, submitted_run_id) WHERE status IN ('PENDING','RUNNING');

-- 评分输入独立于会在整卷结束时删除的调度行。保留序列化顺序，避免重评改变模型收到的输入顺序。
ALTER TABLE lab_workflow_evaluation_case ADD COLUMN IF NOT EXISTS grade_only BOOLEAN NOT NULL DEFAULT FALSE;
CREATE TABLE IF NOT EXISTS lab_evaluation_answer (
    submitted_run_id UUID NOT NULL REFERENCES lab_workflow_evaluation(submitted_run_id) ON DELETE CASCADE,
    case_index INTEGER NOT NULL CHECK (case_index >= 0),
    task_version_id UUID NOT NULL,
    policy_hash VARCHAR(64) NOT NULL,
    input_hash VARCHAR(64) NOT NULL,
    material TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (submitted_run_id, case_index)
);

-- 教师试验与正式评测隔离。产物仅短期可用，过期后保留请求摘要一段时间以拒绝迟到重放。
CREATE TABLE IF NOT EXISTS lab_knowledge_trial (
    owner_id UUID NOT NULL,
    run_id UUID NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    claim_token UUID NOT NULL DEFAULT gen_random_uuid(),
    status VARCHAR(10) NOT NULL CHECK (status IN ('RUNNING','DONE','UNKNOWN','EXPIRED')),
    claim_until TIMESTAMPTZ NOT NULL DEFAULT (CURRENT_TIMESTAMP + INTERVAL '2 minutes'),
    expires_at TIMESTAMPTZ NOT NULL DEFAULT (CURRENT_TIMESTAMP + INTERVAL '30 minutes'),
    execution TEXT,
    PRIMARY KEY (owner_id, run_id),
    CHECK ((status = 'DONE') = (execution IS NOT NULL))
);
CREATE UNIQUE INDEX IF NOT EXISTS ux_lab_trial_active ON lab_knowledge_trial(owner_id) WHERE status='RUNNING';
CREATE INDEX IF NOT EXISTS ix_lab_trial_expiry ON lab_knowledge_trial(expires_at);
-- 旧版本的 RUNNING 行可能已经发出请求，保留 NULL 表示不允许恢复。
ALTER TABLE lab_knowledge_trial ADD COLUMN IF NOT EXISTS node_log TEXT;

-- 首次结束自动判题时记录时间，重试保留原时间。
CREATE OR REPLACE FUNCTION lab_stamp_auto_verdict() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.status='RUNNING' AND NEW.status IN ('PASSED','FAILED','ERROR') THEN
        NEW.auto_finished_at := COALESCE(OLD.auto_finished_at,clock_timestamp());
    END IF;
    RETURN NEW;
END $$;
CREATE OR REPLACE TRIGGER lab_stamp_auto_verdict BEFORE UPDATE OF status ON lab_workflow_evaluation
    FOR EACH ROW EXECUTE FUNCTION lab_stamp_auto_verdict();

-- 管理端和学生端共用进度表，所有图写入都必须维护版本。
CREATE OR REPLACE FUNCTION lab_advance_graph_revision() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.graph_data IS DISTINCT FROM OLD.graph_data THEN
        NEW.graph_revision := OLD.graph_revision + 1;
    END IF;
    RETURN NEW;
END;
$$;

CREATE OR REPLACE TRIGGER lab_student_workflow_graph_revision
    BEFORE UPDATE OF graph_data ON student_workflow
    FOR EACH ROW EXECUTE FUNCTION lab_advance_graph_revision();

-- 同一逻辑引擎入口共用此控制行。锁仅覆盖容量核算及领取，绝不覆盖网络调用。
CREATE TABLE IF NOT EXISTS lab_run_queue_control (
    id INTEGER PRIMARY KEY CHECK (id=1),
    max_waiting INTEGER NOT NULL CHECK (max_waiting>0),
    max_active INTEGER NOT NULL CHECK (max_active>0)
);
CREATE INDEX IF NOT EXISTS ix_lab_run_queue_ready ON lab_workflow_run(queue_available_at,run_sequence)
    WHERE status='QUEUED';
CREATE INDEX IF NOT EXISTS ix_lab_run_queue_active ON lab_workflow_run(status,user_id)
    WHERE status IN ('QUEUED','CLAIMED','RUNNING');

-- 有限保留的跨实例 SSE 中继，长期审计仍由 execution_trace/snapshot 承担。
CREATE TABLE IF NOT EXISTS lab_run_queue_event (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    run_id UUID NOT NULL REFERENCES lab_workflow_run(id),
    event_type TEXT,
    dag_node_id VARCHAR(128),
    dag_fingerprint VARCHAR(64),
    data TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS ix_lab_run_queue_event_cursor ON lab_run_queue_event(run_id,id);

-- 直接受理或队列派发后，工作线程按租约领取运行单。
CREATE INDEX IF NOT EXISTS ix_lab_active_replay ON lab_workflow_run(base_run_id)
    WHERE base_run_id IS NOT NULL AND status IN ('QUEUED','CLAIMED','RUNNING');
CREATE INDEX IF NOT EXISTS ix_lab_dag_ready ON lab_workflow_run(dag_lease_until, run_sequence)
    WHERE status='RUNNING';

-- 复用短期事件表。一个节点每阶段只保存一次，终态审计另行保留。
CREATE UNIQUE INDEX IF NOT EXISTS ux_lab_dag_event ON lab_run_queue_event(run_id, dag_node_id, event_type)
    WHERE dag_node_id IS NOT NULL;

-- Lab 持有答题与成绩。只在首次访问时从 Task 的不可变试卷复制运行所需信息。
CREATE TABLE IF NOT EXISTS lab_exam (
    id UUID PRIMARY KEY, owner_id UUID NOT NULL, title TEXT NOT NULL,
    starts_at TIMESTAMPTZ NOT NULL, ends_at TIMESTAMPTZ NOT NULL, freeze_at TIMESTAMPTZ,
    finalized_at TIMESTAMPTZ, board_version BIGINT NOT NULL DEFAULT 0, indexed_version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS ix_exam_pending_index ON lab_exam(id) WHERE indexed_version<board_version;
CREATE TABLE IF NOT EXISTS lab_exam_question (
    exam_id UUID NOT NULL REFERENCES lab_exam(id), task_id UUID NOT NULL, version_id UUID NOT NULL,
    title TEXT NOT NULL, ordinal INTEGER NOT NULL, max_points INTEGER NOT NULL CHECK (max_points BETWEEN 1 AND 1000),
    PRIMARY KEY(exam_id, task_id)
);
CREATE TABLE IF NOT EXISTS lab_exam_candidate (
    exam_id UUID NOT NULL REFERENCES lab_exam(id), student_id UUID NOT NULL, seat INTEGER NOT NULL,
    entered_at TIMESTAMPTZ, score INTEGER NOT NULL DEFAULT 0, graded INTEGER NOT NULL DEFAULT 0,
    public_score INTEGER NOT NULL DEFAULT 0, public_graded INTEGER NOT NULL DEFAULT 0,
    PRIMARY KEY(exam_id,student_id), UNIQUE(exam_id,seat)
);
CREATE INDEX IF NOT EXISTS ix_exam_score ON lab_exam_candidate(exam_id,score DESC,seat DESC) INCLUDE(graded) WHERE graded>0;
CREATE INDEX IF NOT EXISTS ix_exam_public_score ON lab_exam_candidate(exam_id,public_score DESC,seat DESC) INCLUDE(public_graded) WHERE public_graded>0;
CREATE TABLE IF NOT EXISTS lab_exam_answer (
    submitted_run_id UUID PRIMARY KEY REFERENCES lab_workflow_submission(submitted_run_id),
    exam_id UUID NOT NULL, student_id UUID NOT NULL, task_id UUID NOT NULL, points INTEGER,
    UNIQUE(exam_id,student_id,task_id),
    FOREIGN KEY(exam_id,student_id) REFERENCES lab_exam_candidate(exam_id,student_id),
    FOREIGN KEY(exam_id,task_id) REFERENCES lab_exam_question(exam_id,task_id)
);
CREATE INDEX IF NOT EXISTS ix_exam_ungraded ON lab_exam_answer(exam_id) WHERE points IS NULL;
CREATE TABLE IF NOT EXISTS lab_exam_score_event (
    exam_id UUID NOT NULL REFERENCES lab_exam(id), version BIGINT NOT NULL, seat INTEGER NOT NULL,
    score INTEGER NOT NULL, graded INTEGER NOT NULL, created_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    PRIMARY KEY(exam_id,version)
);

ALTER TABLE student_workflow ADD COLUMN IF NOT EXISTS exam_id UUID REFERENCES lab_exam(id);
DROP INDEX IF EXISTS idx_student_workflow_user_task_mode;
CREATE UNIQUE INDEX IF NOT EXISTS ix_student_progress_scope ON student_workflow(user_id,task_id,mode,exam_id)
    NULLS NOT DISTINCT WHERE deleted=0;
ALTER TABLE lab_workflow_run ADD COLUMN IF NOT EXISTS exam_id UUID REFERENCES lab_exam(id);
ALTER TABLE lab_workflow_run DROP CONSTRAINT IF EXISTS lab_workflow_run_user_id_task_id_mode_request_id_key;
CREATE UNIQUE INDEX IF NOT EXISTS ix_lab_scoped_request ON lab_workflow_run(user_id,task_id,mode,request_id,exam_id) NULLS NOT DISTINCT;

-- 交卷成功后，先到达的保存或重置也不能覆盖正式答卷的进度。
CREATE OR REPLACE FUNCTION lab_lock_submitted_exam_progress() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.exam_id IS NOT NULL AND OLD.submitted_run_id IS NOT NULL AND
       ROW(NEW.graph_data,NEW.status,NEW.completed_steps,NEW.current_step_index,NEW.submitted_run_id,NEW.deleted)
       IS DISTINCT FROM ROW(OLD.graph_data,OLD.status,OLD.completed_steps,OLD.current_step_index,OLD.submitted_run_id,OLD.deleted)
    THEN RAISE EXCEPTION '此题已正式交卷'; END IF;
    RETURN NEW;
END;
$$;
CREATE OR REPLACE TRIGGER lab_lock_submitted_exam_progress BEFORE UPDATE ON student_workflow
    FOR EACH ROW EXECUTE FUNCTION lab_lock_submitted_exam_progress();

CREATE OR REPLACE FUNCTION lab_bind_exam_run() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    SELECT exam_id INTO NEW.exam_id FROM student_workflow WHERE id=NEW.progress_id;
    RETURN NEW;
END;
$$;
CREATE OR REPLACE TRIGGER lab_bind_exam_run BEFORE INSERT ON lab_workflow_run
    FOR EACH ROW EXECUTE FUNCTION lab_bind_exam_run();

-- 正式交卷与现有交卷凭据同一事务。数据库再次校时，覆盖请求与截止/最终发布并发的情况。
CREATE OR REPLACE FUNCTION lab_bind_exam_answer() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    attempt lab_workflow_run%ROWTYPE;
    paper lab_exam%ROWTYPE;
BEGIN
    SELECT * INTO STRICT attempt FROM lab_workflow_run WHERE id=NEW.submitted_run_id;
    IF attempt.exam_id IS NULL THEN RETURN NEW; END IF;
    SELECT * INTO STRICT paper FROM lab_exam WHERE id=attempt.exam_id FOR SHARE;
    IF clock_timestamp() < paper.starts_at OR clock_timestamp() >= paper.ends_at OR paper.finalized_at IS NOT NULL
       OR attempt.status <> 'SUCCEEDED' OR attempt.mode <> 'standard' OR NOT EXISTS (
           SELECT 1 FROM lab_exam_question WHERE exam_id=paper.id AND task_id=attempt.task_id AND version_id=attempt.task_version_id)
    THEN RAISE EXCEPTION '考试已截止或交卷版本不匹配'; END IF;
    INSERT INTO lab_exam_answer(submitted_run_id,exam_id,student_id,task_id)
        VALUES(attempt.id,paper.id,attempt.user_id,attempt.task_id);
    RETURN NEW;
END;
$$;
CREATE OR REPLACE TRIGGER lab_bind_exam_answer AFTER INSERT ON lab_workflow_submission
    FOR EACH ROW EXECUTE FUNCTION lab_bind_exam_answer();

-- 考试按用例计分，有用例缺失或异常时暂缓结算。
CREATE OR REPLACE FUNCTION lab_exam_verdict() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.status IN ('PASSED','FAILED') AND EXISTS
            (SELECT 1 FROM lab_exam_answer WHERE submitted_run_id=NEW.submitted_run_id)
       AND (NEW.total_cases IS NULL OR NEW.total_cases<=0 OR jsonb_array_length(NEW.case_results)<>NEW.total_cases
            OR EXISTS (SELECT 1 FROM jsonb_array_elements(NEW.case_results) c
                       WHERE COALESCE(c->>'status','') NOT IN ('PASSED','FAILED')))
    THEN NEW.status := 'ERROR'; END IF;
    RETURN NEW;
END;
$$;
CREATE OR REPLACE TRIGGER lab_exam_verdict BEFORE INSERT OR UPDATE ON lab_workflow_evaluation
    FOR EACH ROW EXECUTE FUNCTION lab_exam_verdict();

-- 分值以百分之一分保存，重复写入同一终态不会重复加分。
CREATE OR REPLACE FUNCTION lab_exam_settle() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    answer lab_exam_answer%ROWTYPE;
    paper lab_exam%ROWTYPE;
    candidate lab_exam_candidate%ROWTYPE;
    earned INTEGER;
    delta INTEGER;
    newly_graded INTEGER;
    visible_now BOOLEAN;
BEGIN
    IF NEW.status NOT IN ('PASSED','FAILED') THEN RETURN NEW; END IF;
    SELECT * INTO answer FROM lab_exam_answer WHERE submitted_run_id=NEW.submitted_run_id FOR UPDATE;
    IF NOT FOUND THEN RETURN NEW; END IF;
    SELECT round(100::numeric*q.max_points*(SELECT count(*) FROM jsonb_array_elements(NEW.case_results) c
                 WHERE c->>'status'='PASSED')/NEW.total_cases)::integer
      INTO STRICT earned FROM lab_exam_question q WHERE q.exam_id=answer.exam_id AND q.task_id=answer.task_id;
    IF earned IS NOT DISTINCT FROM answer.points THEN RETURN NEW; END IF;
    -- 同场成绩变更在一个很短的本地事务中取得连续序号，消费者可检测缺口并按序重放。
    UPDATE lab_exam SET board_version=board_version+1 WHERE id=answer.exam_id AND finalized_at IS NULL RETURNING * INTO STRICT paper;
    visible_now := paper.freeze_at IS NULL OR clock_timestamp()<paper.freeze_at;
    delta := earned-COALESCE(answer.points,0);
    newly_graded := CASE WHEN answer.points IS NULL THEN 1 ELSE 0 END;
    UPDATE lab_exam_answer SET points=earned WHERE submitted_run_id=answer.submitted_run_id;
    UPDATE lab_exam_candidate SET score=score+delta, graded=graded+newly_graded,
        public_score=CASE WHEN visible_now THEN score+delta ELSE public_score END,
        public_graded=CASE WHEN visible_now THEN graded+newly_graded ELSE public_graded END
        WHERE exam_id=answer.exam_id AND student_id=answer.student_id RETURNING * INTO STRICT candidate;
    INSERT INTO lab_exam_score_event(exam_id,version,seat,score,graded)
        VALUES(answer.exam_id,paper.board_version,candidate.seat,candidate.score,candidate.graded);
    RETURN NEW;
END;
$$;
CREATE OR REPLACE TRIGGER lab_exam_settle AFTER INSERT OR UPDATE OF status,case_results ON lab_workflow_evaluation
    FOR EACH ROW EXECUTE FUNCTION lab_exam_settle();

-- 旧记录默认只对名单成员开放，公开测试开始后可长期参加。
ALTER TABLE lab_exam ADD COLUMN IF NOT EXISTS public_test BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE lab_exam ALTER COLUMN ends_at DROP NOT NULL;

-- 公开测试由 Lab 在首次参加时分配编号。序列按连接缓存，参加操作不锁整场成绩行。
CREATE SEQUENCE IF NOT EXISTS lab_test_participant_seq AS integer CACHE 32 OWNED BY lab_exam_candidate.seat;
ALTER TABLE lab_exam_candidate ALTER COLUMN seat SET DEFAULT nextval('lab_test_participant_seq');

-- 公开测试发布后即可提交，发布时间仅用于目录排序。历史试卷仍使用原有时间边界。
CREATE OR REPLACE FUNCTION lab_bind_exam_answer() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    attempt lab_workflow_run%ROWTYPE;
    paper lab_exam%ROWTYPE;
BEGIN
    SELECT * INTO STRICT attempt FROM lab_workflow_run WHERE id=NEW.submitted_run_id;
    IF attempt.exam_id IS NULL THEN RETURN NEW; END IF;
    SELECT * INTO STRICT paper FROM lab_exam WHERE id=attempt.exam_id FOR SHARE;
    IF (NOT paper.public_test AND (clock_timestamp() < paper.starts_at OR clock_timestamp() >= paper.ends_at))
       OR paper.finalized_at IS NOT NULL
       OR attempt.status <> 'SUCCEEDED' OR attempt.mode <> 'standard' OR NOT EXISTS (
           SELECT 1 FROM lab_exam_question WHERE exam_id=paper.id AND task_id=attempt.task_id AND version_id=attempt.task_version_id)
    THEN RAISE EXCEPTION '该提交已关闭或题目版本不匹配'; END IF;
    INSERT INTO lab_exam_answer(submitted_run_id,exam_id,student_id,task_id)
        VALUES(attempt.id,paper.id,attempt.user_id,attempt.task_id);
    RETURN NEW;
END;
$$;

-- 业务状态与待投递事件同事务提交；只记收件人和公开结果，不复制隐藏用例。
CREATE TABLE IF NOT EXISTS lab_submission_notice_outbox (
    event_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    submitted_run_id UUID NOT NULL,
    task_id UUID NOT NULL,
    exam_id UUID,
    recipient_id UUID,
    kind VARCHAR(24) NOT NULL,
    verdict VARCHAR(10),
    reviewed BOOLEAN NOT NULL DEFAULT false,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    available_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS ix_submission_notice_ready ON lab_submission_notice_outbox(available_at,event_id);

CREATE OR REPLACE FUNCTION lab_submission_notice() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    notice_kind text;
    verdict text;
BEGIN
    IF TG_TABLE_NAME = 'lab_workflow_submission' THEN
        notice_kind := 'SUBMITTED';
    ELSE
        IF TG_OP = 'UPDATE' AND NEW.status IS NOT DISTINCT FROM OLD.status THEN RETURN NEW; END IF;
        IF NEW.status IN ('PASSED','FAILED','ERROR') THEN
            notice_kind := 'RESULT_READY';
            verdict := NEW.status;
        ELSE
            RETURN NEW;
        END IF;
    END IF;
    INSERT INTO lab_submission_notice_outbox(submitted_run_id,task_id,exam_id,recipient_id,kind,verdict)
        SELECT r.id,r.task_id,r.exam_id,r.user_id,notice_kind,verdict
        FROM lab_workflow_run r WHERE r.id=NEW.submitted_run_id;
    RETURN NEW;
END;
$$;

CREATE OR REPLACE TRIGGER lab_submission_receipt AFTER INSERT ON lab_workflow_submission
    FOR EACH ROW EXECUTE FUNCTION lab_submission_notice();
-- AFTER 看到 lab_exam_verdict 修正后的结论，结算失败则整个事务及通知一起回滚。
CREATE OR REPLACE TRIGGER lab_submission_verdict_notice AFTER INSERT OR UPDATE ON lab_workflow_evaluation
    FOR EACH ROW EXECUTE FUNCTION lab_submission_notice();

-- 会话沿用原运行单。一次成功运行就是一对不可变的问答，重发无需复制历史或另建消息。
ALTER TABLE lab_workflow_run ADD COLUMN IF NOT EXISTS chat_id UUID;
ALTER TABLE lab_workflow_run ADD COLUMN IF NOT EXISTS chat_parent_id UUID;
ALTER TABLE lab_workflow_run ADD COLUMN IF NOT EXISTS chat_turn INTEGER;
-- 活跃和结果不明的请求也占用轮次。只有明确取消或失败后才允许从同一父消息发起新请求。
CREATE UNIQUE INDEX IF NOT EXISTS ux_lab_chat_turn ON lab_workflow_run(chat_id, chat_turn)
    WHERE chat_id IS NOT NULL AND status NOT IN ('FAILED','STOPPED');
