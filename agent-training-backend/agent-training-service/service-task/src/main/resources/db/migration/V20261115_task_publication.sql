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
COMMIT;
