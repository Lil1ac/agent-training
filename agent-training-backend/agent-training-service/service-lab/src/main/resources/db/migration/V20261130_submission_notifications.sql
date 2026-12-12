-- 业务状态与待投递事件同事务提交；只记收件人和公开结果，不复制隐藏用例。
CREATE TABLE IF NOT EXISTS lab_submission_notice_outbox (
    event_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    submitted_run_id UUID NOT NULL,
    task_id UUID NOT NULL,
    exam_id UUID,
    recipient_id UUID,
    kind VARCHAR(24) NOT NULL,
    verdict VARCHAR(10),
    reviewed BOOLEAN NOT NULL DEFAULT false,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    available_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS ix_submission_notice_ready ON lab_submission_notice_outbox(available_at,event_id);

CREATE OR REPLACE FUNCTION lab_submission_notice() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    notice_kind text;
    verdict text;
    reviewed boolean := false;
BEGIN
    IF TG_TABLE_NAME = 'lab_workflow_submission' THEN
        notice_kind := 'SUBMITTED';
    ELSE
        IF TG_OP = 'UPDATE' AND NEW.status IS NOT DISTINCT FROM OLD.status THEN RETURN NEW; END IF;
        IF NEW.status = 'REVIEW_REQUIRED' THEN
            notice_kind := 'REVIEW_REQUIRED';
        ELSIF NEW.status IN ('PASSED','FAILED') THEN
            notice_kind := 'RESULT_READY';
            verdict := NEW.status;
            reviewed := NEW.reviewer_id IS NOT NULL;
        ELSE
            RETURN NEW;
        END IF;
    END IF;
    INSERT INTO lab_submission_notice_outbox(submitted_run_id,task_id,exam_id,recipient_id,kind,verdict,reviewed)
        SELECT r.id,r.task_id,r.exam_id,
               CASE WHEN notice_kind='REVIEW_REQUIRED' THEN e.owner_id ELSE r.user_id END,
               notice_kind,verdict,reviewed
        FROM lab_workflow_run r LEFT JOIN lab_exam e ON e.id=r.exam_id WHERE r.id=NEW.submitted_run_id;
    RETURN NEW;
END;
$$;

CREATE OR REPLACE TRIGGER lab_submission_receipt AFTER INSERT ON lab_workflow_submission
    FOR EACH ROW EXECUTE FUNCTION lab_submission_notice();
-- AFTER 看到 lab_exam_verdict 修正后的结论，结算失败则整个事务及通知一起回滚。
CREATE OR REPLACE TRIGGER lab_submission_verdict_notice AFTER INSERT OR UPDATE ON lab_workflow_evaluation
    FOR EACH ROW EXECUTE FUNCTION lab_submission_notice();
