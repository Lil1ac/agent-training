BEGIN;
-- 教师题库和发布快照分开保存，避免公开任务响应暴露标准答案。
ALTER TABLE task_repository ADD COLUMN IF NOT EXISTS knowledge_qa_grading JSONB;
ALTER TABLE task_publication ADD COLUMN IF NOT EXISTS knowledge_qa_grading JSONB;
COMMIT;
