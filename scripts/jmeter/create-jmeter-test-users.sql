-- 用途：
-- 1. 批量创建 50 个 JMeter 测试学生账号
-- 2. 使用本次隔离测试环境指定的密码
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
    'USER' AS role,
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

-- 三、导出 JMeter 所需的测试数据字段
-- 说明：
-- - 这里默认 mode=standard
-- - task_id 先留空，你把结果导出来后填真实 task_id
-- - graph_data_json 默认 {}
SELECT
    username,
    'REPLACE_WITH_TEST_PASSWORD' AS password,
    '' AS task_id,
    'standard' AS mode,
    '' AS keyword,
    1 AS page,
    10 AS size,
    '{}' AS graph_data_json
FROM users
WHERE username LIKE 'jmeter_stu_%'
ORDER BY username;

-- 四、如果需要删除这批测试账号，可执行下面这段
-- DELETE FROM users
-- WHERE username LIKE 'jmeter_stu_%';
