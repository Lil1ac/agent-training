-- 任务表增加建议测试用例列（编排后测试用）
ALTER TABLE task_repository ADD COLUMN IF NOT EXISTS test_cases JSONB DEFAULT '[]'::jsonb;
