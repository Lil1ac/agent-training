-- 专题分类（首页按此分组）、显示顺序（教师可自定义）
ALTER TABLE task_repository ADD COLUMN IF NOT EXISTS category VARCHAR(64) DEFAULT '其他';
ALTER TABLE task_repository ADD COLUMN IF NOT EXISTS sort_order INTEGER DEFAULT 0;
