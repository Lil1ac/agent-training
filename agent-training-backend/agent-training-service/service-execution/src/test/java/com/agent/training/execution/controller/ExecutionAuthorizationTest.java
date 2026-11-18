package com.agent.training.execution.controller;

import com.agent.training.common.exception.GlobalExceptionHandler;
import com.agent.training.common.interceptor.AdminAuthInterceptor;
import com.agent.training.common.interceptor.RequestAuthenticationInterceptor;
import com.agent.training.common.utils.JwtUtils;
import com.agent.training.execution.converter.ExecutionTraceConverter;
import com.agent.training.execution.dto.ExecutionTraceListDTO;
import com.agent.training.execution.entity.ExecutionTrace;
import com.agent.training.execution.mapper.ExecutionTraceMapper;
import com.agent.training.execution.service.ExecutionService;
import com.agent.training.execution.service.SnapshotService;
import com.agent.training.execution.service.impl.ExecutionServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ExecutionAuthorizationTest {
    private final UUID student = UUID.randomUUID();
    private final JwtUtils jwt = new JwtUtils(UUID.randomUUID().toString(), 60_000, 120_000);
    private final ExecutionService executions = mock(ExecutionService.class);
    private final SnapshotService snapshots = mock(SnapshotService.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = buildMvc(executions);
    }

    private MockMvc buildMvc(ExecutionService service) {
        var converter = new ExecutionTraceConverter();
        return MockMvcBuilders.standaloneSetup(
                        new ExecutionController(service, converter, snapshots),
                        new ExecutionTraceController(service, converter))
                .addInterceptors(new RequestAuthenticationInterceptor(jwt), new AdminAuthInterceptor())
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @Test
    void bothTraceEndpointsAndSnapshotsDenyOtherStudentsButAllowTeacherReview() throws Exception {
        var trace = new ExecutionTrace();
        trace.setId(UUID.randomUUID());
        trace.setUserId(UUID.randomUUID());
        when(executions.getById(trace.getId())).thenReturn(trace);
        for (String path : new String[]{"/api/executions/trace/", "/api/execution-trace/"}) {
            mvc.perform(get(path + trace.getId()).header("Authorization", token("student")))
                    .andExpect(status().isForbidden());
            mvc.perform(get(path + trace.getId()).header("Authorization", token("teacher")))
                    .andExpect(status().isOk());
        }
        mvc.perform(get("/api/executions/snapshots").param("traceId", trace.getId().toString())
                        .header("Authorization", token("student")))
                .andExpect(status().isForbidden());
        verifyNoInteractions(snapshots);
    }

    @Test
    void studentCannotQueryTeacherViewsOrInjectInternalAuditRecords() throws Exception {
        for (String suffix : new String[]{"overview", "executions", "student-task-summary", "report/export"}) {
            mvc.perform(get("/api/execution-trace/teacher/" + suffix).header("Authorization", token("student")))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(post("/internal/executions/save-trace").header("Authorization", token("student"))
                        .header("X-Inner-Action", "true").contentType("application/json").content("{}"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(executions);
    }

    @Test
    void omittedUserFilterInModeStatisticsIsRestrictedToCurrentStudent() throws Exception {
        mvc.perform(get("/api/execution-trace/stats/by-mode").header("Authorization", token("student")))
                .andExpect(status().isOk());
        verify(executions).getStatsByMode(null, student);
    }

    @Test
    void teacherReportExportsMoreThanOneListPageWithTheSameFilters() throws Exception {
        var mapper = mock(ExecutionTraceMapper.class);
        var service = new ExecutionServiceImpl();
        ReflectionTestUtils.setField(service, "executionTraceMapper", mapper);
        var teacherMvc = buildMvc(service);
        UUID taskId = UUID.randomUUID();
        var rows = IntStream.rangeClosed(1, 101).mapToObj(index -> {
            var row = new ExecutionTraceListDTO();
            row.setRunId("matching," + index);
            return row;
        }).toList();
        when(mapper.searchTraces(student, taskId, "SUCCEEDED", "matching", "STANDARD", 5000, 0))
                .thenReturn(rows);
        when(mapper.searchTraces(student, taskId, "SUCCEEDED", "matching", "STANDARD", 100, 0))
                .thenReturn(rows.subList(0, 100));
        when(mapper.countTraces(student, taskId, "SUCCEEDED", "matching", "STANDARD")).thenReturn(101L);

        var report = teacherMvc.perform(get("/api/execution-trace/teacher/report/export")
                        .header("Authorization", token("teacher"))
                        .param("userId", student.toString()).param("taskId", taskId.toString())
                        .param("status", "SUCCEEDED").param("keyword", "matching").param("executionMode", "STANDARD"))
                .andExpect(status().isOk()).andReturn().getResponse();
        assertThat(report.getContentAsString(StandardCharsets.UTF_8).lines().toList())
                .hasSize(102)
                .first().isEqualTo("id,userId,taskId,runId,status,executionMode,durationMs,createdAt");
        assertThat(report.getContentAsString(StandardCharsets.UTF_8)).endsWith(",,,\"matching,101\",,,,\n");
        verify(mapper, never()).countTraces(any(), any(), any(), any(), any());

        teacherMvc.perform(get("/api/execution-trace/teacher/executions")
                        .header("Authorization", token("teacher"))
                        .param("userId", student.toString()).param("taskId", taskId.toString())
                        .param("status", "SUCCEEDED").param("keyword", "matching").param("executionMode", "STANDARD")
                        .param("size", "5000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(100))
                .andExpect(jsonPath("$.pageSize").value(100))
                .andExpect(jsonPath("$.total").value(101));
    }

    private String token(String role) {
        return "Bearer " + jwt.generateAccessToken(student, "test", role);
    }
}
