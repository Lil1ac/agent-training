-- 已部署库先执行本迁移，再启动使用运行单的 Lab 实例。
ALTER TABLE student_workflow
    ADD COLUMN IF NOT EXISTS graph_revision BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS last_run_sequence BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS submitted_run_id UUID;

-- 一次受理对应一张运行单。终态与待投递审计在同一行原子提交。
CREATE TABLE IF NOT EXISTS lab_workflow_run (
    id UUID PRIMARY KEY,
    run_sequence BIGINT GENERATED ALWAYS AS IDENTITY UNIQUE,
    progress_id UUID NOT NULL REFERENCES student_workflow(id),
    user_id UUID NOT NULL,
    task_id UUID NOT NULL,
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
    audit_payload JSONB,
    audit_delivered_at TIMESTAMPTZ,
    audit_next_at TIMESTAMPTZ,
    audit_attempts INTEGER NOT NULL DEFAULT 0,
    audit_token UUID,
    UNIQUE (user_id, task_id, mode, request_id)
);

CREATE INDEX IF NOT EXISTS ix_lab_workflow_run_revision
    ON lab_workflow_run (progress_id, graph_revision, run_sequence DESC);
CREATE INDEX IF NOT EXISTS ix_lab_workflow_run_audit
    ON lab_workflow_run (audit_next_at, run_sequence) WHERE audit_payload IS NOT NULL;
CREATE INDEX IF NOT EXISTS ix_lab_workflow_run_reconcile
    ON lab_workflow_run (reconcile_at) WHERE status = 'RUNNING';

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
