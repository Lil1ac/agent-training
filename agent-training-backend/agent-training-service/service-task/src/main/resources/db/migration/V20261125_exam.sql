-- 发布后的试卷和名单不可修改。题目指向一次正式发布，确保考试期间的改题不影响答卷。
CREATE TABLE IF NOT EXISTS task_exam (
    id UUID PRIMARY KEY, owner_id UUID NOT NULL, title VARCHAR(160) NOT NULL,
    starts_at TIMESTAMPTZ NOT NULL, ends_at TIMESTAMPTZ NOT NULL, freeze_at TIMESTAMPTZ,
    CHECK (starts_at < ends_at), CHECK (freeze_at IS NULL OR freeze_at BETWEEN starts_at AND ends_at)
);
CREATE TABLE IF NOT EXISTS task_exam_question (
    exam_id UUID NOT NULL REFERENCES task_exam(id), task_id UUID NOT NULL,
    version_id UUID NOT NULL REFERENCES task_publication(id), title TEXT NOT NULL,
    ordinal INTEGER NOT NULL, max_points INTEGER NOT NULL CHECK (max_points BETWEEN 1 AND 1000),
    PRIMARY KEY (exam_id,task_id), UNIQUE(exam_id,ordinal)
);
CREATE TABLE IF NOT EXISTS task_exam_candidate (
    exam_id UUID NOT NULL REFERENCES task_exam(id), student_id UUID NOT NULL,
    seat INTEGER NOT NULL CHECK(seat > 0), PRIMARY KEY(exam_id,student_id), UNIQUE(exam_id,seat)
);
CREATE INDEX IF NOT EXISTS ix_task_exam_candidate_student ON task_exam_candidate(student_id,exam_id);
