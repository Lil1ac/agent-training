-- 已有记录继续沿用 audit_next_at；确认路由成功后保留载荷，等待 Execution 落库回执。
ALTER TABLE lab_workflow_run ADD COLUMN IF NOT EXISTS audit_published_at TIMESTAMPTZ;
