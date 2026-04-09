-- 为支持水杉SSO联邦身份，新增字段到users表
-- 首次登录时通过external_id关联水杉用户，本地保留UUID用于所有外键关联

ALTER TABLE users ADD COLUMN IF NOT EXISTS external_id VARCHAR(255);
ALTER TABLE users ADD COLUMN IF NOT EXISTS external_type VARCHAR(50) DEFAULT 'shui_shan';
ALTER TABLE users ADD COLUMN IF NOT EXISTS external_info JSONB;

-- 为external_id添加唯一约束（允许null，null值不受唯一约束限制）
CREATE UNIQUE INDEX IF NOT EXISTS idx_users_external_id ON users(external_id) WHERE external_id IS NOT NULL;

-- 迁移：如果是SSO用户（external_type有值但external_id为空），用username填充external_id
-- 这种情况发生在影子用户已存在但未记录external_id的情况
UPDATE users SET external_id = username WHERE external_type = 'shui_shan' AND external_id IS NULL;

-- 标记已废弃字段（password列对SSO用户可为null）
COMMENT ON COLUMN users.password IS 'SSO federated users may have null password';
COMMENT ON COLUMN users.external_id IS 'External SSO provider user ID, e.g. shui_shan user id';
COMMENT ON COLUMN users.external_type IS 'SSO provider type: shui_shan, etc.';
COMMENT ON COLUMN users.external_info IS 'Raw SSO user info JSON from provider';