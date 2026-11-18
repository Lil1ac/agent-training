BEGIN;

CREATE TABLE IF NOT EXISTS lab_workflow_submission (
    submitted_run_id UUID PRIMARY KEY REFERENCES lab_workflow_run(id),
    submitted_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 只回填仍有明确交卷指针的历史记录；旧进度的更新时间是可用的时间近似。
INSERT INTO lab_workflow_submission (submitted_run_id, submitted_at)
SELECT run.id, COALESCE(progress.updated_at, run.finished_at, run.created_at)
FROM student_workflow AS progress
JOIN lab_workflow_run AS run ON run.id = progress.submitted_run_id
    AND run.progress_id = progress.id AND run.user_id = progress.user_id
    AND run.task_id = progress.task_id AND run.mode = progress.mode
WHERE run.status = 'SUCCEEDED'
ON CONFLICT (submitted_run_id) DO NOTHING;

COMMIT;
