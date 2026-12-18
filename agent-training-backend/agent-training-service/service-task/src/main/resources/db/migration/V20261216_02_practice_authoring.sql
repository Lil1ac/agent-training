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
