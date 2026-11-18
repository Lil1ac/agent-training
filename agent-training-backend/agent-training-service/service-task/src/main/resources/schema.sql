-- 任务仓库表
CREATE TABLE IF NOT EXISTS task_repository (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name VARCHAR(255),
    description TEXT,
    dify_app_id VARCHAR(255),
    template_graph JSONB DEFAULT '{}'::jsonb,
    task_type VARCHAR(50),
    standard_step_protocol JSONB DEFAULT '{}'::jsonb,
    difficulty VARCHAR(50),
    tags VARCHAR(255),
    sort_order INTEGER DEFAULT 0,
    dify_graph JSONB DEFAULT '{}'::jsonb,
    publish_status VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    runtime_monitor_teacher_id UUID,
    published_version_id UUID,
    published_at TIMESTAMP WITH TIME ZONE,
    dify_app_name VARCHAR(255),
    dify_app_mode VARCHAR(50),
    dify_graph_updated_at TIMESTAMP WITH TIME ZONE,
    test_cases JSONB DEFAULT '[]'::jsonb,
    meeting_notes_grading JSONB,
    knowledge_qa_grading JSONB,
    generic_grading JSONB,
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    deleted INTEGER DEFAULT 0
);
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
