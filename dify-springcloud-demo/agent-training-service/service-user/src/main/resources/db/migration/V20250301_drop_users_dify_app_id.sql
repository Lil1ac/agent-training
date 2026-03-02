-- 工作流已改为 App 池，不再按用户绑定 Dify App
ALTER TABLE users DROP COLUMN IF EXISTS dify_app_id;
