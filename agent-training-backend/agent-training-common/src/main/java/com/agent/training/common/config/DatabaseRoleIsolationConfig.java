package com.agent.training.common.config;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;

/** 隔离部署的启动门禁：防止旧的共享数据源环境变量覆盖服务专用账号。 */
@Configuration(proxyBeanMethods = false)
@Profile("db-isolated")
public class DatabaseRoleIsolationConfig {
    private static final Map<String, String> ROLES = Map.of(
            "agent-service-user", "agent_user",
            "agent-service-task", "agent_task",
            "agent-service-lab", "agent_lab",
            "agent-service-execution", "agent_execution",
            "agent-service-dify-admin", "agent_dify_admin");

    @Bean
    InitializingBean verifyDatabaseRole(DataSource dataSource, Environment environment) {
        return () -> verify(dataSource, environment.getRequiredProperty("spring.application.name"));
    }

    static void verify(DataSource dataSource, String serviceName) throws SQLException {
        String expected = ROLES.get(serviceName);
        if (expected == null) {
            throw new IllegalStateException("db-isolated 仅用于五个数据库业务服务");
        }
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet row = statement.executeQuery("""
                     SELECT current_user AS role_name,
                         r.rolsuper OR r.rolcreatedb OR r.rolcreaterole OR r.rolreplication
                         OR r.rolbypassrls OR r.rolinherit
                         OR EXISTS (SELECT 1 FROM pg_auth_members m WHERE m.member=r.oid)
                         OR EXISTS (SELECT 1 FROM pg_shdepend d WHERE d.refclassid='pg_authid'::regclass
                                    AND d.refobjid=r.oid AND d.deptype='o')
                         OR has_database_privilege(current_user,current_database(),'CREATE')
                         OR has_database_privilege(current_user,current_database(),'TEMPORARY')
                         OR has_schema_privilege(current_user,'public','CREATE') AS elevated
                     FROM pg_roles r WHERE r.rolname=current_user
                     """)) {
            // 不记录 JDBC URL、密码或原始连接属性。完整表权限由部署脚本 check 校验。
            if (!row.next() || !expected.equals(row.getString("role_name")) || row.getBoolean("elevated")) {
                throw new IllegalStateException("数据库账号隔离校验失败，请使用本服务的受限账号并执行 service_roles.py check");
            }
        }
    }
}
