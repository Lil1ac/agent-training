CREATE TABLE IF NOT EXISTS student_standard_state (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL,
    task_id UUID NOT NULL,
    current_step_index INTEGER NOT NULL DEFAULT 0,
    completed_steps JSONB NOT NULL DEFAULT '[]'::jsonb,
    graph_data JSONB,
    protocol_version VARCHAR(64) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    deleted INTEGER DEFAULT 0
);

CREATE UNIQUE INDEX IF NOT EXISTS ux_student_standard_state_user_task_active
    ON student_standard_state (user_id, task_id)
    WHERE deleted = 0;

CREATE INDEX IF NOT EXISTS ix_student_standard_state_task_created
    ON student_standard_state (task_id, created_at);

