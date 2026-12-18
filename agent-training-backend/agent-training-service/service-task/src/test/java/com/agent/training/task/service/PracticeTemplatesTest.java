package com.agent.training.task.service;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.workflow.plan.GradingPlan;
import com.agent.training.task.dto.TaskDTO;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;

class PracticeTemplatesTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final PracticeTemplates templates = new PracticeTemplates(mapper, null, null, null);
    private final TaskConfigImportService imports = new TaskConfigImportService(mapper, null, null);
    private final GenericGradingService grading = new GenericGradingService(null, null, null, mapper, null, null);

    @Test
    void allTemplatesUseThePublishedCompilerAndHaveCompleteTests() throws Exception {
        var catalog = templates.catalog();
        assertThat(catalog).hasSize(8);
        assertThat(catalog).extracting(PracticeTemplates.Example::code).doesNotHaveDuplicates();
        assertThat(catalog.stream().mapToInt(PracticeTemplates.Example::total).sum()).isEqualTo(47);
        for (var example : catalog) {
            var source = templates.materialize(new PracticeTemplates.Create(example.code(), "platform", "test-chat", null));
            var data = imports.preview(source.task()).draft();
            var tests = GenericGradingDraft.validate(source.grading());
            var draft = data.deepCopy();
            draft.remove("schemaVersion");
            draft.set("workflowMode", draft.remove("mode"));
            draft.set("referenceGraph", draft.remove("answerGraph"));
            grading.validateTask(mapper.convertValue(draft, TaskDTO.class), tests);
            var starter = GradingPlan.compile(data.path("templateGraph"), null).plan();
            for (var test : tests.cases()) {
                starter.bind(mapper.valueToTree(test.inputs()));
                if (test.sample() == null) assertThat(data.toString()).doesNotContain(test.inputs().get("question"));
            }
            assertThat(tests.cases().stream().filter(c -> c.sample() != null).count()).isEqualTo(example.samples());
        }
        assertThat(mapper.writeValueAsString(catalog)).doesNotContain("checks", "answerGraph", "inputs");
    }

    @Test
    void studentAndTeacherMayUseDifferentSolutionsWithTheSameInputs() {
        var source = templates.materialize(new PracticeTemplates.Create("blank", null, null, "B1001"));
        var draft = imports.preview(source.task()).draft().deepCopy();
        var tests = GenericGradingDraft.validate(source.grading());
        draft.remove("schemaVersion");
        draft.set("workflowMode", draft.remove("mode"));
        draft.set("referenceGraph", draft.remove("answerGraph"));
        // 学生直接输出起点文本，教师经模板转换后再输出。两图节点和连线无需相同。
        var starter = (com.fasterxml.jackson.databind.node.ObjectNode) draft.at("/templateGraph/graph");
        starter.withArray("nodes").remove(1);
        starter.withArray("edges").removeAll().addObject()
                .put("id", "direct").put("source", "start").put("target", "end").put("port", "source");
        var output = (com.fasterxml.jackson.databind.node.ObjectNode) starter.at("/nodes/1/data/outputs/0");
        output.putArray("value_selector").add("start").add("question");
        grading.validateTask(mapper.convertValue(draft, TaskDTO.class), tests);

        var variable = (com.fasterxml.jackson.databind.node.ObjectNode) starter.at("/nodes/0/data/variables/0");
        variable.put("required", false);
        assertThatThrownBy(() -> grading.validateTask(mapper.convertValue(draft, TaskDTO.class), tests))
                .isInstanceOf(BusinessException.class).hasMessageContaining("必填");
    }

    @Test
    void extendedProblemsHaveRunnableGraphsAndDoNotExposeTurnAnswers() throws Exception {
        assertThat(templates.extensions()).hasSize(4);
        for (var example : templates.extensions()) {
            var dataset = example.material() == null ? null : java.util.UUID.randomUUID();
            var source = templates.materialize(new PracticeTemplates.Create(
                    example.code(), "platform", "test-chat", null, dataset));
            var data = imports.preview(source.task()).draft().deepCopy();
            var tests = GenericGradingDraft.validate(source.grading());
            assertThat(tests.datasetId()).isEqualTo(dataset);
            data.remove("schemaVersion");
            data.set("workflowMode", data.remove("mode"));
            data.set("referenceGraph", data.remove("answerGraph"));
            grading.validateTask(mapper.convertValue(data, TaskDTO.class), tests);
            assertThat(tests.cases()).hasSize(4);
            assertThat(tests.cases().stream().filter(t -> t.sample()!=null).count()).isEqualTo(2L);
        }
        assertThatThrownBy(() -> templates.materialize(new PracticeTemplates.Create("X2003","p","m",null)))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void modelBindingIsPerDraftAndTheResourceCannotBeSelectedByPath() {
        assertThatThrownBy(() -> templates.materialize(new PracticeTemplates.Create("../A1001", "p", "m", null)))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> templates.materialize(new PracticeTemplates.Create("A1005", null, null, null)))
                .isInstanceOf(BusinessException.class);
        var a = templates.materialize(new PracticeTemplates.Create("A1001", "p", "first", "EX-1"));
        var b = templates.materialize(new PracticeTemplates.Create("A1001", "p", "second", null));
        assertThat(a.task().toString()).contains("first").doesNotContain("second");
        assertThat(b.task().toString()).contains("second").doesNotContain("first");
        assertThat(a.grading().at("/practice/code").asText()).isEqualTo("EX-1");
        var local = templates.materialize(new PracticeTemplates.Create("A1007", null, null, null));
        assertThat(local.task().toString()).doesNotContain("provider");
    }
}
