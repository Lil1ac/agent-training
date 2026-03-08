package com.dify.infra.app.training.client;

import com.dify.infra.app.training.dto.TrainingWorkflowBlockingResponse;
import com.dify.infra.app.training.dto.TrainingWorkflowRequest;
import com.dify.infra.app.training.manager.DifyTrainingWorkflowManager;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

import java.util.Map;

/**
 * Client facade for the Dify Training API.
 * <p>
 * Provides direct workflow execution — send a graph definition + inputs,
 * get execution results back. No App, Draft, or API Key needed.
 * <p>
 * Usage in business services:
 * <pre>
 * &#64;Autowired
 * private DifyTrainingClient trainingClient;
 *
 * // Streaming execution
 * Flux&lt;ServerSentEvent&lt;String&gt;&gt; stream = trainingClient.executeStream(graphData, inputs, userId);
 *
 * // Blocking execution
 * TrainingWorkflowBlockingResponse result = trainingClient.executeBlocking(graphData, inputs, userId);
 * </pre>
 */
@Component
public class DifyTrainingClient {

    private final DifyTrainingWorkflowManager manager;

    public DifyTrainingClient(DifyTrainingWorkflowManager manager) {
        this.manager = manager;
    }

    /**
     * Execute a workflow with streaming SSE response.
     *
     * @param graph   workflow graph definition (nodes + edges)
     * @param inputs  user inputs for the Start node
     * @param userId  student identifier
     * @return SSE event stream with workflow_started, node_started, node_finished, text_chunk, workflow_finished events
     */
    public Flux<ServerSentEvent<String>> executeStream(Map<String, Object> graph, Map<String, Object> inputs, String userId) {
        TrainingWorkflowRequest request = new TrainingWorkflowRequest();
        request.setGraph(graph);
        request.setInputs(inputs != null ? inputs : Map.of());
        request.setUserId(userId);
        return manager.executeStream(request);
    }

    /**
     * Execute a workflow and block until complete.
     *
     * @param graph   workflow graph definition (nodes + edges)
     * @param inputs  user inputs for the Start node
     * @param userId  student identifier
     * @return complete execution result
     */
    public TrainingWorkflowBlockingResponse executeBlockingResult(Map<String, Object> graph, Map<String, Object> inputs, String userId) {
        TrainingWorkflowRequest request = new TrainingWorkflowRequest();
        request.setGraph(graph);
        request.setInputs(inputs != null ? inputs : Map.of());
        request.setUserId(userId);
        return manager.executeBlocking(request).block();
    }

    /**
     * Execute a workflow with streaming SSE response (with tenant id).
     */
    public Flux<ServerSentEvent<String>> executeStream(Map<String, Object> graph, Map<String, Object> inputs, String userId, String tenantId) {
        TrainingWorkflowRequest request = new TrainingWorkflowRequest();
        request.setGraph(graph);
        request.setInputs(inputs != null ? inputs : Map.of());
        request.setUserId(userId);
        request.setTenantId(tenantId);
        return manager.executeStream(request);
    }
}
