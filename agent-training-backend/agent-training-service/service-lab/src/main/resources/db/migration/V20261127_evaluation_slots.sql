-- 全部 Lab 实例共享一个正式评测预算。下调时在途用例自然完成。
CREATE TABLE IF NOT EXISTS lab_evaluation_budget (
    id INTEGER PRIMARY KEY CHECK (id=1),
    max_active INTEGER NOT NULL CHECK (max_active >= 0)
);
INSERT INTO lab_evaluation_budget(id,max_active) VALUES (1,1) ON CONFLICT (id) DO NOTHING;

ALTER TABLE lab_workflow_evaluation ADD COLUMN IF NOT EXISTS prepared_token UUID;
ALTER TABLE lab_workflow_evaluation ADD COLUMN IF NOT EXISTS first_started_at TIMESTAMPTZ;
ALTER TABLE lab_workflow_evaluation ADD COLUMN IF NOT EXISTS auto_finished_at TIMESTAMPTZ;
ALTER TABLE lab_workflow_evaluation ADD COLUMN IF NOT EXISTS capacity_refusals INTEGER NOT NULL DEFAULT 0;
CREATE INDEX IF NOT EXISTS ix_lab_evaluation_running ON lab_workflow_evaluation(claim_until) WHERE status='RUNNING';

-- 第一次得到自动结论（含待复核）时停止自动判题计时。教师复核和重判保留原时间。
CREATE OR REPLACE FUNCTION lab_stamp_auto_verdict() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.status='RUNNING' AND NEW.status IN ('PASSED','FAILED','REVIEW_REQUIRED') THEN
        NEW.auto_finished_at := COALESCE(OLD.auto_finished_at,clock_timestamp());
    END IF;
    RETURN NEW;
END $$;
CREATE OR REPLACE TRIGGER lab_stamp_auto_verdict BEFORE UPDATE OF status ON lab_workflow_evaluation
    FOR EACH ROW EXECUTE FUNCTION lab_stamp_auto_verdict();
