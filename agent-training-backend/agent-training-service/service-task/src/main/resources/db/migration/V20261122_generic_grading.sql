BEGIN;
-- 通用题库与旧判题配置同样随发布版本保存。已有版本保留原状。
ALTER TABLE task_repository ADD COLUMN IF NOT EXISTS generic_grading JSONB;
ALTER TABLE task_publication ADD COLUMN IF NOT EXISTS generic_grading JSONB;
COMMIT;
