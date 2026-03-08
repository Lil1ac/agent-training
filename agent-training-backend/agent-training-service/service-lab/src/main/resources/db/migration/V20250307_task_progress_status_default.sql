-- 实训任务状态机：约定 status 枚举 NOT_STARTED | IN_PROGRESS | SUBMITTED，历史空值视为未开始
UPDATE student_workflow SET status = 'NOT_STARTED' WHERE status IS NULL AND deleted = 0;
