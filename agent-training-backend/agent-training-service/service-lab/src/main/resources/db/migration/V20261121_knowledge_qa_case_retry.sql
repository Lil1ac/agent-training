BEGIN;

-- 单用例重判使用已有队列与领取令牌，旧任务沿用原来的逐用例追加路径。
ALTER TABLE lab_workflow_evaluation
    ADD COLUMN IF NOT EXISTS retry_case_index INTEGER CHECK (retry_case_index >= 0);

COMMIT;
