-- 停止标志由执行线程读取。排队任务可以直接取消。
ALTER TABLE lab_workflow_run ADD COLUMN IF NOT EXISTS stop_requested_at TIMESTAMPTZ;
