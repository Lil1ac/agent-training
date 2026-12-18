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
