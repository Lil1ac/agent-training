package com.agent.training.lab.core.trial;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.lab.common.runtime.dag.NodeJournal;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.Map;
import java.util.function.Consumer;

import static com.agent.training.lab.common.runtime.dag.WorkflowDag.*;

/** 试验最多四个节点。临时日志在生成最终对照结果后清除，不向其他运行开放。 */
final class TrialNodeJournal implements NodeJournal {
    record Saved(String key, String status, JsonNode output) {}
    private final Map<String, Saved> log;
    private final Consumer<Map<String, Saved>> persist;

    TrialNodeJournal(Map<String, Saved> log, Consumer<Map<String, Saved>> persist) {
        this.log = log;
        this.persist = persist;
        log.forEach((id, saved) -> {
            if ("RUNNING".equals(saved.status()) && KnowledgeTrialPlan.FUSION.equals(id)) return;
            if (!"DONE".equals(saved.status()) || saved.output() == null) {
                throw new BusinessException(409, "上次试验含未确认或未成功的远端调用，无法继续");
            }
        });
    }

    @Override
    public Entry begin(Node node, String key) {
        var saved = log.get(node.id());
        if (saved != null) {
            if (!key.equals(saved.key())) throw new BusinessException(409, "试验节点版本已变化");
            if ("DONE".equals(saved.status())) return new Entry(key, saved.output());
        }
        log.put(node.id(), new Saved(key, "RUNNING", null));
        persist.accept(log);
        return null;
    }

    @Override
    public void commit(Node node, String key, Trace trace, JsonNode output) {
        log.put(node.id(), new Saved(key, trace.status().succeeded() ? "DONE" : trace.status().name(), output));
        persist.accept(log);
    }
}
