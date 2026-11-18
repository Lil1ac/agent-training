-- 既有任务没有可验证的教师归属，留空等待管理员明确授权。
ALTER TABLE task_repository ADD COLUMN IF NOT EXISTS runtime_monitor_teacher_id UUID;
