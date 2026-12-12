BEGIN;

ALTER TABLE lab_workflow_evaluation DROP CONSTRAINT IF EXISTS lab_workflow_evaluation_status_check;

-- 只转换尚无成绩的旧状态，保留原始用例证据和已确认的历史结论。
-- 状态迁移期间暂停结果通知，避免把历史待处理项批量补发给学生。
ALTER TABLE lab_workflow_evaluation DISABLE TRIGGER lab_submission_verdict_notice;
UPDATE lab_workflow_evaluation
   SET status='ERROR', reason='历史答卷未完成评测'
 WHERE status='REVIEW_REQUIRED';
ALTER TABLE lab_workflow_evaluation ENABLE TRIGGER lab_submission_verdict_notice;
ALTER TABLE lab_workflow_evaluation ADD CONSTRAINT lab_workflow_evaluation_status_check
    CHECK (status IN ('PENDING','RUNNING','PASSED','FAILED','ERROR'));

DELETE FROM lab_submission_notice_outbox WHERE kind='REVIEW_REQUIRED';

CREATE OR REPLACE FUNCTION lab_stamp_auto_verdict() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.status='RUNNING' AND NEW.status IN ('PASSED','FAILED','ERROR') THEN
        NEW.auto_finished_at := COALESCE(OLD.auto_finished_at,clock_timestamp());
    END IF;
    RETURN NEW;
END $$;

CREATE OR REPLACE FUNCTION lab_exam_verdict() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.status IN ('PASSED','FAILED') AND EXISTS
            (SELECT 1 FROM lab_exam_answer WHERE submitted_run_id=NEW.submitted_run_id)
       AND (NEW.total_cases IS NULL OR NEW.total_cases<=0 OR jsonb_array_length(NEW.case_results)<>NEW.total_cases
            OR EXISTS (SELECT 1 FROM jsonb_array_elements(NEW.case_results) c
                       WHERE COALESCE(c->>'status','') NOT IN ('PASSED','FAILED')))
    THEN NEW.status := 'ERROR'; END IF;
    RETURN NEW;
END;
$$;

CREATE OR REPLACE FUNCTION lab_submission_notice() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    notice_kind text;
    verdict text;
BEGIN
    IF TG_TABLE_NAME = 'lab_workflow_submission' THEN
        notice_kind := 'SUBMITTED';
    ELSE
        IF TG_OP = 'UPDATE' AND NEW.status IS NOT DISTINCT FROM OLD.status THEN RETURN NEW; END IF;
        IF NEW.status IN ('PASSED','FAILED','ERROR') THEN
            notice_kind := 'RESULT_READY';
            verdict := NEW.status;
        ELSE
            RETURN NEW;
        END IF;
    END IF;
    INSERT INTO lab_submission_notice_outbox(submitted_run_id,task_id,exam_id,recipient_id,kind,verdict)
        SELECT r.id,r.task_id,r.exam_id,r.user_id,notice_kind,verdict
        FROM lab_workflow_run r WHERE r.id=NEW.submitted_run_id;
    RETURN NEW;
END;
$$;

COMMIT;
