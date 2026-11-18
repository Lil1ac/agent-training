-- 执行历史按创建时间和 ID 倒序分页，只索引可见轨迹。
CREATE INDEX IF NOT EXISTS ix_execution_trace_live_created_id
    ON execution_trace (created_at DESC, id DESC)
    WHERE deleted = 0;
