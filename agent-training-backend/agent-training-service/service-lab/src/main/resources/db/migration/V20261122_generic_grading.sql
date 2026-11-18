-- 保留旧交卷及其类型，仅扩充可登记的正式评测类型。
ALTER TABLE lab_workflow_evaluation DROP CONSTRAINT IF EXISTS lab_workflow_evaluation_evaluation_type_check;
ALTER TABLE lab_workflow_evaluation ADD CONSTRAINT lab_workflow_evaluation_evaluation_type_check
    CHECK (evaluation_type IN ('MEETING_NOTES','KNOWLEDGE_QA','GENERIC'));
