-- 用途：
-- 1. 批量创建 50 个 JMeter 测试学生账号
-- 3. 账号名与 classroom-run-chain-data.example.csv 对应
-- 3. 可直接导出成 test-data.csv 所需格式
--
-- 适用前提：
-- - PostgreSQL
-- - 当前项目 users 表结构以 service-user/schema.sql 为准
-- - 当前登录密码校验逻辑使用 MD5
--   参考：service-user/src/main/java/com/agent/training/user/service/impl/UserServiceImpl.java
--
-- 执行建议：
-- - 正式插入前，先把账号前缀和邮箱域名改成你自己的测试口径
-- - 如果你只想先建 10 个，把 generate_series(1, 50) 改成 generate_series(1, 10)

-- 使用 psql 15+ 执行。运行前在本地设置 JMETER_TEST_PASSWORD。
\set ON_ERROR_STOP on
\getenv jmeter_password JMETER_TEST_PASSWORD
BEGIN;

-- 一、批量创建测试学生账号
-- 账号格式：jmeter_stu_001 ~ jmeter_stu_050
INSERT INTO users (
    username,
    password,
    email,
    role,
    deleted,
    external_id,
    external_type,
    external_info
)
SELECT
    format('jmeter_stu_%s', lpad(gs::text, 3, '0')) AS username,
    md5(NULLIF(:'jmeter_password', '')) AS password,
    format('jmeter_stu_%s@test.local', lpad(gs::text, 3, '0')) AS email,
    'student' AS role,
    0 AS deleted,
    NULL AS external_id,
    NULL AS external_type,
    NULL AS external_info
FROM generate_series(1, 50) AS gs
ON CONFLICT (username) DO NOTHING;

COMMIT;

-- 二、核对插入结果
SELECT
    id,
    username,
    email,
    role,
    deleted,
    created_at
FROM users
WHERE username LIKE 'jmeter_stu_%'
ORDER BY username;
