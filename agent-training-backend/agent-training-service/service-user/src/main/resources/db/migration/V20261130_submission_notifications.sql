CREATE TABLE IF NOT EXISTS user_submission_notice (
    event_id UUID NOT NULL, recipient_id UUID NOT NULL, submitted_run_id UUID NOT NULL,
    task_id UUID NOT NULL, exam_id UUID, kind VARCHAR(24) NOT NULL, verdict VARCHAR(10),
    reviewed BOOLEAN NOT NULL, occurred_at TIMESTAMPTZ NOT NULL, read_at TIMESTAMPTZ,
    PRIMARY KEY (event_id,recipient_id)
);
CREATE INDEX IF NOT EXISTS ix_user_submission_notice_list
    ON user_submission_notice(recipient_id,occurred_at DESC,event_id DESC);
CREATE INDEX IF NOT EXISTS ix_user_submission_notice_unread ON user_submission_notice(recipient_id) WHERE read_at IS NULL;
