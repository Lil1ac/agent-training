-- 历史试卷沿用原名单；只有新发布的公开测试出现在学习目录。
ALTER TABLE task_exam ADD COLUMN IF NOT EXISTS public_test BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE task_exam ALTER COLUMN ends_at DROP NOT NULL;
CREATE INDEX IF NOT EXISTS ix_task_public_test_catalog ON task_exam(starts_at DESC,id) WHERE public_test;
CREATE INDEX IF NOT EXISTS ix_task_public_test_owner ON task_exam(owner_id,starts_at DESC,id) WHERE public_test;
