package com.agent.training.lab.core.trial;

import com.agent.training.lab.common.runtime.NodeCapabilities;
import com.agent.training.lab.common.runtime.NodeCapabilities.Passage;
import com.agent.training.lab.common.runtime.dag.WorkflowDag;
import com.agent.training.model.dto.PlatformModelBinding;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static com.agent.training.lab.common.runtime.NodeCapabilities.Search.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class KnowledgeTrialPlanTest {
    private final UUID teacher = UUID.randomUUID();
    private final UUID dataset = UUID.randomUUID();
    private final UUID model = UUID.randomUUID();
    private final PlatformModelBinding binding = new PlatformModelBinding(model, "llm", "stub", "chat", 4L);
    private final NodeCapabilities capabilities = mock(NodeCapabilities.class);
    private final ObjectMapper json = new ObjectMapper();
    private final KnowledgeTrialPlan plan = new KnowledgeTrialPlan(capabilities, json);
    private final String question = "请假三天找谁？";

    @Test
    void incrementalAndFullRunsUseTheSameRankedInputsThroughFiveEdits() {
        var documents = List.of(passage("甲"), passage("乙"), passage("丙"));
        var requests = List.of(
                request(50, "回答"),
                request(50, "回答并注明出处"),
                request(70, "回答并注明出处"),
                new KnowledgeTrial.Request(UUID.randomUUID(), null, dataset, model, question, 3, 1, 70, 2, "回答并注明出处"),
                new KnowledgeTrial.Request(UUID.randomUUID(), null, dataset, model, question, 2, 1, 70, 2, "回答并注明出处"));
        var baseline = mock(NodeCapabilities.class);
        var full = new KnowledgeTrialPlan(baseline, json);
        for (var engine : List.of(baseline, capabilities)) {
            when(engine.retrieve(eq(teacher), eq(dataset), any(), eq(question), anyInt())).thenAnswer(call -> {
                var ranking = call.getArgument(2) == FULL_TEXT ? documents : List.of(documents.get(2), documents.get(1));
                return ranking.subList(0, call.getArgument(4, Integer.class));
            });
            // 用可重复的材料回显代替随机采样，只比较送给模型的输入与实际调用次数。
            when(engine.generate(eq(teacher), eq(binding), anyString(), eq(question), anyList())).thenAnswer(call ->
                    call.getArgument(2, String.class) + json.writeValueAsString(call.getArgument(4, List.class)));
        }
        WorkflowDag.Checkpoint previous = null;
        for (var input : requests) {
            var expected = full.execute(teacher, input, binding, "v1", null, Runnable::run, () -> {});
            var actual = plan.execute(teacher, input, binding, "v1", previous, Runnable::run, () -> {});
            assertThat(actual.result().answer()).isEqualTo(expected.result().answer());
            assertThat(actual.result().evidence()).isEqualTo(expected.result().evidence());
            previous = actual.checkpoint();
        }
        verify(baseline, times(10)).retrieve(any(), any(), any(), anyString(), anyInt());
        verify(capabilities, times(4)).retrieve(any(), any(), any(), anyString(), anyInt());
        for (var engine : List.of(baseline, capabilities)) {
            verify(engine, times(5)).generate(any(), any(), any(), any(), anyList());
        }
    }

    @Test
    void resumesOnlyTheMissingBranchAndBlocksGenerationUntilBothAreReady() {
        var first = passage("关键词匹配");
        var second = passage("同义改写匹配");
        when(capabilities.retrieve(teacher, dataset, FULL_TEXT, question, 3)).thenReturn(List.of(first));
        when(capabilities.retrieve(teacher, dataset, SEMANTIC, question, 2))
                .thenThrow(new WorkflowDag.NodeFailure(WorkflowDag.Status.BUSY)).thenReturn(List.of(second));
        when(capabilities.generate(eq(teacher), eq(binding), anyString(), eq(question), anyList())).thenReturn("答复");
        var stopped = plan.execute(teacher, request(75, "给出引文"), binding, "v1", null, Runnable::run, () -> {});
        assertThat(stopped.result().steps().get("semantic").status()).isEqualTo(WorkflowDag.Status.BUSY);
        assertThat(stopped.result().steps().get("answer").status()).isEqualTo(WorkflowDag.Status.BLOCKED);
        verify(capabilities, never()).generate(any(), any(), any(), any(), anyList());
        var resumed = plan.execute(teacher, request(75, "给出引文"), binding, "v1", stopped.checkpoint(), Runnable::run, () -> {});
        assertThat(resumed.result().steps().get("fullText").status()).isEqualTo(WorkflowDag.Status.REUSED);
        assertThat(resumed.result().evidence()).extracting(KnowledgeTrial.Ranked::passage).containsExactly(second, first);
        verify(capabilities).retrieve(teacher, dataset, FULL_TEXT, question, 3);
        verify(capabilities, times(2)).retrieve(teacher, dataset, SEMANTIC, question, 2);
        verify(capabilities).generate(teacher, binding, "给出引文", question, List.of(second, first));
    }

    @Test
    void aDisabledBranchIsNotARequiredDependencyAndConflictingSourcesCannotBeFused() {
        var hit = passage("资料原文");
        var altered = new Passage(dataset, hit.documentId(), hit.segmentId(), "冲突内容");
        when(capabilities.retrieve(teacher, dataset, FULL_TEXT, question, 3)).thenReturn(List.of(hit));
        when(capabilities.retrieve(teacher, dataset, SEMANTIC, question, 2)).thenReturn(List.of(altered));
        var conflict = plan.execute(teacher, request(50, "回答"), binding, "v1", null, Runnable::run, () -> {});
        assertThat(conflict.result().steps().get("fusion").status()).isEqualTo(WorkflowDag.Status.FAILED);
        verify(capabilities, never()).generate(any(), any(), any(), any(), anyList());
        var single = new KnowledgeTrial.Request(UUID.randomUUID(), null, dataset, model, question, 3, 0, 50, 2, "回答");
        when(capabilities.generate(teacher, binding, "回答", question, List.of(hit))).thenReturn("答复");
        var run = plan.execute(teacher, single, binding, "v1", conflict.checkpoint(), Runnable::run, () -> {});
        assertThat(run.result().steps()).doesNotContainKey("semantic");
        assertThat(run.result().answer()).isEqualTo("答复");
        verify(capabilities).retrieve(teacher, dataset, FULL_TEXT, question, 3);
    }

    @Test
    void fusesByStableSegmentIdentityAndOnlyRepeatsGenerationAfterPromptEdit() throws Exception {
        var onlyText = passage("仅全文命中");
        var shared = passage("[L-01] 三天以内由辅导员审批");
        var onlyVector = passage("仅向量命中");
        when(capabilities.retrieve(teacher, dataset, FULL_TEXT, question, 3)).thenReturn(List.of(onlyText, shared, shared));
        when(capabilities.retrieve(teacher, dataset, SEMANTIC, question, 2)).thenReturn(List.of(shared, onlyVector));
        when(capabilities.generate(eq(teacher), eq(binding), anyString(), eq(question), anyList()))
                .thenReturn("辅导员", "辅导员 [L-01]");
        var request = request(50, "简短回答");
        var initial = plan.execute(teacher, request, binding, "v1", null, Runnable::run, () -> {});
        assertThat(initial.result().answer()).isEqualTo("辅导员");
        assertThat(initial.result().evidence()).hasSize(2);
        var best = initial.result().evidence().get(0);
        assertThat(best.passage()).isEqualTo(shared);
        assertThat(best.textRank()).isEqualTo(2);
        assertThat(best.vectorRank()).isEqualTo(1);
        var saved = json.readValue(json.writeValueAsBytes(initial.checkpoint()), WorkflowDag.Checkpoint.class);
        var edited = plan.execute(teacher, request(50, "给出引文"), binding, "v1", saved, Runnable::run, () -> {});
        assertThat(edited.result().answer()).isEqualTo("辅导员 [L-01]");
        assertThat(edited.result().steps().get("fusion").status()).isEqualTo(WorkflowDag.Status.REUSED);
        verify(capabilities, times(2)).retrieve(any(), any(), any(), anyString(), anyInt());
        verify(capabilities).generate(teacher, binding, "给出引文", question, List.of(shared, onlyText));
    }

    private Passage passage(String text) {
        return new Passage(dataset, UUID.randomUUID(), UUID.randomUUID(), text);
    }

    private KnowledgeTrial.Request request(int vectorWeight, String instruction) {
        return new KnowledgeTrial.Request(UUID.randomUUID(), null, dataset, model, question, 3, 2, vectorWeight, 2, instruction);
    }
}
