package com.agent.training.task.controller;

import com.agent.training.common.exception.GlobalExceptionHandler;
import com.agent.training.common.interceptor.AdminAuthInterceptor;
import com.agent.training.common.interceptor.RequestAuthenticationInterceptor;
import com.agent.training.common.utils.JwtUtils;
import com.agent.training.task.converter.TaskConverter;
import com.agent.training.task.dto.GenericGradingConfig;
import com.agent.training.task.dto.GenericGradingPreview;
import com.agent.training.task.dto.MeetingNotesGradingConfig;
import com.agent.training.task.dto.KnowledgeQaGradingConfig;
import com.agent.training.task.entity.TaskRepository;
import com.agent.training.task.service.TaskConfigExamples;
import com.agent.training.task.service.TaskConfigImportService;
import com.agent.training.task.service.TaskService;
import com.agent.training.task.service.StudentSnapshotCache;
import com.agent.training.task.service.TaskManageService;
import com.agent.training.task.service.MeetingNotesGradingService;
import com.agent.training.task.service.KnowledgeQaGradingService;
import com.agent.training.task.service.GenericGradingService;
import com.agent.training.task.service.GenericGradingDraft;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class TaskAuthorizationTest {
    private final JwtUtils jwt = new JwtUtils(UUID.randomUUID().toString(), 60_000, 120_000);
    private final TaskService tasks = mock(TaskService.class);
    private final TaskConfigImportService taskConfigs = mock(TaskConfigImportService.class);
    private final MeetingNotesGradingService grading = mock(MeetingNotesGradingService.class);
    private final KnowledgeQaGradingService knowledgeGrading = mock(KnowledgeQaGradingService.class);
    private final GenericGradingService genericGrading = mock(GenericGradingService.class);
    private MockMvc mvc;
    private final com.agent.training.task.service.TaskPublicationService publications = mock(com.agent.training.task.service.TaskPublicationService.class);

    @BeforeEach
    void setUp() {
        var converter = new TaskConverter();
        var publicApi = new TaskController();
        ReflectionTestUtils.setField(publicApi, "taskService", tasks);
        ReflectionTestUtils.setField(publicApi, "taskConverter", converter);
        ReflectionTestUtils.setField(publicApi, "studentSnapshots", new StudentSnapshotCache(
                StudentSnapshotCache.Mode.DATABASE, null, null));
        when(publications.effective(any(TaskRepository.class))).thenAnswer(call -> converter.toDTO(call.getArgument(0)));
        ReflectionTestUtils.setField(publicApi, "publications", publications);
        mvc = MockMvcBuilders.standaloneSetup(publicApi,
                        new InternalTaskController(tasks, converter, publications, grading, knowledgeGrading, genericGrading),
                        new TaskManageController(tasks, mock(TaskManageService.class), converter,
                                taskConfigs, mock(TaskConfigExamples.class)), new MeetingNotesGradingController(grading),
                        new KnowledgeQaGradingController(knowledgeGrading), new GenericGradingController(genericGrading))
                .addInterceptors(new RequestAuthenticationInterceptor(jwt), new AdminAuthInterceptor())
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @Test
    void publicSingleAndBatchReadsUsePublishedContentForBothRoles() throws Exception {
        var draft = task("PUBLISHED");
        draft.setName("教师尚未发布的草稿");
        var snapshot = new com.agent.training.task.dto.TaskDTO();
        snapshot.setId(draft.getId());
        snapshot.setName("已经发布的内容");
        snapshot.setPublishedVersionId(UUID.randomUUID());
        when(tasks.getTaskById(draft.getId())).thenReturn(draft);
        when(tasks.getTasksByIds(List.of(draft.getId()))).thenReturn(List.of(draft));
        when(publications.effective(draft)).thenReturn(snapshot);
        when(publications.effective(List.of(draft), false)).thenReturn(List.of(snapshot));
        for (String role : List.of("teacher", "student")) {
            mvc.perform(get("/api/task/" + draft.getId()).header("Authorization", token(role)))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("已经发布的内容"));
            mvc.perform(post("/api/task/batch").header("Authorization", token(role))
                            .contentType("application/json").content("[\"" + draft.getId() + "\"]"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$[0].name").value("已经发布的内容"));
        }
    }

    @Test
    void retiredTaskMutationEndpointsHaveNoHandler() throws Exception {
        String student = token("student");
        mvc.perform(post("/api/task/create").header("Authorization", student)
                        .contentType("application/json").content("{}"))
                .andExpect(status().isMethodNotAllowed());
        mvc.perform(put("/api/task/" + UUID.randomUUID()).header("Authorization", student)
                        .contentType("application/json").content("{}"))
                .andExpect(status().isMethodNotAllowed());
        mvc.perform(delete("/api/task/" + UUID.randomUUID()).header("Authorization", student))
                .andExpect(status().isMethodNotAllowed());
        verifyNoInteractions(tasks);
    }

    @Test
    void studentCannotUseCurrentTaskManagementEndpoint() throws Exception {
        mvc.perform(delete("/api/task/manage/" + UUID.randomUUID())
                        .header("Authorization", token("student")))
                .andExpect(status().isForbidden());
        verifyNoInteractions(tasks);
    }

    @Test
    void studentCannotPreviewImportOrReadTheTeacherExample() throws Exception {
        for (String path : List.of("/api/task/manage/config", "/api/task/manage/config/preview")) {
            mvc.perform(post(path).header("Authorization", token("student"))
                            .contentType("application/json").content("{}"))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(get("/api/task/manage/config/examples/meeting-notes").header("Authorization", token("student")))
                .andExpect(status().isForbidden());
        verifyNoInteractions(tasks, taskConfigs);
    }

    @Test
    void genericHiddenCasesRequireTeacherManagementOrLabServiceIdentity() throws Exception {
        var task = task("PUBLISHED");
        var version = UUID.randomUUID();
        var cases = List.of(new GenericGradingConfig.Case("隐藏素材", Map.of("article", "测试文本"), List.of()));
        when(genericGrading.getDraft(task.getId())).thenReturn(new GenericGradingDraft(true, null, null, cases));
        when(genericGrading.getVersion(task.getId(), version)).thenReturn(
                new GenericGradingConfig(1, true, null, null, cases, null, null, null, null));
        when(tasks.getTaskById(task.getId())).thenReturn(task);
        var snapshot = snapshotWithAnswer(task);
        snapshot.setGenericGradingEnabled(true);
        when(publications.effective(task)).thenReturn(snapshot);
        String teacherConfig = "/api/task/manage/" + task.getId() + "/generic-grading";
        String publishedConfig = "/internal/tasks/" + task.getId() + "/versions/" + version + "/generic-grading";
        mvc.perform(get(teacherConfig).header("Authorization", token("student")))
                .andExpect(status().isForbidden());
        mvc.perform(put(teacherConfig).header("Authorization", token("student"))
                        .contentType("application/json").content("{}")).andExpect(status().isForbidden());
        mvc.perform(get(publishedConfig).header("Authorization", token("teacher")))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(publishedConfig).header("Authorization",
                        "Bearer " + jwt.generateServiceToken("agent-service-execution")))
                .andExpect(status().isForbidden());
        verifyNoInteractions(genericGrading);
        mvc.perform(get(teacherConfig).header("Authorization", token("teacher")))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.cases[0].inputs.article").value("测试文本"));
        mvc.perform(get(publishedConfig).header("Authorization", "Bearer " + jwt.generateServiceToken("agent-service-lab")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.schemaVersion").value(1));
        mvc.perform(get("/api/task/" + task.getId()).header("Authorization", token("student")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.genericGradingEnabled").value(true))
                .andExpect(jsonPath("$.cases").doesNotExist()).andExpect(jsonPath("$.genericGrading").doesNotExist());
    }

    @Test
    void preparingGenericPreviewRequiresLabServiceIdentity() throws Exception {
        UUID task = UUID.randomUUID();
        String endpoint = "/internal/tasks/" + task + "/generic-grading/preview";
        String payload = "{\"testCase\":{\"name\":\"隐藏素材\"}}";
        mvc.perform(post(endpoint).header("Authorization", token("teacher"))
                        .contentType("application/json").content(payload))
                .andExpect(status().isUnauthorized());
        mvc.perform(post(endpoint).header("Authorization", "Bearer " + jwt.generateServiceToken("agent-service-execution"))
                        .contentType("application/json").content(payload))
                .andExpect(status().isForbidden());
        verifyNoInteractions(genericGrading);

        when(genericGrading.preparePreview(eq(task), any())).thenReturn(
                new GenericGradingPreview(Map.of(), GenericGradingConfig.disabled()));
        mvc.perform(post(endpoint).header("Authorization", "Bearer " + jwt.generateServiceToken("agent-service-lab"))
                        .contentType("application/json").content(payload))
                .andExpect(status().isOk()).andExpect(jsonPath("$.config.schemaVersion").value(1));
        verify(genericGrading).preparePreview(eq(task), argThat(request -> "隐藏素材".equals(request.testCase().path("name").asText())));
    }

    @Test
    void hiddenCasesRequireTeacherOrServiceAndDoNotAppearInPublicTask() throws Exception {
        var task = task("PUBLISHED");
        var version = UUID.randomUUID();
        var hidden = new MeetingNotesGradingConfig(true, List.of(
                new MeetingNotesGradingConfig.Case("隐藏素材", "备用机交接", "先清点", "小周登记")));
        when(grading.getDraft(task.getId())).thenReturn(hidden);
        when(grading.getVersion(task.getId(), version)).thenReturn(hidden);
        when(tasks.getTaskById(task.getId())).thenReturn(task);
        var snapshot = snapshotWithAnswer(task);
        snapshot.setMeetingNotesGradingEnabled(true);
        when(publications.effective(task)).thenReturn(snapshot);

        String teacherPath = "/api/task/manage/" + task.getId() + "/grading";
        String internalPath = "/internal/tasks/" + task.getId() + "/versions/" + version + "/grading";
        mvc.perform(get(teacherPath).header("Authorization", token("student"))).andExpect(status().isForbidden());
        mvc.perform(put(teacherPath).header("Authorization", token("student"))
                .contentType("application/json").content("{}")).andExpect(status().isForbidden());
        mvc.perform(get(internalPath).header("Authorization", token("teacher"))).andExpect(status().isUnauthorized());
        mvc.perform(get(internalPath).header("Authorization", "Bearer " + jwt.generateServiceToken("agent-service-execution")))
                .andExpect(status().isForbidden());
        verifyNoInteractions(grading);
        mvc.perform(get(teacherPath).header("Authorization", token("teacher")))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.cases[0].topic").value("备用机交接"));
        mvc.perform(get(internalPath).header("Authorization", "Bearer " + jwt.generateServiceToken("agent-service-lab")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.cases[0].topic").value("备用机交接"));
        mvc.perform(get("/api/task/" + task.getId()).header("Authorization", token("student")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.meetingNotesGradingEnabled").value(true))
                .andExpect(jsonPath("$.cases").doesNotExist()).andExpect(jsonPath("$.meetingNotesGrading").doesNotExist());
    }

    @Test
    void publishedAnswerIsVisibleToTeachersAndRedactedFromStudentDetailsAndBatch() throws Exception {
        var task = task("PUBLISHED");
        when(tasks.getTaskById(task.getId())).thenReturn(task);
        when(tasks.getTasksByIds(List.of(task.getId()))).thenReturn(List.of(task));
        when(publications.effective(task)).thenAnswer(call -> snapshotWithAnswer(task));
        when(publications.effective(List.of(task), false)).thenAnswer(call -> List.of(snapshotWithAnswer(task)));
        for (String role : List.of("student", "teacher")) {
            boolean teacher = "teacher".equals(role);
            mvc.perform(get("/api/task/" + task.getId()).header("Authorization", token(role)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.templateGraph.graph").isMap())
                    .andExpect(teacher ? jsonPath("$.referenceGraph.graph").isMap() : jsonPath("$.referenceGraph").doesNotExist());
            mvc.perform(post("/api/task/batch").header("Authorization", token(role))
                            .contentType("application/json").content("[\"" + task.getId() + "\"]"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].templateGraph.graph").isMap())
                    .andExpect(teacher ? jsonPath("$[0].referenceGraph.graph").isMap() : jsonPath("$[0].referenceGraph").doesNotExist());
        }
    }

    @Test
    void knowledgeQaGradingSeparatesTeacherLabAndStudentFields() throws Exception {
        var task = task("PUBLISHED");
        var version = UUID.randomUUID();
        var datasetId = UUID.randomUUID();
        var judgeId = UUID.randomUUID();
        var hidden = List.of(new KnowledgeQaGradingConfig.Case("隐藏场景", "设备审批流程是什么？",
                "审批要求", "资料原文", "L-01"));
        when(knowledgeGrading.getVersion(task.getId(), version)).thenReturn(
                new KnowledgeQaGradingConfig(true, datasetId, judgeId, hidden, "corpus", "provider", "judge", 10L));
        when(knowledgeGrading.getDraft(task.getId())).thenReturn(
                new KnowledgeQaGradingService.Draft(true, datasetId, judgeId, hidden));
        when(tasks.getTaskById(task.getId())).thenReturn(task);
        var snapshot = snapshotWithAnswer(task);
        snapshot.setKnowledgeQaGradingEnabled(true);
        when(publications.effective(task)).thenReturn(snapshot);
        String teacherPath = "/api/task/manage/" + task.getId() + "/knowledge-qa-grading";
        String labPath = "/internal/tasks/" + task.getId() + "/versions/" + version + "/knowledge-qa-grading";
        mvc.perform(get(teacherPath).header("Authorization", token("student"))).andExpect(status().isForbidden());
        mvc.perform(get(labPath).header("Authorization", token("teacher"))).andExpect(status().isUnauthorized());
        mvc.perform(get(labPath).header("Authorization", "Bearer " + jwt.generateServiceToken("agent-service-execution")))
                .andExpect(status().isForbidden());
        mvc.perform(get(teacherPath).header("Authorization", token("teacher")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.cases[0].citation").value("L-01"))
                .andExpect(jsonPath("$.datasetRevision").doesNotExist());
        mvc.perform(get(labPath).header("Authorization", "Bearer " + jwt.generateServiceToken("agent-service-lab")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.judgeModelRevision").value(10));
        mvc.perform(get("/api/task/" + task.getId()).header("Authorization", token("student")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.knowledgeQaGradingEnabled").value(true))
                .andExpect(jsonPath("$.cases").doesNotExist()).andExpect(jsonPath("$.judgeModelId").doesNotExist());
    }

    private com.agent.training.task.dto.TaskDTO snapshotWithAnswer(TaskRepository task) {
        var snapshot = new com.agent.training.task.dto.TaskDTO();
        snapshot.setId(task.getId());
        snapshot.setTemplateGraph(Map.of("graph", Map.of("nodes", List.of())));
        snapshot.setReferenceGraph(Map.of("graph", Map.of("nodes", List.of(Map.of("id", "reference")))));
        return snapshot;
    }

    @Test
    void unpublishedTaskIsHiddenFromStudentButAvailableForTeacherReview() throws Exception {
        var task = task("DRAFT");
        when(tasks.getTaskById(task.getId())).thenReturn(task);
        mvc.perform(get("/api/task/" + task.getId()).header("Authorization", token("student")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/task/" + task.getId()).header("Authorization", token("teacher")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.publishStatus").value("DRAFT"));
    }

    @Test
    void onlyServiceTokenCanReadAllTaskSummariesIncludingDrafts() throws Exception {
        when(tasks.getAllTasks()).thenReturn(List.of(task("PUBLISHED"), task("DRAFT"), task("UNPUBLISHED")));
        mvc.perform(get("/internal/tasks/summaries").header("Authorization", token("admin")))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/internal/tasks/summaries").header("Authorization",
                        "Bearer " + jwt.generateServiceToken("agent-service-execution")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[1].publishStatus").value("DRAFT"));
    }

    private String token(String role) {
        return "Bearer " + jwt.generateAccessToken(UUID.randomUUID(), "test", role);
    }

    private TaskRepository task(String status) {
        var task = new TaskRepository();
        task.setId(UUID.randomUUID());
        task.setPublishStatus(status);
        return task;
    }
}
