package com.agent.training.lab.common.runtime;

import com.agent.training.workflow.client.NodeRuntimeClient.OutputContract;
import com.agent.training.workflow.client.NodeRuntimeClient.Workload;
import com.agent.training.model.dto.PlatformModelBinding;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 节点只依赖已授权的资源和输入。供应商凭据、HTTP 协议及图调度都不进入业务节点。 */
public interface NodeCapabilities {
    enum Search { FULL_TEXT, SEMANTIC, HYBRID }

    record Passage(UUID datasetId, UUID documentId, UUID segmentId, String text) {}
    record Message(String role, String content) {}
    record Completion(String text, Long inputTokens, Long outputTokens) {}

    List<Passage> retrieve(UUID actor, UUID dataset, Search method, String question, int topK);

    String generate(UUID actor, PlatformModelBinding model, String instruction, String question, List<Passage> context);

    UUID upload(UUID actor, UUID task, String name, byte[] bytes);

    String attachment(UUID actor, UUID task, UUID id);

    String document(UUID actor, UUID dataset, UUID document, String revision);

    List<Passage> search(UUID actor, UUID dataset, Search method, String question, int topK,
                         PlatformModelBinding reranker, String revision, Workload workload);
    Completion complete(UUID actor, PlatformModelBinding model, List<Message> messages,
                        Map<String, Number> parameters, Workload workload, OutputContract contract);
}
