-- Bad Case 标记：学生端失败原因打标（逻辑幻觉/检索失败/格式错误/超时/其他）
-- 若使用 Flyway，本文件会自动执行；否则可单独执行下面语句

ALTER TABLE execution_trace ADD COLUMN IF NOT EXISTS bad_case_tag VARCHAR(64) NULL;
