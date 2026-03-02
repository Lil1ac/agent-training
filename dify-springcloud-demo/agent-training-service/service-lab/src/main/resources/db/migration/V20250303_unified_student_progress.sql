-- 统一标准演练与实验台进度：在 student_workflow 上增加标准模式字段，并迁移 student_standard_state 数据
-- 同步用 hash 始终从 Dify 实时获取，故移除库中 hash 列

ALTER TABLE student_workflow ADD COLUMN IF NOT EXISTS current_step_index INT NULL;
ALTER TABLE student_workflow ADD COLUMN IF NOT EXISTS protocol_version VARCHAR(32) NULL;
ALTER TABLE student_workflow DROP COLUMN IF EXISTS hash;

COMMENT ON COLUMN student_workflow.current_step_index IS '标准模式当前步骤索引，非标准可为 NULL';
COMMENT ON COLUMN student_workflow.protocol_version IS '标准模式协议版本，非标准可为 NULL';

-- 唯一约束：每个用户每个任务一条进度
CREATE UNIQUE INDEX IF NOT EXISTS idx_student_workflow_user_task
ON student_workflow(user_id, task_id) WHERE deleted = 0;

-- 迁移：将 student_standard_state 中存在的 (user_id, task_id) 合并进 student_workflow
UPDATE student_workflow w
SET
  current_step_index = s.current_step_index,
  protocol_version = s.protocol_version,
  graph_data = COALESCE(w.graph_data, s.graph_data),
  completed_steps = COALESCE(w.completed_steps, s.completed_steps),
  updated_at = GREATEST(w.updated_at, s.updated_at)
FROM student_standard_state s
WHERE w.user_id = s.user_id AND w.task_id = s.task_id
  AND COALESCE(w.deleted, 0) = 0 AND COALESCE(s.deleted, 0) = 0;

-- 仅存在于 student_standard_state 的记录插入 student_workflow
INSERT INTO student_workflow (id, user_id, task_id, name, graph_data, completed_steps, current_step_index, protocol_version, last_run_id, status, deleted, created_at, updated_at)
SELECT s.id, s.user_id, s.task_id, '学生工作流进度', s.graph_data, s.completed_steps, s.current_step_index, s.protocol_version, NULL, NULL, COALESCE(s.deleted, 0), s.created_at, s.updated_at
FROM student_standard_state s
WHERE NOT EXISTS (
  SELECT 1 FROM student_workflow w
  WHERE w.user_id = s.user_id AND w.task_id = s.task_id AND COALESCE(w.deleted, 0) = 0
)
AND COALESCE(s.deleted, 0) = 0;
