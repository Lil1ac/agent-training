-- 删除专题分类（与任务类型重叠），改为多选标签 tag（如：循环、对话、工具调用）
ALTER TABLE task_repository DROP COLUMN IF EXISTS category;
ALTER TABLE task_repository ADD COLUMN IF NOT EXISTS tags TEXT;
