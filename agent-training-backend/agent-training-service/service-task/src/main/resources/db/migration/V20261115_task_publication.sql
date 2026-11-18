BEGIN;
ALTER TABLE task_repository ADD COLUMN IF NOT EXISTS published_version_id UUID;
-- 发布快照只追加；任务软删除/下架仍保留历史教学内容。
CREATE TABLE IF NOT EXISTS task_publication (
    id UUID PRIMARY KEY,
    task_id UUID NOT NULL REFERENCES task_repository(id),
    snapshot JSONB NOT NULL,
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
-- 升级时仅为当前已发布内容建基线；绝不把历史运行冒充为此版本。
WITH pending AS (
    SELECT t.*,gen_random_uuid() AS version_id FROM task_repository t
    WHERE publish_status='PUBLISHED' AND published_version_id IS NULL AND deleted=0 FOR UPDATE
), inserted AS (
    INSERT INTO task_publication(id,task_id,snapshot,published_at)
    SELECT t.version_id,t.id,jsonb_build_object(
        'id', t.id,
        'name', t.name,
        'description', t.description,
        'difyAppId', t.dify_app_id,
        'templateGraph', t.template_graph,
        'taskType', t.task_type,
        'standardStepProtocol', t.standard_step_protocol,
        'difficulty', t.difficulty,
        'sortOrder', t.sort_order,
        'difyGraph', t.dify_graph,
        'difyAppName', t.dify_app_name,
        'difyAppMode', t.dify_app_mode,
        'difyGraphUpdatedAt', t.dify_graph_updated_at,
        'testCases', t.test_cases,
        'createdAt', t.created_at,
        'updatedAt', t.updated_at,
        'tags', COALESCE((SELECT jsonb_agg(trim(tag)) FROM unnest(string_to_array(t.tags, ',')) AS tag WHERE trim(tag) <> ''), '[]'::jsonb),
        'publishStatus', 'PUBLISHED',
        'publishedAt', COALESCE(t.published_at,t.updated_at,CURRENT_TIMESTAMP),
        'publishedVersionId', t.version_id
    ),COALESCE(t.published_at,t.updated_at,CURRENT_TIMESTAMP) FROM pending t
    RETURNING id,task_id
)
UPDATE task_repository t SET published_version_id=p.id FROM inserted p WHERE t.id=p.task_id;
COMMIT;
