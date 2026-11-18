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
