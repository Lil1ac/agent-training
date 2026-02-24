package com.dify.infra.app.workflow.run.manager;

import com.dify.infra.app.core.DifyAppWebClientProvider;
import com.dify.infra.app.workflow.run.dto.WorkflowRunRequest;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.test.StepVerifier;

import java.lang.reflect.Field;
import java.util.Map;

public class DifyAppWorkflowManagerTest {

    private MockWebServer mockWebServer;

    @BeforeEach
    void setUp() throws Exception {
        mockWebServer = new MockWebServer();
        mockWebServer.start();
    }

    @AfterEach
    void tearDown() throws Exception {
        mockWebServer.shutdown();
    }

    @Test
    void runWorkflow_shouldPostToV1WorkflowsRun() throws Exception {
        mockWebServer.enqueue(new MockResponse()
                .setResponseCode(200)
                .addHeader("Content-Type", "application/json")
                .setBody("""
                        {
                          "workflow_run_id": "wr_1",
                          "task_id": "t_1",
                          "data": {
                            "id": "wr_1",
                            "workflow_id": "wf_1",
                            "status": "succeeded",
                            "outputs": {"text":"ok"},
                            "created_at": 1705407629,
                            "finished_at": 1705407630
                          }
                        }
                        """));

        DifyAppWorkflowManager manager = new DifyAppWorkflowManager(createProvider());
        WorkflowRunRequest request = new WorkflowRunRequest();
        request.setInputs(Map.of("query", "hello"));
        request.setUser("u_1");

        var response = manager.runWorkflow("app-xxx", request).block();
        Assertions.assertNotNull(response);
        Assertions.assertEquals("wr_1", response.getWorkflowRunId());
        Assertions.assertEquals("t_1", response.getTaskId());

        var recorded = mockWebServer.takeRequest();
        Assertions.assertEquals("/v1/workflows/run", recorded.getPath());
        Assertions.assertEquals("Bearer app-xxx", recorded.getHeader("Authorization"));
    }

    @Test
    void runWorkflowStream_shouldDecodeSseEvent() {
        mockWebServer.enqueue(new MockResponse()
                .setResponseCode(200)
                .addHeader("Content-Type", "text/event-stream")
                .setBody("data: {\"event\":\"workflow_started\",\"task_id\":\"t1\",\"workflow_run_id\":\"wr1\",\"data\":{\"id\":\"wr1\"}}\\n\\n"));

        DifyAppWorkflowManager manager = new DifyAppWorkflowManager(createProvider());
        WorkflowRunRequest request = new WorkflowRunRequest();
        request.setInputs(Map.of());
        request.setUser("u_1");

        StepVerifier.create(manager.runWorkflowStream("app-xxx", request).map(ServerSentEvent::data).take(1))
                .assertNext(event -> {
                    Assertions.assertNotNull(event);
                    Assertions.assertEquals("workflow_started", event.getEvent());
                    Assertions.assertEquals("t1", event.getTaskId());
                    Assertions.assertEquals("wr1", event.getWorkflowRunId());
                })
                .verifyComplete();
    }

    private DifyAppWebClientProvider createProvider() {
        try {
            String baseUrl = mockWebServer.url("/v1").toString();
            WebClient webClient = WebClient.builder().baseUrl(baseUrl).build();

            DifyAppWebClientProvider provider = new DifyAppWebClientProvider();
            Field webClientField = DifyAppWebClientProvider.class.getDeclaredField("webClient");
            webClientField.setAccessible(true);
            webClientField.set(provider, webClient);
            return provider;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
