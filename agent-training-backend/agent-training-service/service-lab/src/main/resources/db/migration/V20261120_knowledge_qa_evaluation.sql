-- 既有交卷记录均为会议纪要；新记录登记各自的判题类型。
ALTER TABLE lab_workflow_evaluation
    ADD COLUMN IF NOT EXISTS evaluation_type VARCHAR(20) NOT NULL DEFAULT 'MEETING_NOTES'
        CHECK (evaluation_type IN ('MEETING_NOTES','KNOWLEDGE_QA'));
