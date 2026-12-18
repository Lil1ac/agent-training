package com.agent.training.task.service;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.model.client.PlatformModelClient;
import com.agent.training.model.dto.PlatformModelBinding;
import com.agent.training.task.client.TaskAuthoringClient;
import com.agent.training.task.dto.GenericGradingConfig;
import com.agent.training.task.dto.PracticeTrial;
import com.agent.training.task.dto.TaskAuthoringRequest;
import com.agent.training.task.dto.TaskDTO;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.core.io.ClassPathResource;

import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class PracticeAiServiceTest {
    private static final String REQUIREMENT = "出一道通知摘要练习，要求提炼时间和活动。";
    private static final String PLAN = """
            {"name":"活动速记","description":"从通知中提炼活动和时间。","difficulty":"简单","tags":["摘要"],
             "inputFormat":"一则通知","outputFormat":"一句话概括","hints":["保留准确时间"],
             "workflow":{"kind":"llm","instruction":"仅保留原文的时间和活动，不补充地点。"},
             "cases":[
               {"name":"常规通知","input":"周三开运动会，请准时到场。","public":true,
                "mode":"semantic","expected":"周三开运动会","criterion":"包含周三和运动会"},
               {"name":"时间调整","input":"书展改至周六举行，欢迎参加。","public":false,
                "mode":"semantic","expected":"书展改至周六","criterion":"准确表达书展延期至周六"}
             ]}
            """;
    private final UUID teacher = UUID.randomUUID();
    private final PlatformModelBinding model = new PlatformModelBinding(UUID.randomUUID(), "llm", "platform", "chat");
    private final PlatformModelClient catalog = mock(PlatformModelClient.class);
    private final TaskAuthoringClient runtime = mock(TaskAuthoringClient.class);
    private final TaskAiModelClient external = mock(TaskAiModelClient.class);
    private final PracticeTemplates drafts = mock(PracticeTemplates.class);
    private final ObjectMapper mapper = new ObjectMapper();
    private final TaskConfigImportService imports = new TaskConfigImportService(mapper, null, null);
    private final ClassPathResource prompt = new ClassPathResource("task-ai/practice.md");
    private final TaskAiGenerationService generation = new TaskAiGenerationService(
            new TaskAiPlanGenerator(catalog, runtime, external), mock(TaskAiSkillCompiler.class), imports, mapper,
            new ClassPathResource("task-ai/generate.md"), new ClassPathResource("task-ai/example-plan.json"));
    private final PracticeAiService service = new PracticeAiService(generation, new PracticeAiWorkflow(),
            new PracticeAiGrading(), drafts, prompt);

    @Test
    void conflictingTemplateOutputsRequestFormatCorrectionBeforeSaving() {
        String plan = """
                {"name":"拼接","description":"称呼和问候。","inputFormat":"姓名","outputFormat":"两个字段",
                "workflow":{"kind":"pipeline","inputs":["name"],"steps":[
                  {"as":"clean","kind":"tool","tool":"text.trim","from":["name"]},
                  {"as":"message","kind":"template","template":"您好 {{clean}}","from":["clean"]}],
                  "outputs":{"user":"clean","greeting":"message"}},
                "cases":[{"name":"公开","inputs":{"name":" 甲"},"mode":"outputs","public":true,
                "expected":{"user":"甲","greeting":"您好 甲"}},
                {"name":"边界","inputs":{"name":"乙 "},"mode":"outputs","public":false,
                "expected":{"user":"乙","greeting":"您好乙"}}]}
                """;
        when(catalog.defaultLlm()).thenReturn(model);
        when(runtime.generate(any())).thenReturn(new TaskAuthoringRequest.Result(plan),
                new TaskAuthoringRequest.Result(plan.replace("您好乙", "您好 乙")));
        assertThatThrownBy(() -> service.propose(teacher, null, "多步工作流", null, List.of(), 1, 1, List.of(), null))
                .isInstanceOf(PracticeAiService.InvalidPlan.class).hasMessageContaining("模板").hasMessageNotContaining("乙");
        assertThat(service.propose(teacher, null, "多步工作流", null, List.of(), 1, 1, List.of(), null)
                .draft().grading().path("cases").size()).isEqualTo(2);
        verifyNoInteractions(drafts);
    }

    @Test
    void explicitMissingValueAppliesToThePublicFormatAndPrivateSolutionOnly() throws Exception {
        when(catalog.defaultLlm()).thenReturn(model);
        when(runtime.generate(any())).thenReturn(new TaskAuthoringRequest.Result("""
                {"name":"结构化信息","description":"从原文提取作者","inputFormat":"介绍","outputFormat":"JSON 对象",
                "workflow":{"kind":"llm","instruction":"提取作者，字段名 author。"},
                "cases":[{"name":"普通","input":"作者是小文","mode":"json","expected":{"author":"小文"},"public":true},
                {"name":"边界","input":"匿名作品","mode":"json","expected":{"author":"未提供"},"public":false}]}
                """));
        var result = service.propose(teacher, null, "提取作者，JSON 格式，缺失写未提供。", null,
                List.of(), 1, 1, List.of(), null);
        var draft = result.draft();
        assertThat(draft.grading().at("/practice/outputFormat").asText()).contains("未提供");
        assertThat(draft.task().path("answerGraph").toString()).contains("未提供", "直接证据").doesNotContain("匿名作品");
        assertThat(draft.task().path("templateGraph").toString()).doesNotContain("未提供", "匿名作品");
    }

    @Test
    void repairReportsJsonFailureCategoryWithoutHiddenFieldsOrValues() throws Exception {
        var plan = mapper.readTree("""
                {"inputFormat":"原文","outputFormat":"JSON","workflow":{"kind":"llm","instruction":"提取作者"},
                 "cases":[{"name":"公开","input":"作者是小文","mode":"json","expected":{"author":"小文"},"public":true},
                          {"name":"边界","input":"匿名作品","mode":"json","expected":{"author":"佚名"},"public":false}]}
                """);
        var draft = GenericGradingDraft.validate(new PracticeAiGrading().build(plan, "T101", model.id()));
        var config = new GenericGradingConfig(1, true, null, model.id(), draft.cases(), null,
                model.provider(), model.model(), 1L, draft.practice());
        var output = mapper.createObjectNode().put("status", "FAILED").put("output", "{\"author\":\"猜测姓名\"}");
        output.putArray("checks").addObject().put("status", "FAILED").put("code", "ai-2-1");
        when(catalog.resolveLlm(model.id())).thenReturn(model);
        when(runtime.generate(any())).thenReturn(new TaskAuthoringRequest.Result("{\"analysis\":\"待核对\"}"));
        service.repair(teacher, "提取作者", model, plan.path("workflow"), config, List.of(
                new PracticeTrial.Answer(mapper.createObjectNode().put("status", "PASSED"), List.of()),
                new PracticeTrial.Answer(output, List.of())));
        var request = ArgumentCaptor.forClass(TaskAuthoringRequest.class);
        verify(runtime).generate(request.capture());
        assertThat(request.getValue().material()).contains("字段值").doesNotContain("匿名作品", "佚名", "猜测姓名", "author");
    }

    @Test
    void preservesExplicitTeacherLimitsWhenModelOmitsOrChangesThem() throws Exception {
        when(catalog.defaultLlm()).thenReturn(model);
        when(runtime.generate(any())).thenReturn(new TaskAuthoringRequest.Result(
                PLAN.replace("\"cases\":", "\"limits\":{\"maxModels\":8},\"cases\":")));
        var result = service.propose(teacher, null, "摘要，模型调用上限为 2 次，最多使用 800 Token，工具调用最多 0 次",
                null, List.of(), 1, 1, List.of(), null);
        var settings = GenericGradingDraft.validate(result.draft().grading()).practice();
        assertThat(settings.maxModels()).isEqualTo(2);
        assertThat(settings.maxTools()).isZero();
        assertThat(settings.maxTokens()).isEqualTo(800);
    }

    @Test
    void neverAcceptsInventedVerbatimKeywordsOrCitationSources() throws Exception {
        when(catalog.defaultLlm()).thenReturn(model);
        String bad = PLAN.replace("\"semantic\"", "\"words\"").replace("\"criterion\":\"包含周三和运动会\"",
                "\"include\":[\"运动会\"]").replace("\"criterion\":\"准确表达书展延期至周六\"",
                "\"include\":[\"书展\"]").replace("书展改至周六举行，欢迎参加。", "周六举行活动");
        when(runtime.generate(any())).thenReturn(new TaskAuthoringRequest.Result(bad));
        assertThatThrownBy(() -> service.propose(teacher, null, "压缩通知原文，按关键词检查", null,
                List.of(), 1, 1, List.of(), null)).isInstanceOf(PracticeAiService.InvalidPlan.class)
                .hasMessageContaining("原文").hasMessageNotContaining("书展");
        String fake = PLAN.replace("\"llm\"", "\"knowledge\"").replace("\"semantic\"", "\"citation\"")
                .replace("\"criterion\":\"包含周三和运动会\"", "\"citation\":\"R-01\",\"reference\":\"每周三开放\"")
                .replace("\"criterion\":\"准确表达书展延期至周六\"", "\"citation\":\"R-02\",\"reference\":\"每周六开放\"")
                .replace("\"周三开运动会\"", "\"周三 [R-01]\"").replace("\"书展改至周六\"", "\"周六 [R-02]\"");
        when(runtime.generate(any())).thenReturn(new TaskAuthoringRequest.Result(fake));
        assertThatThrownBy(() -> service.propose(teacher, null, "按资料给出引用编号", UUID.randomUUID(),
                List.of("[R-01] 每周六开放。 [R-02] 每周三开放。"), 1, 1, List.of(), null))
                .isInstanceOf(PracticeAiService.InvalidPlan.class).hasMessageContaining("引用");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void generatesOneDraftWithTheSamePlatformModelForAuthoringReferenceAndJudge(boolean selected) throws Exception {
        UUID taskId = UUID.randomUUID();
        if (selected) when(catalog.resolveLlm(model.id())).thenReturn(model);
        else when(catalog.defaultLlm()).thenReturn(model);
        when(runtime.generate(any())).thenReturn(new TaskAuthoringRequest.Result(PLAN));
        when(drafts.savePackage(any(), eq(teacher))).thenReturn(taskId);

        assertThat(service.create(teacher, selected ? model.id() : null, "  " + REQUIREMENT + "  ")).isEqualTo(taskId);
        if (selected) verify(catalog).resolveLlm(model.id());
        else verify(catalog).defaultLlm();
        var authoring = ArgumentCaptor.forClass(TaskAuthoringRequest.class);
        verify(runtime).generate(authoring.capture());
        assertThat(authoring.getValue().instructions()).contains("Agent OJ 出题助手", "semantic", "criterion")
                .doesNotContain("room.book", "paper.title", REQUIREMENT);
        assertThat(authoring.getValue()).isEqualTo(new TaskAuthoringRequest(teacher, model.provider(), model.model(),
                authoring.getValue().instructions(), REQUIREMENT));
        var capture = ArgumentCaptor.forClass(PracticeTemplates.Package.class);
        verify(drafts).savePackage(capture.capture(), eq(teacher));
        verifyNoMoreInteractions(catalog, runtime, drafts);
        verifyNoInteractions(external);

        var source = capture.getValue();
        var task = source.task();
        assertThat(task.path("name").asText()).isEqualTo("活动速记");
        assertThat(task.has("testCases")).isFalse();
        assertThat(task.toString()).doesNotContain(REQUIREMENT, "书展", "周六");
        assertThat(task.path("templateGraph").toString()).doesNotContain("不补充地点");
        var solve = task.at("/answerGraph/graph/nodes/1/data");
        assertThat(solve.at("/model/provider").asText()).isEqualTo(model.provider());
        assertThat(solve.at("/model/name").asText()).isEqualTo(model.model());
        assertThat(solve.at("/prompt_template/0/text").asText()).contains("不补充地点");
        assertThat(solve.at("/prompt_template/0/text").asText()).contains("一句话概括");
        assertThat(solve.at("/prompt_template/0/text").asText()).doesNotContain("书展", "周六");
        assertThat(source.grading().path("practice").toString()).doesNotContain(REQUIREMENT, "书展", "周六");
        var tests = GenericGradingDraft.validate(source.grading());
        assertThat(tests.practice().code()).matches("AI-[A-F0-9]{12}");
        assertThat(tests.judgeModelId()).isEqualTo(model.id());
        assertThat(tests.cases()).hasSize(2);
        assertThat(tests.cases().get(0).sample()).isEqualTo("周三开运动会");
        var hidden = tests.cases().get(1);
        assertThat(hidden.sample()).isNull();
        assertThat(hidden.inputs()).containsEntry("question", "书展改至周六举行，欢迎参加。");
        assertThat(hidden.checks().get(0).referenceText()).isEqualTo("书展改至周六");
        assertThat(hidden.checks().get(0).criterion()).isEqualTo("准确表达书展延期至周六");

        // 写入边界使用替身，捕获的整包仍要通过真实导入、图编译和每个用例的输入绑定。
        var draft = imports.preview(task).draft().deepCopy();
        draft.remove("schemaVersion");
        draft.set("workflowMode", draft.remove("mode"));
        draft.set("referenceGraph", draft.remove("answerGraph"));
        new GenericGradingService(null, null, null, mapper, null, null)
                .validateTask(mapper.convertValue(draft, TaskDTO.class), tests);
    }

    @Test
    void aKnownInvalidWorkflowCanBeCorrectedOnTheSameModelWithoutResendingItsPrivateContent() {
        when(catalog.defaultLlm()).thenReturn(model);
        when(catalog.resolveLlm(model.id())).thenReturn(model);
        when(runtime.generate(any())).thenReturn(
                new TaskAuthoringRequest.Result(PLAN.replace("\"kind\":\"llm\"", "\"kind\":\"llm\",\"secretExtra\":true")),
                new TaskAuthoringRequest.Result(PLAN));
        var bad = org.assertj.core.api.Assertions.catchThrowableOfType(() -> service.propose(teacher, null, REQUIREMENT,
                null, java.util.List.of(), 1, 1, java.util.List.of(), null), PracticeAiService.InvalidPlan.class);
        assertThat(bad.getMessage()).doesNotContain("secretExtra", "书展");
        var corrected = service.propose(teacher, null, REQUIREMENT, null, java.util.List.of(), 1, 1, java.util.List.of(),
                new PracticeAiService.Correction(bad.model, bad.getMessage()));
        assertThat(corrected.draft().grading().path("cases").size()).isEqualTo(2);
        var calls = ArgumentCaptor.forClass(TaskAuthoringRequest.class);
        verify(runtime, times(2)).generate(calls.capture());
        assertThat(calls.getValue().instructions()).contains("校验反馈").doesNotContain("secretExtra", "书展");
        verifyNoInteractions(drafts, external);
    }

    @Test
    void repairExplainsWhichChecksFailedWithoutSendingHiddenExamplesOrJudgeMessages() throws Exception {
        var source = mapper.readTree(PLAN);
        var draft = GenericGradingDraft.validate(new PracticeAiGrading().build(source, "T100", model.id()));
        var config = new GenericGradingConfig(1, true, null, model.id(), draft.cases(),
                null, model.provider(), model.model(), 1L, draft.practice());
        var failed = draft.cases().stream().map(item -> {
            var result = mapper.createObjectNode().put("status", "FAILED")
                    .put("output", item.sample() == null ? "隐藏回答" : "遗漏活动名称");
            result.putArray("checks").addObject().put("status", "FAILED")
                    .put("code", item.checks().get(0).id()).put("message", "评审原文");
            return new PracticeTrial.Answer(result, List.of());
        }).toList();
        when(catalog.resolveLlm(model.id())).thenReturn(model);
        when(runtime.generate(any())).thenReturn(new TaskAuthoringRequest.Result("""
                {"analysis":"漏了事件名称","workflow":{"kind":"llm","instruction":"准确保留时间和活动名称"}}
                """));
        var repair = service.repair(teacher, REQUIREMENT, model, source.path("workflow"), config, failed);
        assertThat(repair.graph().toString()).contains("准确保留时间和活动名称");
        var request = ArgumentCaptor.forClass(TaskAuthoringRequest.class);
        verify(runtime).generate(request.capture());
        var material = request.getValue().material();
        assertThat(request.getValue().practiceProfile()).isEqualTo("repair_prompt");
        assertThat(material).contains("请准时到场", "遗漏活动名称", "SEMANTIC")
                .doesNotContain("书展", "周六", "隐藏回答", "评审原文", "时间调整");
        assertThat(mapper.readTree(material).at("/failures/1/checks/0").asText()).isEqualTo("SEMANTIC:answer");
        verifyNoInteractions(drafts, external);
    }

    static Stream<String> invalidPlans() {
        return Stream.of(
                PLAN.replace("从通知中提炼活动和时间。", "若消息中包含"),
                PLAN.replace("从通知中提炼活动和时间。", "统计通知中的活动，返回格式为"),
                PLAN.replace("一句话概括", "若信息缺失，回答"),
                PLAN.replace("\"name\":\"活动速记\"", "\"publishStatus\":\"PUBLISHED\",\"name\":\"活动速记\""),
                PLAN.replace("\"public\":false", "\"public\":true"),
                PLAN.replace("\"public\":true", "\"public\":false"),
                PLAN.replace("\"kind\":\"llm\"", "\"kind\":\"http-request\""),
                PLAN.replace("书展改至周六举行，欢迎参加。", "Bearer example1234567890"),
                PLAN.replace("\"kind\":\"llm\"", "\"kind\":\"tool\",\"kind\":\"llm\""),
                PLAN + "{}");
    }

    @ParameterizedTest(name = "invalid plan {index}")
    @MethodSource("invalidPlans")
    void rejectsInvalidOutputWithoutLeakingPrivateDataOrWritingADraft(String response) {
        when(catalog.defaultLlm()).thenReturn(model);
        when(runtime.generate(any())).thenReturn(new TaskAuthoringRequest.Result(response));
        assertThatThrownBy(() -> service.create(teacher, null, REQUIREMENT))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getCode()).isEqualTo(502))
                .hasMessageNotContaining(REQUIREMENT)
                .hasMessageNotContaining("书展")
                .hasMessageNotContaining("example1234567890");
        verify(runtime).generate(any());
        verifyNoInteractions(drafts, external);
    }

    @Test
    void preservesTheUnsupportedResultWithoutGeneratingASubstituteExercise() {
        when(catalog.defaultLlm()).thenReturn(model);
        when(runtime.generate(any())).thenReturn(new TaskAuthoringRequest.Result("{\"unsupported\":true}"));
        assertThatThrownBy(() -> service.create(teacher, null, REQUIREMENT))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo("task_ai_unsupported"));
        verify(runtime).generate(any());
        verifyNoInteractions(drafts, external);
    }

    @Test
    void refusesSensitiveRequirementsBeforeSendingThemToTheModel() {
        assertThatThrownBy(() -> service.create(teacher, null, "使用 Bearer example1234567890 出题"))
                .isInstanceOf(BusinessException.class).hasMessageNotContaining("example1234567890");
        verifyNoInteractions(catalog, runtime, drafts, external);
    }

    @Test
    void missingDefaultAndMismatchedSelectionCannotFallBackToOtherModels() {
        when(external.configured()).thenReturn(true);
        assertThatThrownBy(() -> service.create(teacher, null, REQUIREMENT))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getCode()).isEqualTo(503));
        UUID selected = UUID.randomUUID();
        when(catalog.resolveLlm(selected)).thenReturn(model);
        assertThatThrownBy(() -> service.create(teacher, selected, REQUIREMENT))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getCode()).isEqualTo(400));
        verify(catalog).defaultLlm();
        verify(catalog).resolveLlm(selected);
        verifyNoMoreInteractions(catalog);
        verifyNoInteractions(runtime, drafts, external);
    }

    @Test
    void platformTimeoutDoesNotRetryWithTheDefaultOrExternalModel() {
        when(catalog.resolveLlm(model.id())).thenReturn(model);
        when(runtime.generate(any())).thenThrow(new BusinessException(504, "upstream-private-data"));
        assertThatThrownBy(() -> service.create(teacher, model.id(), REQUIREMENT))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.getCode()).isEqualTo(504))
                .hasMessageNotContaining("upstream-private-data");
        verify(catalog).resolveLlm(model.id());
        verifyNoMoreInteractions(catalog);
        verify(runtime).generate(any());
        verifyNoInteractions(external, drafts);
    }
}
