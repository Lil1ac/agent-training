-- 统一进度后，标准演练与实验台共用 student_workflow，旧表可删除
-- 执行前需已跑过 V20250303_unified_student_progress（数据已迁入 student_workflow）

DROP TABLE IF EXISTS student_standard_state;
