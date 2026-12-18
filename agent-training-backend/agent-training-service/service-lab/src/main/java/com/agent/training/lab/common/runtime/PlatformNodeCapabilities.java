package com.agent.training.lab.common.runtime;

import com.agent.training.workflow.client.NodeRuntimeClient.OutputContract;
import com.agent.training.workflow.client.NodeRuntimeClient.Workload;
import com.agent.training.model.dto.PlatformModelBinding;
import com.agent.training.workflow.client.NodeRuntimeClient;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import static com.agent.training.lab.common.runtime.dag.WorkflowDag.*;

/** 独立运行的资源契约。只把资源服务明确返回的启动前拒绝视为可安全延后。 */
@Component
@RequiredArgsConstructor
public class PlatformNodeCapabilities implements NodeCapabilities {
    private final NodeRuntimeClient client;

    @Override
    public UUID upload(UUID actor, UUID task, String name, byte[] bytes) {
        return invoke(() -> client.upload(new NodeRuntimeClient.Upload(actor, task, name, bytes)));
    }

    @Override
    public String attachment(UUID actor, UUID task, UUID id) {
        try {
            return invoke(() -> client.attachment(new NodeRuntimeClient.Attachment(actor, task, id)));
        } catch (NodeFailure unavailable) {
            throw new IllegalArgumentException("附件已过期或不可访问，请重新上传");
        }
    }

    @Override
    public String document(UUID actor, UUID dataset, UUID document, String revision) {
        return invoke(() -> client.document(new NodeRuntimeClient.Document(actor, dataset, document, revision)));
    }

    @Override
    public List<Passage> retrieve(UUID actor, UUID dataset, Search method, String question, int topK) {
        return search(actor, dataset, method, question, topK, null, null, Workload.INTERACTIVE);
    }

    @Override
    public List<Passage> search(UUID actor, UUID dataset, Search method, String question, int topK,
                                PlatformModelBinding reranker, String revision, Workload workload) {
        var request = new NodeRuntimeClient.Query(actor, dataset, method.name(), question, topK, reranker, revision, workload);
        return invoke(() -> client.search(request)).stream()
                .map(p -> new Passage(p.datasetId(), p.documentId(), p.segmentId(), p.text())).toList();
    }

    @Override
    public String generate(UUID actor, PlatformModelBinding model, String instruction, String question, List<Passage> context) {
        var material = String.join("\n\n", context.stream().map(Passage::text).toList());
        return complete(actor, model, List.of(new Message("system", instruction),
                new Message("user", "问题\n" + question + "\n\n参考资料\n" + material)), Map.of("max_tokens", 1024), Workload.INTERACTIVE, OutputContract.TEXT).text();
    }

    @Override
    public Completion complete(UUID actor, PlatformModelBinding model, List<Message> messages,
                        Map<String, Number> parameters, Workload workload, OutputContract contract) {
        var request = new NodeRuntimeClient.Prompt(actor, model, messages.stream()
                .map(m -> new NodeRuntimeClient.Message(m.role(), m.content())).toList(), parameters, workload, contract);
        var answer = invoke(() -> client.complete(request));
        return new Completion(answer.text(), answer.inputTokens(), answer.outputTokens());
    }

    private static <T> T invoke(Supplier<NodeRuntimeClient.Response<T>> call) {
        NodeRuntimeClient.Response<T> result;
        try {
            result = call.get();
        } catch (RuntimeException failure) {
            throw new NodeFailure(Status.UNKNOWN);
        }
        if (result == null || result.state() == null) throw new NodeFailure(Status.UNKNOWN);
        return switch (result.state()) {
            case BUSY -> throw new NodeFailure(Status.BUSY);
            case REJECTED -> throw new NodeFailure(Status.FAILED);
            case UNKNOWN -> throw new NodeFailure(Status.UNKNOWN);
            case OK -> {
                if (result.value() == null) throw new NodeFailure(Status.UNKNOWN);
                yield result.value();
            }
        };
    }
}
