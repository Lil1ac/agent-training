-- 执行输入和资源绑定独立于排队开关，所有运行共用一套领取协议。
ALTER TABLE lab_workflow_run ADD COLUMN IF NOT EXISTS dag_input JSONB;
ALTER TABLE lab_workflow_run ADD COLUMN IF NOT EXISTS dag_bindings JSONB;
ALTER TABLE lab_workflow_run ADD COLUMN IF NOT EXISTS dag_token UUID;
ALTER TABLE lab_workflow_run ADD COLUMN IF NOT EXISTS dag_lease_until TIMESTAMPTZ;
ALTER TABLE lab_workflow_run ADD COLUMN IF NOT EXISTS dag_attempts INTEGER NOT NULL DEFAULT 0;
CREATE INDEX IF NOT EXISTS ix_lab_dag_ready ON lab_workflow_run(dag_lease_until, run_sequence)
    WHERE status='RUNNING';

-- 复用短期事件表。一个节点每阶段只保存一次，终态审计另行保留。
ALTER TABLE lab_run_queue_event ADD COLUMN IF NOT EXISTS dag_node_id VARCHAR(128);
ALTER TABLE lab_run_queue_event ADD COLUMN IF NOT EXISTS dag_fingerprint VARCHAR(64);
CREATE UNIQUE INDEX IF NOT EXISTS ux_lab_dag_event ON lab_run_queue_event(run_id, dag_node_id, event_type)
    WHERE dag_node_id IS NOT NULL;
