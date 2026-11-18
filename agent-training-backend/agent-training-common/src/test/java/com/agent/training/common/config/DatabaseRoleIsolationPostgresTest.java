package com.agent.training.common.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.postgresql.ds.PGSimpleDataSource;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 由 scripts/database/verify_isolation.py 建立的隔离 PostgreSQL 提供真实登录账号。 */
@EnabledIfEnvironmentVariable(named = "ROLE_ISOLATION_TEST_JDBC_URL", matches = ".+")
class DatabaseRoleIsolationPostgresTest {
    @Test
    void allFiveServiceAccountsPassTheActualCatalogQuery() {
        for (String service : new String[]{"user", "task", "lab", "execution", "dify-admin"}) {
            assertThatCode(() -> DatabaseRoleIsolationConfig.verify(source("agent_" + service.replace('-', '_')),
                    "agent-service-" + service)).doesNotThrowAnyException();
        }
    }

    @Test
    void anotherServiceAccountIsRejected() {
        assertThatThrownBy(() -> DatabaseRoleIsolationConfig.verify(source("agent_user"), "agent-service-task"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("数据库账号隔离校验失败");
    }

    private PGSimpleDataSource source(String role) {
        PGSimpleDataSource source = new PGSimpleDataSource();
        source.setURL(System.getenv("ROLE_ISOLATION_TEST_JDBC_URL"));
        source.setUser(role);
        source.setPassword(System.getenv("ROLE_ISOLATION_TEST_" + role.toUpperCase() + "_PASSWORD"));
        return source;
    }
}
