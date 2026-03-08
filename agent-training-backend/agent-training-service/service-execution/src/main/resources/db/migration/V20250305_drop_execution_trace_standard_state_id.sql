-- 移除 execution_trace.standard_state_id（standard state 表已删除，该外键无意义）
-- 若使用 Flyway，本文件会自动执行；否则可单独执行下面语句

ALTER TABLE execution_trace DROP COLUMN IF EXISTS standard_state_id;
