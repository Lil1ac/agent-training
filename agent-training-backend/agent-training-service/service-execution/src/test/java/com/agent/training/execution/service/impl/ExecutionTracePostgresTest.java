package com.agent.training.execution.service.impl;

import com.agent.training.common.handler.MyUUIDTypeHandler;
import com.agent.training.common.workflow.stream.StreamEventType;
import com.agent.training.execution.entity.ExecutionTrace;
import com.agent.training.execution.mapper.ExecutionTraceMapper;
import com.agent.training.execution.mapper.ExecutionTraceStatsMapper;
import com.agent.training.execution.service.SnapshotService;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionTemplate;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@EnabledIfEnvironmentVariable(named = "LAB_RUN_TEST_JDBC_URL", matches = ".+")
class ExecutionTracePostgresTest {

    @Test
    void rollsBackTraceWhenSnapshotWriteFailsAndAcknowledgesRedeliveryByPrimaryKey() throws Exception {
        String schema = "execution_trace_it_" + UUID.randomUUID().toString().replace("-", "");
        var admin = new JdbcTemplate(dataSource());
        admin.execute("CREATE SCHEMA " + schema);
        try {
            var isolated = dataSource();
            isolated.setCurrentSchema(schema);
            var jdbc = new JdbcTemplate(isolated);
            jdbc.execute(new ClassPathResource("schema.sql").getContentAsString(StandardCharsets.UTF_8));

            var config = new MybatisConfiguration();
            config.setMapUnderscoreToCamelCase(true);
            config.getTypeHandlerRegistry().register(MyUUIDTypeHandler.class);
            config.addMapper(ExecutionTraceMapper.class);
            var factory = new MybatisSqlSessionFactoryBean();
            factory.setDataSource(isolated);
            factory.setConfiguration(config);
            var session = new SqlSessionTemplate(factory.getObject());

            var service = new ExecutionServiceImpl();
            var snapshots = mock(SnapshotService.class);
            doThrow(new IllegalStateException("snapshot write failed")).doNothing().when(snapshots).saveSnapshots(anyList());
            ReflectionTestUtils.setField(service, "baseMapper", session.getMapper(ExecutionTraceMapper.class));
            ReflectionTestUtils.setField(service, "snapshotService", snapshots);

            var trace = new ExecutionTrace();
            trace.setId(UUID.randomUUID());
            trace.setUserId(UUID.randomUUID());
            trace.setTaskId(UUID.randomUUID());
            trace.setTaskVersionId(UUID.randomUUID());
            trace.setWorkflowId(UUID.randomUUID());
            trace.setRunId("engine-run");
            trace.setExecutionMode("STANDARD");
            trace.setStatus("SUCCEEDED");
            trace.setOutputs(Map.of("result", "original"));
            trace.setParsedLogs(Map.of(StreamEventType.KEY_STEPS, List.of(Map.of(
                    StreamEventType.KEY_EVENT, StreamEventType.NODE_FINISHED,
                    StreamEventType.KEY_NODE_ID, "end", StreamEventType.KEY_INDEX, 1))));

            var transactions = new TransactionTemplate(new JdbcTransactionManager(isolated));
            assertThatThrownBy(() -> transactions.execute(status -> service.saveTrace(trace)))
                    .hasMessage("snapshot write failed");
            assertThat(jdbc.queryForObject("SELECT count(*) FROM execution_trace", Long.class)).isZero();
            assertThat(jdbc.queryForObject("SELECT count(*) FROM execution_notice_outbox", Long.class)).isZero();

            assertThat(transactions.execute(status -> service.saveTrace(trace)).getId()).isEqualTo(trace.getId());
            trace.setOutputs(Map.of("result", "late duplicate"));
            var existing = transactions.execute(status -> service.saveTrace(trace));
            assertThat(existing.getOutputs()).isEqualTo(Map.of("result", "original"));
            assertThat(jdbc.queryForObject("SELECT count(*) FROM execution_trace", Long.class)).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM execution_notice_outbox", Long.class)).isZero();
            verify(snapshots, times(2)).saveSnapshots(anyList());
            var converter = new com.agent.training.execution.converter.ExecutionTraceConverter();
            assertThat(converter.toDTO(existing).getTaskVersionId()).isEqualTo(trace.getTaskVersionId());
            assertThat(converter.toEntity(converter.toDTO(existing)).getTaskVersionId()).isEqualTo(trace.getTaskVersionId());
            trace.setTaskVersionId(UUID.randomUUID());
            assertThatThrownBy(() -> transactions.execute(status -> service.saveTrace(trace)))
                    .hasMessageContaining("另一条运行");
        } finally {
            admin.execute("DROP SCHEMA " + schema + " CASCADE");
        }
    }

    @Test
    void teacherStatisticsIgnoreTraceLogsWhileDashboardRetainsTokenAverage() throws Exception {
        String schema = "execution_stats_it_" + UUID.randomUUID().toString().replace("-", "");
        var admin = new JdbcTemplate(dataSource());
        admin.execute("CREATE SCHEMA " + schema);
        try {
            var isolated = dataSource();
            isolated.setCurrentSchema(schema);
            var jdbc = new JdbcTemplate(isolated);
            jdbc.execute(new ClassPathResource("schema.sql").getContentAsString(StandardCharsets.UTF_8));
            UUID taskId = UUID.randomUUID();
            UUID historicalTaskId = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO execution_trace(task_id, status, duration_ms, parsed_logs, deleted)
                    VALUES (?, 'SUCCEEDED', 100, '{"summary":{"total_tokens":24}}', 0),
                           (?, 'STOPPED', 200, '{"summary":{"total_tokens":0}}', 0),
                           (?, 'FAILED', 300, '{"summary":{"total_tokens":"legacy unavailable"}}', 0),
                           (?, 'FAILED', 400, '{}', 1),
                           (?, 'UNKNOWN', NULL, '{}', 0)
                    """, taskId, taskId, historicalTaskId, taskId, taskId);

            var config = new MybatisConfiguration();
            config.addMapper(ExecutionTraceStatsMapper.class);
            var factory = new MybatisSqlSessionFactoryBean();
            factory.setDataSource(isolated);
            factory.setConfiguration(config);
            var stats = new SqlSessionTemplate(factory.getObject()).getMapper(ExecutionTraceStatsMapper.class);

            UUID[] taskIds = {taskId};
            var teacher = stats.summarizeByTaskIds(taskIds).get(0);
            var dashboard = stats.aggregateByTaskIds(taskIds).get(0);
            assertThat(teacher.getTaskId()).isEqualTo(taskId.toString());
            assertThat(teacher.getTotalCount()).isEqualTo(3);
            assertThat(teacher.getSucceededCount()).isEqualTo(1);
            assertThat(teacher.getStoppedCount()).isEqualTo(1);
            assertThat(teacher.getFailedCount()).isZero();
            assertThat(teacher.getAvgDurationMs()).isEqualTo(150.0);
            assertThat(dashboard.getAvgTokens()).isEqualTo(24.0);
            assertThat(stats.summarizeByTaskIds(new UUID[]{historicalTaskId}).get(0).getFailedCount())
                    .isEqualTo(1);

            var global = stats.aggregateGlobal();
            assertThat(global.getTotalCount()).isEqualTo(4);
            assertThat(global.getSucceededCount()).isEqualTo(1);
            assertThat(global.getStoppedCount()).isEqualTo(1);
            assertThat(global.getFailedCount()).isEqualTo(1);
        } finally {
            admin.execute("DROP SCHEMA " + schema + " CASCADE");
        }
    }

    @Test
    void previewPreservesChineseAndWhitespaceAndDropsControlCharacters() throws Exception {
        String schema = "execution_preview_it_" + UUID.randomUUID().toString().replace("-", "");
        var admin = new JdbcTemplate(dataSource());
        admin.execute("CREATE SCHEMA " + schema);
        try {
            var isolated = dataSource();
            isolated.setCurrentSchema(schema);
            var jdbc = new JdbcTemplate(isolated);
            jdbc.execute(new ClassPathResource("schema.sql").getContentAsString(StandardCharsets.UTF_8));
            var task = UUID.randomUUID();
            var student = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO execution_trace(task_id, user_id, status, inputs, outputs, deleted)
                    VALUES (?, ?, 'SUCCEEDED', jsonb_build_object('text', ?::text), jsonb_build_object('answer', ?::text), 0)
                    """, task, student, "查阅《活着》", "木星\t第 5 颗🪐\001");
            var config = new MybatisConfiguration();
            config.setMapUnderscoreToCamelCase(true);
            config.getTypeHandlerRegistry().register(MyUUIDTypeHandler.class);
            config.addMapper(ExecutionTraceMapper.class);
            var factory = new MybatisSqlSessionFactoryBean();
            factory.setDataSource(isolated);
            factory.setConfiguration(config);
            var mapper = new SqlSessionTemplate(factory.getObject()).getMapper(ExecutionTraceMapper.class);
            var row = mapper.searchTraces(student, task, null, null, null, 10, 0).get(0);
            assertThat(row.getInputPreview()).isEqualTo("查阅《活着》");
            assertThat(row.getOutputPreview()).isEqualTo("木星\t第 5 颗🪐");
        } finally {
            admin.execute("DROP SCHEMA " + schema + " CASCADE");
        }
    }

    private static PGSimpleDataSource dataSource() {
        var source = new PGSimpleDataSource();
        source.setURL(System.getenv("LAB_RUN_TEST_JDBC_URL"));
        source.setUser("postgres");
        source.setPassword(System.getenv("LAB_RUN_TEST_DB_PASSWORD"));
        return source;
    }
}
