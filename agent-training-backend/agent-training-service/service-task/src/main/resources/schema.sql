-- 任务仓库表
CREATE TABLE IF NOT EXISTS task_repository (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name VARCHAR(255),
    description TEXT,
    template_graph JSONB DEFAULT '{}'::jsonb,
    task_type VARCHAR(50),
    standard_step_protocol JSONB DEFAULT '{}'::jsonb,
    difficulty VARCHAR(50),
    tags VARCHAR(255),
    sort_order INTEGER DEFAULT 0,
    reference_graph JSONB DEFAULT '{}'::jsonb,
    publish_status VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    runtime_monitor_teacher_id UUID,
    published_version_id UUID,
    published_at TIMESTAMP WITH TIME ZONE,
    workflow_mode VARCHAR(16) NOT NULL CHECK (workflow_mode IN ('workflow','chat')),
    test_cases JSONB DEFAULT '[]'::jsonb,
    meeting_notes_grading JSONB,
    knowledge_qa_grading JSONB,
    generic_grading JSONB,
    practice_trials JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    deleted INTEGER DEFAULT 0
);
-- 每个出题任务只属于提交教师。检查点包含私有用例，不进入教学发布快照或学生接口。
CREATE TABLE IF NOT EXISTS practice_authoring_job (
    id UUID PRIMARY KEY,
    owner_id UUID NOT NULL,
    request_id UUID NOT NULL,
    ordinal INTEGER NOT NULL CHECK (ordinal BETWEEN 1 AND 5),
    task_id UUID REFERENCES task_repository(id),
    request JSONB NOT NULL,
    progress JSONB NOT NULL,
    stage VARCHAR(24) NOT NULL CHECK (stage IN ('GENERATING','PREPARING','TESTING','REPAIRING','RETESTING')),
    status VARCHAR(16) NOT NULL CHECK (status IN ('QUEUED','RUNNING','PASSED','REVIEW','CANCELLED','ERROR','UNKNOWN')),
    message TEXT,
    lease_id UUID,
    lease_until TIMESTAMPTZ,
    stop_requested BOOLEAN NOT NULL DEFAULT false,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(owner_id,request_id,ordinal),
    CHECK ((status='RUNNING')=(lease_id IS NOT NULL AND lease_until IS NOT NULL))
);
CREATE INDEX IF NOT EXISTS ix_practice_authoring_recent ON practice_authoring_job(owner_id,created_at DESC,ordinal);
CREATE INDEX IF NOT EXISTS ix_practice_authoring_ready ON practice_authoring_job(created_at,ordinal,id)
    WHERE status IN ('QUEUED','RUNNING');
CREATE UNIQUE INDEX IF NOT EXISTS ux_practice_authoring_running ON practice_authoring_job(owner_id)
    WHERE status='RUNNING';

-- 发布快照只追加；任务软删除/下架仍保留历史教学内容。
CREATE TABLE IF NOT EXISTS task_publication (
    id UUID PRIMARY KEY,
    task_id UUID NOT NULL REFERENCES task_repository(id),
    snapshot JSONB NOT NULL,
    meeting_notes_grading JSONB,
    knowledge_qa_grading JSONB,
    generic_grading JSONB,
    published_at TIMESTAMPTZ NOT NULL,
    CHECK ((snapshot->>'id')::uuid = task_id),
    CHECK ((snapshot->>'publishedVersionId')::uuid = id)
);
CREATE INDEX IF NOT EXISTS ix_task_publication_task ON task_publication(task_id,published_at);
CREATE OR REPLACE FUNCTION task_publication_immutable() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Task publication snapshots are immutable';
END;
$$;
CREATE OR REPLACE TRIGGER task_publication_no_update BEFORE UPDATE ON task_publication
    FOR EACH ROW EXECUTE FUNCTION task_publication_immutable();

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

-- 历史试卷沿用原名单；只有新发布的公开测试出现在学习目录。
ALTER TABLE task_exam ADD COLUMN IF NOT EXISTS public_test BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE task_exam ALTER COLUMN ends_at DROP NOT NULL;
CREATE INDEX IF NOT EXISTS ix_task_public_test_catalog ON task_exam(starts_at DESC,id) WHERE public_test;
CREATE INDEX IF NOT EXISTS ix_task_public_test_owner ON task_exam(owner_id,starts_at DESC,id) WHERE public_test;
