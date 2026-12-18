-- 评分输入独立于会在整卷结束时删除的调度行。保留序列化顺序，避免重评改变模型收到的输入顺序。
ALTER TABLE lab_workflow_evaluation_case ADD COLUMN IF NOT EXISTS grade_only BOOLEAN NOT NULL DEFAULT FALSE;
CREATE TABLE IF NOT EXISTS lab_evaluation_answer (
    submitted_run_id UUID NOT NULL REFERENCES lab_workflow_evaluation(submitted_run_id) ON DELETE CASCADE,
    case_index INTEGER NOT NULL CHECK (case_index >= 0),
    task_version_id UUID NOT NULL,
    policy_hash VARCHAR(64) NOT NULL,
    input_hash VARCHAR(64) NOT NULL,
    material TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (submitted_run_id, case_index)
);
