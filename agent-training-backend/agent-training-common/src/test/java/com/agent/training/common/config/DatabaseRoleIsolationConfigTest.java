package com.agent.training.common.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class DatabaseRoleIsolationConfigTest {
    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(DatabaseRoleIsolationConfig.class);

    @Test
    void existingProfileDoesNotConnectOrRequireDataSource() {
        context.withPropertyValues("spring.profiles.active=dev")
                .run(application -> assertThat(application).hasNotFailed().doesNotHaveBean("verifyDatabaseRole"));
    }

    @Test
    void isolatedProfileRequiresDataSource() {
        context.withPropertyValues("spring.profiles.active=db-isolated", "spring.application.name=agent-service-task")
                .run(application -> assertThat(application).hasFailed());
    }

    @Test
    void validRoleAllowsStartup() throws Exception {
        isolated("agent_task", false).run(application -> assertThat(application).hasNotFailed());
    }

    @Test
    void sharedOrOtherServiceRoleFailsStartup() throws Exception {
        for (String role : new String[]{"postgres", "agent_user"}) {
            isolated(role, false).run(application -> assertThat(application).hasFailed());
        }
    }

    @Test
    void elevatedRoleFailsStartup() throws Exception {
        isolated("agent_task", true).run(application -> assertThat(application).hasFailed());
    }

    private ApplicationContextRunner isolated(String role, boolean elevated) throws Exception {
        DataSource source = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        ResultSet rows = mock(ResultSet.class);
        when(source.getConnection()).thenReturn(connection);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery(anyString())).thenReturn(rows);
        when(rows.next()).thenReturn(true);
        when(rows.getString("role_name")).thenReturn(role);
        when(rows.getBoolean("elevated")).thenReturn(elevated);
        return context.withBean(DataSource.class, () -> source)
                .withPropertyValues("spring.profiles.active=db-isolated", "spring.application.name=agent-service-task");
    }
}
