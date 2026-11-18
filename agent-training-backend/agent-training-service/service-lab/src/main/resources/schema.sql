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
    last_run_sequence BIGINT NOT NULL DEFAULT 0,
    submitted_run_id UUID,
    status VARCHAR(50),
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    deleted INTEGER DEFAULT 0
);

-- 每个 user/task/mode 组合唯一，允许同一用户在标准/实验模式各自有一条记录
CREATE UNIQUE INDEX IF NOT EXISTS idx_student_workflow_user_task_mode ON student_workflow(user_id, task_id, mode) WHERE deleted = 0;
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
    status VARCHAR(20) NOT NULL CHECK (status IN ('RUNNING', 'SUCCEEDED', 'FAILED', 'STOPPED', 'UNKNOWN')),
    terminal_event JSONB,
    reconcile_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    finished_at TIMESTAMPTZ,
    stop_requested_at TIMESTAMPTZ,
    stop_dispatched_at TIMESTAMPTZ,
    stop_next_at TIMESTAMPTZ,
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

CREATE INDEX IF NOT EXISTS ix_lab_workflow_run_stop
    ON lab_workflow_run (stop_next_at) WHERE stop_next_at IS NOT NULL AND terminal_event IS NULL;

-- 交卷独立于可重置的进度，引用受理时冻结的运行图。
CREATE TABLE IF NOT EXISTS lab_workflow_submission (
    submitted_run_id UUID PRIMARY KEY REFERENCES lab_workflow_run(id),
    submitted_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 判题单与交卷独立，隐藏用例及运行证据不会写入普通学生运行轨迹。
CREATE TABLE IF NOT EXISTS lab_workflow_evaluation (
    submitted_run_id UUID PRIMARY KEY REFERENCES lab_workflow_submission(submitted_run_id),
    evaluation_type VARCHAR(20) NOT NULL DEFAULT 'MEETING_NOTES'
        CHECK (evaluation_type IN ('MEETING_NOTES','KNOWLEDGE_QA','GENERIC')),
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING','RUNNING','PASSED','FAILED','REVIEW_REQUIRED')),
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

-- 有界排队（与 V20261114 增量迁移保持一致）
-- 增量迁移：保留所有运行、审计和学生图；先迁移，再启用排队开关。
ALTER TABLE lab_workflow_run DROP CONSTRAINT IF EXISTS lab_workflow_run_status_check;
ALTER TABLE lab_workflow_run ADD CONSTRAINT lab_workflow_run_status_check
    CHECK (status IN ('QUEUED','CLAIMED','RUNNING','SUCCEEDED','FAILED','STOPPED','UNKNOWN'));
ALTER TABLE lab_workflow_run ADD COLUMN IF NOT EXISTS queue_payload JSONB;
ALTER TABLE lab_workflow_run ADD COLUMN IF NOT EXISTS queue_deadline TIMESTAMPTZ;
ALTER TABLE lab_workflow_run ADD COLUMN IF NOT EXISTS queue_available_at TIMESTAMPTZ;
ALTER TABLE lab_workflow_run ADD COLUMN IF NOT EXISTS queue_claim_token UUID;
ALTER TABLE lab_workflow_run ADD COLUMN IF NOT EXISTS queue_claim_until TIMESTAMPTZ;
ALTER TABLE lab_workflow_run ADD COLUMN IF NOT EXISTS dispatched_at TIMESTAMPTZ;
ALTER TABLE lab_workflow_run ADD COLUMN IF NOT EXISTS dispatch_attempts INTEGER NOT NULL DEFAULT 0;
ALTER TABLE lab_workflow_run ADD COLUMN IF NOT EXISTS queue_event_count INTEGER NOT NULL DEFAULT 0;
ALTER TABLE lab_workflow_run ADD COLUMN IF NOT EXISTS queue_event_bytes BIGINT NOT NULL DEFAULT 0;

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
    data TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS ix_lab_run_queue_event_cursor ON lab_run_queue_event(run_id,id);
