package com.agent.training.lab.core.trial;

import com.agent.training.lab.common.runtime.NodeCapabilities;
import com.agent.training.lab.common.runtime.NodeCapabilities.Passage;
import com.agent.training.lab.common.runtime.NodeCapabilities.Search;
import com.agent.training.lab.common.runtime.dag.WorkflowDag;
import com.agent.training.model.dto.PlatformModelBinding;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.TextNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executor;

import static com.agent.training.lab.common.runtime.dag.WorkflowDag.*;
import static com.agent.training.lab.core.trial.KnowledgeTrial.*;

/** 由服务端构造双路检索计划。0 表示关闭该路，汇聚点只等待已启用的分支。 */
@Component
@RequiredArgsConstructor
class KnowledgeTrialPlan {
    private static final String TEXT = "fullText";
    private static final String VECTOR = "semantic";
    static final String FUSION = "fusion";
    private static final String ANSWER = "answer";
    private static final TypeReference<List<Ranked>> RANKED_LIST = new TypeReference<>() {};
    private final NodeCapabilities capabilities;
    private final ObjectMapper mapper;

    Execution execute(UUID actor, Request request, PlatformModelBinding model, String revision,
                      Checkpoint previous, Executor executor, Runnable revalidate) {
        return execute(actor, request, model, revision, previous, executor, revalidate,
                com.agent.training.lab.common.runtime.dag.NodeJournal.NONE);
    }

    Execution execute(UUID actor, Request request, PlatformModelBinding model, String revision,
                      Checkpoint previous, Executor executor, Runnable revalidate,
                      com.agent.training.lab.common.runtime.dag.NodeJournal journal) {
        request.validate();
        var nodes = new ArrayList<Node>();
        if (request.textTopK() > 0) nodes.add(search(actor, request, TEXT, Search.FULL_TEXT, request.textTopK()));
        if (request.vectorTopK() > 0) nodes.add(search(actor, request, VECTOR, Search.SEMANTIC, request.vectorTopK()));
        List<String> branches = nodes.stream().map(Node::id).toList();
        nodes.add(new Node(FUSION, "rrf-1/" + request.vectorWeight() + "/" + request.keep(), branches, true,
                inputs -> mapper.valueToTree(fuse(inputs, request))));
        // 每次试验都重新采样，不能因提示词相同就将历史答案冒充新输出。
        nodes.add(new Node(ANSWER, fingerprint(model.id().toString(), model.revision().toString(), request.instruction()),
                List.of(FUSION), false, inputs -> {
            var hits = mapper.convertValue(inputs.get(FUSION), RANKED_LIST);
            // 在推理之前再次核对资源，不能将刚失去读取权限的片段继续发送给模型。
            revalidate.run();
            if (Thread.currentThread().isInterrupted()) throw new NodeFailure(Status.UNKNOWN);
            var answer = capabilities.generate(actor, model, request.instruction(), request.question(),
                    hits.stream().map(Ranked::passage).toList());
            if (answer == null || answer.isBlank() || answer.length() > 16_000) throw new NodeFailure(Status.FAILED);
            return TextNode.valueOf(answer);
        }));
        var run = new WorkflowDag(nodes).run(executor, scope(actor, request, revision), previous, Duration.ofSeconds(80), journal);
        var evidence = run.output(FUSION);
        var output = run.output(ANSWER);
        return new Execution(new KnowledgeTrial.Result(request.requestId(), request.baseRunId(), run.nodes(),
                evidence == null ? List.of() : mapper.convertValue(evidence, RANKED_LIST),
                output == null ? null : output.textValue()), run.checkpoint());
    }

    static String scope(UUID actor, Request request, String revision) {
        return fingerprint("rag-trial-v1", actor.toString(), request.datasetId().toString(), revision, request.question());
    }

    private Node search(UUID actor, Request request, String id, Search method, int topK) {
        return new Node(id, method.name() + "/" + topK, List.of(), true, inputs -> {
            var hits = capabilities.retrieve(actor, request.datasetId(), method, request.question(), topK);
            if (hits == null || hits.size() > topK) throw new NodeFailure(Status.FAILED);
            for (var hit : hits) {
                if (!request.datasetId().equals(hit.datasetId()) || hit.documentId() == null || hit.segmentId() == null
                        || hit.text() == null || hit.text().isBlank() || hit.text().length() > 4000) {
                    throw new NodeFailure(Status.FAILED);
                }
            }
            return mapper.valueToTree(hits);
        });
    }

    private record Segment(UUID document, UUID segment) {}

    /** 加权倒数排名融合。同一分支重复命中只取首次名次，得分相同时沿用声明顺序。 */
    private List<Ranked> fuse(Map<String, JsonNode> inputs, Request request) {
        var ranks = new LinkedHashMap<Segment, Ranked>();
        for (var branch : inputs.entrySet()) {
            boolean text = TEXT.equals(branch.getKey());
            int rank = 0;
            for (var value : branch.getValue()) {
                rank++;
                Passage hit = mapper.convertValue(value, Passage.class);
                var id = new Segment(hit.documentId(), hit.segmentId());
                var prior = ranks.getOrDefault(id, new Ranked(hit, null, null));
                // 同一资料版本下相同片段却有不同正文，不能拼接为可信上下文。
                if (!prior.passage().equals(hit)) throw new NodeFailure(Status.FAILED);
                if (text && prior.textRank() == null) ranks.put(id, new Ranked(hit, rank, prior.vectorRank()));
                if (!text && prior.vectorRank() == null) ranks.put(id, new Ranked(hit, prior.textRank(), rank));
            }
        }
        int weight = request.vectorWeight();
        return ranks.values().stream().sorted(Comparator.comparingDouble((Ranked hit) ->
                score(hit.textRank(), 100 - weight) + score(hit.vectorRank(), weight)).reversed())
                .limit(request.keep()).toList();
    }

    private static double score(Integer rank, int weight) {
        return rank == null ? 0 : weight / (60.0 + rank);
    }
}
