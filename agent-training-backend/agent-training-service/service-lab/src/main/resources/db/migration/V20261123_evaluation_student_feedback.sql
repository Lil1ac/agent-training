-- 旧卷复核意见可含隐藏材料；仅发布教师单独填写的学生反馈，旧卷留空。
ALTER TABLE lab_workflow_evaluation ADD COLUMN IF NOT EXISTS student_feedback VARCHAR(1000);
