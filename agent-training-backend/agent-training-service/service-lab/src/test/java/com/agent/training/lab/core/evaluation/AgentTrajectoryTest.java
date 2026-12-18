package com.agent.training.lab.core.evaluation;

import com.agent.training.workflow.client.NodeRuntimeClient.OutputContract;
import com.agent.training.workflow.client.NodeRuntimeClient.Workload;
import com.agent.training.lab.common.runtime.NodeCapabilities;
import com.agent.training.lab.common.runtime.student.*;
import com.agent.training.lab.core.validation.WorkflowResourceAuthorization;
import com.agent.training.model.client.PlatformModelClient;
import com.agent.training.model.dto.PlatformModelBinding;
import com.agent.training.task.dto.GenericGradingConfig;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.Status.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class AgentTrajectoryTest {
    private static final String GRAPH = """
            {"nodes":[
             {"id":"s","data":{"type":"start","variables":[]}},
             {"id":"m","data":{"type":"agent","model":{"provider":"p","name":"m","mode":"chat"},
                 "instruction":"使用工具","query":"查书","max_steps":4,"tools":["text.length","mcp.catalog"]}},
             {"id":"z","data":{"type":"end","outputs":[{"variable":"answer","value_selector":["m","text"]}]}}],
             "edges":[{"source":"s","target":"m"},{"source":"m","target":"z"}]}
            """;
    private static final String CHECK = """
            {"id":"steps","label":"核对调用","type":"TRAJECTORY","output":"answer","outputFormat":"TEXT",
             "expected":{"agentId":"m","maxCalls":1,"maxTokens":80,"paths":[
                [{"tool":"mcp.catalog","arguments":{"query":"私有书名"},"response":"卷二","cite":"text"}],
                [{"tool":"text.length","arguments":{"text":"书名"},"cite":"value"}]
             ]}}
            """;
    private static final String LOOKUP = """
            {"type":"tool","name":"mcp.catalog","arguments":{"query":"私有书名"}}
            """;
    private static final String LENGTH = """
            {"type":"tool","name":"text.length","arguments":{"text":"书名"}}
            """;
    private static final String FINAL = """
            {"type":"final","text":"卷二 第 2 本"}
            """;

    private final ObjectMapper json = new ObjectMapper();
    private final PlatformModelClient models = mock(PlatformModelClient.class);
    private final NodeCapabilities nodes = mock(NodeCapabilities.class);
    private final McpToolRegistry tools = new McpToolRegistry();
    private final WorkflowResourceAuthorization access = mock(WorkflowResourceAuthorization.class);
    private final StudentWorkflowEngine student = new StudentWorkflowEngine(json, models, null, access, nodes,
            new HttpNodeRegistry(), new CodeSandbox("", "", "1"), tools);
    private final GenericEvaluationJudge judge = mock(GenericEvaluationJudge.class);
    private final GenericEvaluationRunner runner = new GenericEvaluationRunner(null, access,
            new KnowledgeQaEngine(json, student, nodes), judge, json);
    private final AtomicInteger sent = new AtomicInteger();
    private HttpServer server;

    private MeetingNotesEvaluation.Case preview(String graph, String check, Long inputTokens, String... replies) throws Exception {
        if (server == null) {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/tools", exchange -> {
                sent.incrementAndGet();
                exchange.sendResponseHeaders(503, -1);
                exchange.close();
            });
            server.start();
        }
        tools.setTools(Map.of("catalog", new McpToolRegistry.Tool(
                URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/tools"),
                "lookup", "查书", Map.of("query", "string"), "", "1", 1, true)));
        when(models.resolveChat("p", "m")).thenReturn(new PlatformModelBinding(UUID.randomUUID(), "llm", "p", "m", 1L));
        var call = new AtomicInteger();
        doAnswer(invocation -> {
            int i = call.getAndIncrement();
            if (i == 1 && replies[0].equals(LOOKUP)) {
                var messages = invocation.<List<NodeCapabilities.Message>>getArgument(2);
                assertThat(messages.get(messages.size() - 1).content()).contains("卷二");
            }
            return new NodeCapabilities.Completion(replies[i], inputTokens, 3L);
        }).when(nodes).complete(any(), any(), any(), any(), eq(Workload.GRADING), eq(OutputContract.OBJECT));
        var test = new GenericGradingConfig.Case("校验", Map.of(), List.of(json.readValue(check, GenericGradingConfig.Check.class)));
        var config = new GenericGradingConfig(1, true, null, null, List.of(test), null, null, null, null);
        return runner.preview(json.readValue(graph, new TypeReference<>() {}), config, UUID.randomUUID(), UUID.randomUUID());
    }

    @AfterEach void close() {
        student.close();
        if (server != null) server.stop(0);
        assertThat(sent).hasValue(0);
        verifyNoInteractions(judge);
    }

    @Test void acceptsEitherRealOrSimulatedPathWithoutLeakingArgumentsIntoDiagnostics() throws Exception {
        var result = preview(GRAPH, CHECK, 5L, LOOKUP, FINAL);
        assertThat(result.status()).isEqualTo(PASSED);
        assertThat(json.writeValueAsString(result.checks())).contains("mcp.catalog", "16").doesNotContain("私有书名", "卷二");
        assertThat(preview(GRAPH, CHECK, 5L, LENGTH, FINAL).status()).isEqualTo(PASSED);
    }

    @Test void rejectsLuckyAnswersBadArgumentsMissingCitationsAndExcessiveCalls() throws Exception {
        assertThat(preview(GRAPH, CHECK, 5L, FINAL).status()).isEqualTo(FAILED);
        assertThat(preview(GRAPH, CHECK, 5L, LOOKUP.replace("私有书名", "另一书名"), FINAL).status()).isEqualTo(FAILED);
        assertThat(preview(GRAPH, CHECK, 5L, LENGTH, FINAL.replace("2", "12")).status()).isEqualTo(FAILED);
        assertThat(preview(GRAPH, CHECK, 5L, LENGTH, LOOKUP, FINAL).status()).isEqualTo(FAILED);
        assertThat(preview(GRAPH, CHECK, 41L, LENGTH, FINAL).status()).isEqualTo(FAILED);
        assertThat(preview(GRAPH, CHECK, null, LENGTH, FINAL).status()).isEqualTo(ERROR);
    }

    @Test void unboundExternalAgentNeverStarts() throws Exception {
        var rule = CHECK.replace("\"agentId\":\"m\"", "\"agentId\":\"x\"");
        assertThat(preview(GRAPH, rule, 2L, FINAL).status()).isEqualTo(FAILED);
        verifyNoInteractions(nodes);
    }
}
