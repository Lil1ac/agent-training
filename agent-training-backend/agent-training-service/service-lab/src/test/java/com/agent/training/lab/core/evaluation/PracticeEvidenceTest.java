package com.agent.training.lab.core.evaluation;

import com.agent.training.common.workflow.plan.ToolCatalog;
import com.agent.training.lab.common.runtime.student.GradingUsage;
import com.agent.training.lab.common.runtime.student.StudentWorkflowEngine;
import com.agent.training.task.dto.GenericGradingConfig;
import com.agent.training.task.dto.PracticeProblem;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PracticeEvidenceTest {
    @Test
    void tokenBudgetCountsInputAndOutputAndNeverTreatsMissingUsageAsZero() {
        var limits = new PracticeProblem.Settings("T1001", "输入", "答案", List.of(), null, null, null, null, null, null, 15);
        var test = new GenericGradingConfig.Case("模型", Map.of(), List.of(), null, 1, null, null);
        for (int generated : List.of(5, 6, -1)) {
            var snapshot = new GradingUsage.Snapshot(3, 1, 0, 100, Set.of(), List.of(), 10, Math.max(0, generated),
                    generated < 0 ? 0 : 1, List.of(), false, null);
            var expected = generated < 0 ? MeetingNotesEvaluation.Status.ERROR : generated > 5
                    ? MeetingNotesEvaluation.Status.FAILED : MeetingNotesEvaluation.Status.PASSED;
            assertThat(PracticeEvidence.checks(limits, test, snapshot)).filteredOn(c -> "OJ:tokens".equals(c.code()))
                    .extracting(MeetingNotesEvaluation.Check::status).containsExactly(expected);
        }
    }

    @Test
    void usesOnlyObservedActionsAndAppliesInclusiveLimits() {
        var settings = new PracticeProblem.Settings("A1005", "书名", "楼层", List.of(), null, 6, 2, 1, 500);
        var test = new GenericGradingConfig.Case("馆藏", Map.of(), List.of(), null, 2, "tool:library.stock", 1);
        var ok = new GradingUsage.Snapshot(6, 2, 1, 500, Set.of("tool:library.stock"), List.of("library.stock"));
        assertThat(PracticeEvidence.checks(settings, test, ok))
                .allMatch(check -> check.status() == MeetingNotesEvaluation.Status.PASSED);
        var excessive = new GradingUsage.Snapshot(7, 3, 2, 501, Set.of("agent"), List.of("agent"));
        assertThat(PracticeEvidence.checks(settings, test, excessive))
                .filteredOn(check -> check.status() == MeetingNotesEvaluation.Status.FAILED)
                .extracting(MeetingNotesEvaluation.Check::code)
                .contains("OJ:steps", "OJ:models", "OJ:tools", "OJ:time", "OJ:exact", "OJ:action");
    }

    @Test
    void anyToolCountsActualCallsRegardlessOfNameAndAllowsSeveralCalls() throws Exception {
        var settings = new PracticeProblem.Settings("A1005", "书名", "馆藏", List.of(), null, null, null, 2, null);
        var test = new GenericGradingConfig.Case("查询", Map.of(), List.of(), null, 1, "any-tool", null);
        var agentOnly = new GradingUsage.Snapshot(3, 1, 0, 20, Set.of("agent"), List.of("start", "agent", "end"));
        assertThat(PracticeEvidence.checks(settings, test, agentOnly))
                .filteredOn(check -> check.status() == MeetingNotesEvaluation.Status.FAILED)
                .extracting(MeetingNotesEvaluation.Check::code).containsExactly("OJ:action");

        // 用内置工具运行真实评测图，无需模型和外部服务。
        var mapper = new ObjectMapper();
        Map<String, Object> graph = mapper.readValue("""
                {"nodes":[
                  {"id":"s","data":{"type":"start","variables":[]}},
                  {"id":"t","data":{"type":"tool","tool":"library.stock","arguments":{"text":"活着"}}},
                  {"id":"z","data":{"type":"end","outputs":[{"variable":"answer","value_selector":["t","text"]}]}}],
                 "edges":[{"source":"s","target":"t"},{"source":"t","target":"z"}]}
                """, new TypeReference<>() {});
        try (var student = new StudentWorkflowEngine(mapper, null, null, null, null)) {
            var run = new KnowledgeQaEngine(mapper, student, null).executeWithEvidence(graph, Map.of(),
                    UUID.randomUUID(), UUID.randomUUID(), Set.of(), Duration.ofSeconds(5),
                    KnowledgeQaEngine.CaseAttempt.preview(), Map.of());
            assertThat(run.succeeded()).isTrue();
            assertThat(run.usage().tools()).isOne();
            assertThat(run.usage().replay()).isEmpty();
            var engine = new KnowledgeQaEngine(mapper, student, null);
            var replay = engine.executeWithEvidence(graph, Map.of(), UUID.randomUUID(), UUID.randomUUID(), Set.of(),
                    Duration.ofSeconds(5), KnowledgeQaEngine.CaseAttempt.preview().practice(settings, true), Map.of());
            assertThat(replay.usage().replay()).extracting(GradingUsage.Frame::nodeId).containsExactly("s", "t", "z");
            assertThat(replay.usage().replay().get(2).inputs()).contains("3本");
            var noTools = new PracticeProblem.Settings("A1005", "书名", "馆藏", List.of(), null, 8, 2, 0, null);
            var blocked = engine.executeWithEvidence(graph, Map.of(), UUID.randomUUID(), UUID.randomUUID(), Set.of(),
                    Duration.ofSeconds(5), KnowledgeQaEngine.CaseAttempt.preview().practice(noTools, false), Map.of());
            assertThat(blocked.succeeded()).isFalse();
            assertThat(blocked.usage().tools()).isZero();
            assertThat(blocked.usage().stopped()).contains("工具");
            assertThat(blocked.usage().replay()).isEmpty();
            assertThat(PracticeEvidence.checks(settings, test, run.usage()))
                    .allMatch(check -> check.status() == MeetingNotesEvaluation.Status.PASSED);
        }
        var multiple = new GradingUsage.Snapshot(4, 0, 2, 20, Set.of("tool:travel.weather", "tool:travel.hours"),
                List.of("start", "travel.weather", "travel.hours", "end"));
        assertThat(PracticeEvidence.checks(settings, test, multiple))
                .allMatch(check -> check.status() == MeetingNotesEvaluation.Status.PASSED);
    }

    @Test
    void lookupAndProofreadingWorkWithoutAnyCredential() {
        var input = new ObjectMapper().createObjectNode();
        assertThat(ToolCatalog.invoke("library.stock", input.put("text", "《活着》还有几本？")).path("text").asText())
                .contains("3本", "二楼");
        assertThat(ToolCatalog.invoke("library.stock", input.put("text", "《未登记的书》")).path("text").asText())
                .isEqualTo("未收录");
        var first = ToolCatalog.invoke("writing.proofread", input.put("text", "己经交稿，己经复核。"));
        assertThat(first.path("text").asText()).isEqualTo("已经交稿，己经复核。");
        assertThat(first.path("done").asBoolean()).isFalse();
        assertThat(ToolCatalog.invoke("writing.proofread", input.put("text", first.get("text").asText()))
                .path("done").asBoolean()).isTrue();
    }
}
