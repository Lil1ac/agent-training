-- 会话沿用原运行单。一次成功运行就是一对不可变的问答，重发无需复制历史或另建消息。
ALTER TABLE lab_workflow_run ADD COLUMN IF NOT EXISTS chat_id UUID;
ALTER TABLE lab_workflow_run ADD COLUMN IF NOT EXISTS chat_parent_id UUID;
ALTER TABLE lab_workflow_run ADD COLUMN IF NOT EXISTS chat_turn INTEGER;
-- 活跃和结果不明的请求也占用轮次。只有明确取消或失败后才允许从同一父消息发起新请求。
CREATE UNIQUE INDEX IF NOT EXISTS ux_lab_chat_turn ON lab_workflow_run(chat_id, chat_turn)
    WHERE chat_id IS NOT NULL AND status NOT IN ('FAILED','STOPPED');
