package com.agent.training.task.service;

import com.agent.training.common.handler.MyUUIDTypeHandler;
import com.agent.training.task.converter.TaskConverter;
import com.agent.training.resource.client.KnowledgeAccessClient;
import com.agent.training.model.client.PlatformModelClient;
import com.agent.training.model.dto.PlatformModelBinding;
import com.agent.training.task.dto.KnowledgeQaGradingConfig;
import com.agent.training.task.dto.MeetingNotesGradingConfig;
import com.agent.training.task.dto.TaskDTO;
import com.agent.training.task.entity.TaskRepository;
import com.agent.training.task.mapper.TaskRepositoryMapper;
import com.agent.training.task.service.impl.TaskServiceImpl;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionTemplate;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;

/** 每个用例使用独立 PostgreSQL schema，验证真实事务和 JSONB，而非模拟持久化。 */
@EnabledIfEnvironmentVariable(named = "LAB_RUN_TEST_JDBC_URL", matches = ".+")
class TaskPublicationPostgresTest {
    private final String schema = "task_publication_it_" + UUID.randomUUID().toString().replace("-", "");
    private final TaskConverter converter = new TaskConverter();
    private JdbcTemplate admin;
    private JdbcTemplate jdbc;
    private TaskServiceImpl drafts;
    private TaskPublicationService publications;
    private MeetingNotesGradingService grading;
    private KnowledgeQaGradingService knowledgeGrading;
    private GenericGradingService genericGrading;
    private final KnowledgeAccessClient corpus = mock(KnowledgeAccessClient.class);
    private final PlatformModelClient models = mock(PlatformModelClient.class);
    private final StringRedisTemplate cacheRedis = mock(StringRedisTemplate.class, RETURNS_DEEP_STUBS);
    private AnnotationConfigApplicationContext context;

    @BeforeEach
    void setUp() throws Exception {
        admin = new JdbcTemplate(dataSource());
        admin.execute("CREATE SCHEMA " + schema);
        var isolated = dataSource();
        isolated.setCurrentSchema(schema);
        jdbc = new JdbcTemplate(isolated);
        apply("schema.sql");
        var config = new MybatisConfiguration();
        config.setMapUnderscoreToCamelCase(true);
        config.getTypeHandlerRegistry().register(MyUUIDTypeHandler.class);
        config.addMapper(TaskRepositoryMapper.class);
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(isolated);
        factory.setConfiguration(config);
        var tasks = new SqlSessionTemplate(factory.getObject()).getMapper(TaskRepositoryMapper.class);
        drafts = new TaskServiceImpl();
        ReflectionTestUtils.setField(drafts, "baseMapper", tasks);
        context = new AnnotationConfigApplicationContext();
        context.register(TxConfiguration.class);
        context.registerBean(PlatformTransactionManager.class, () -> new JdbcTransactionManager(isolated));
        var namedJdbc = new NamedParameterJdbcTemplate(jdbc);
        var mapper = new ObjectMapper().findAndRegisterModules();
        context.registerBean(MeetingNotesGradingService.class, () -> new MeetingNotesGradingService(tasks, converter,
                namedJdbc, mapper));
        context.registerBean(KnowledgeQaGradingService.class, () -> new KnowledgeQaGradingService(tasks, converter,
                namedJdbc, mapper, corpus, models));
        context.registerBean(GenericGradingService.class, () -> new GenericGradingService(tasks, converter,
                namedJdbc, mapper, corpus, models));
        context.registerBean(PracticeTemplates.class, () -> new PracticeTemplates(mapper,
                new TaskConfigImportService(mapper, converter, drafts), context.getBean(GenericGradingService.class), namedJdbc));
        context.registerBean(TaskPublicationService.class, () -> new TaskPublicationService(tasks, converter,
                namedJdbc, mapper, context.getBean(MeetingNotesGradingService.class),
                context.getBean(KnowledgeQaGradingService.class), context.getBean(GenericGradingService.class), context));
        context.registerBean(StudentSnapshotCache.class, () -> new StudentSnapshotCache(
                StudentSnapshotCache.Mode.PROTECTED, cacheRedis, mapper));
        context.refresh();
        publications = context.getBean(TaskPublicationService.class);
        grading = context.getBean(MeetingNotesGradingService.class);
        knowledgeGrading = context.getBean(KnowledgeQaGradingService.class);
        genericGrading = context.getBean(GenericGradingService.class);
    }

    private TaskRepository publish(UUID id) {
        return publications.publish(id, knowledgeGrading.preparePublication(id), genericGrading.preparePublication(id));
    }

    @Test
    void publicationValidatesTemplatesAndFreezesModeWithoutInjectingChatInput() {
        var draft = create();
        draft.setTemplateGraph("""
                {"graph":{"nodes":[{"id":"s","data":{"type":"start","variables":[]}}],"edges":[]}}
                """);
        var id = draft.getId();
        drafts.updateTask(id, draft);
        var original = publish(id);
        var edit = converter.toDTO(original);
        assertThat(publish(id).getPublishedVersionId()).isEqualTo(original.getPublishedVersionId());
        var template = edit.getTemplateGraph();
        var withVariables = new java.util.LinkedHashMap<>(template);
        withVariables.put("unsupported", java.util.List.of(java.util.Map.of("name", "example")));
        edit.setTemplateGraph(withVariables);
        drafts.updateTask(id, converter.toEntity(edit));
        assertThatThrownBy(() -> publish(id)).hasMessageContaining("不支持的配置项");
        edit.setTemplateGraph(template);
        edit.setWorkflowMode("unsupported");
        assertThatThrownBy(() -> drafts.updateTask(id, converter.toEntity(edit))).hasMessageContaining("模式不受支持");
        assertThat(count()).isOne();

        // 教学底图可只有开始节点。切到聊天模式生成新快照，不能给旧图补写隐式 query。
        edit.setWorkflowMode("chat");
        drafts.updateTask(id, converter.toEntity(edit));
        var chat = publish(id);
        assertThat(chat.getPublishedVersionId()).isNotEqualTo(original.getPublishedVersionId());
        assertThat(chat.getWorkflowMode()).isEqualTo("chat");
        assertThat(publications.getVersion(id, chat.getPublishedVersionId()).getTemplateGraph()).isEqualTo(template);
        assertThat(publish(id).getPublishedVersionId()).isEqualTo(chat.getPublishedVersionId());
        assertThat(publications.getVersion(id, original.getPublishedVersionId()).getWorkflowMode()).isEqualTo("workflow");
        assertThat(count()).isEqualTo(2);
    }

    @Test
    void rollbackDoesNotPrewarmAndCommittedVersionIsCached() {
        var task = create();
        var tx = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
        tx.executeWithoutResult(status -> {
            publish(task.getId());
            status.setRollbackOnly();
        });
        verifyNoInteractions(cacheRedis);
        assertThat(count()).isZero();
        var published = publish(task.getId());
        var key = "task:student-snapshot:v1:" + task.getId() + ":" + published.getPublishedVersionId();
        verify(cacheRedis.opsForValue()).set(eq(key), contains(published.getPublishedVersionId().toString()),
                eq(Duration.ofHours(1)));
    }

    @AfterEach
    void tearDown() {
        if (context != null) context.close();
        if (admin != null) admin.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
    }

    @Test
    void draftEditsDoNotLeakAndNewPublicationRetainsHistoricalContent() {
        var task = create();
        var first = publish(task.getId());
        TaskDTO edit = converter.toDTO(first);
        edit.setName("新的教学要求");
        edit.setTags(List.of());
        edit.setTestCases(List.of());
        // 管理端 payload 不能直接改发布状态、时间或指针。
        edit.setPublishStatus("DRAFT");
        edit.setPublishedVersionId(UUID.randomUUID());
        var saved = drafts.updateTask(task.getId(), converter.toEntity(edit));
        assertThat(saved.getPublishedVersionId()).isEqualTo(first.getPublishedVersionId());
        assertThat(saved.getPublishStatus()).isEqualTo("PUBLISHED");
        assertThat(saved.getTestCases()).isEqualTo("[]");
        assertThat(publications.effective(saved).getName()).isEqualTo("初始教学要求");
        assertThat(publications.effective(List.of(saved), true).get(0).getName()).isEqualTo("初始教学要求");
        assertThat(publications.effective(List.of(saved), true).get(0).getTemplateGraph()).isNull();

        var second = publish(task.getId());
        assertThat(second.getPublishedVersionId()).isNotEqualTo(first.getPublishedVersionId());
        assertThat(publications.effective(second).getName()).isEqualTo("新的教学要求");
        assertThat(publications.getVersion(task.getId(), first.getPublishedVersionId()).getName()).isEqualTo("初始教学要求");
        assertThatThrownBy(() -> publications.getVersion(UUID.randomUUID(), first.getPublishedVersionId()))
                .hasMessageContaining("不存在");
        assertThatThrownBy(() -> jdbc.update("UPDATE task_publication SET snapshot='{}'::jsonb WHERE id=?",
                first.getPublishedVersionId())).hasMessageContaining("immutable");
    }

    @Test
    void concurrentIdenticalPublicationCreatesOnlyOneSnapshotAndUnpublishKeepsHistory() throws Exception {
        var task = create();
        var start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(4);
        try {
            var calls = java.util.stream.IntStream.range(0, 4).mapToObj(i -> executor.submit(() -> {
                start.await();
                return publish(task.getId()).getPublishedVersionId();
            })).toList();
            start.countDown();
            UUID version = calls.get(0).get(15, TimeUnit.SECONDS);
            for (var call : calls) assertThat(call.get(15, TimeUnit.SECONDS)).isEqualTo(version);
            assertThat(count()).isEqualTo(1);
            assertThat(publications.unpublish(task.getId()).getPublishStatus()).isEqualTo("DRAFT");
            assertThat(publications.getVersion(task.getId(), version).getPublishStatus()).isEqualTo("PUBLISHED");
            assertThat(publish(task.getId()).getPublishedVersionId()).isEqualTo(version);
            drafts.deleteTask(task.getId());
            assertThat(publications.getVersion(task.getId(), version).getName()).isEqualTo("初始教学要求");
        } finally { executor.shutdownNow(); }
    }

    @Test
    void failedPointerUpdateRollsBackSnapshotAndInvalidGraphCannotPublish() {
        var task = create();
        jdbc.execute("""
                CREATE FUNCTION fail_publish() RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN RAISE EXCEPTION 'injected publication failure'; END; $$;
                CREATE TRIGGER fail_publish BEFORE UPDATE ON task_repository
                FOR EACH ROW EXECUTE FUNCTION fail_publish();
                """);
        assertThatThrownBy(() -> publish(task.getId())).hasMessageContaining("injected publication failure");
        assertThat(count()).isZero();
        assertThat(drafts.getTaskById(task.getId()).getPublishedVersionId()).isNull();
        jdbc.execute("DROP TRIGGER fail_publish ON task_repository");
        jdbc.update("UPDATE task_repository SET template_graph='{\"graph\":null}'::jsonb WHERE id=?", task.getId());
        assertThatThrownBy(() -> publish(task.getId())).hasMessageContaining("graph.nodes");
        assertThat(count()).isZero();
    }

    @Test
    void missingPublicationCannotExposeDraft() {
        var published = create();
        jdbc.update("UPDATE task_repository SET publish_status='PUBLISHED' WHERE id=?", published.getId());
        assertThatThrownBy(() -> publications.effective(drafts.getTaskById(published.getId())))
                .hasMessageContaining("发布版本缺失");
        assertThat(count()).isZero();
    }

    @Test
    void gradingUpdatesOnlyReachPublishedVersionAfterRepublish() throws Exception {
        var mapper = new ObjectMapper();
        var importer = new TaskConfigImportService(mapper, converter, drafts);
        var example = new ClassPathResource("task-config-examples/meeting-notes.json");
        var task = importer.create(mapper.readTree(example.getContentAsString(StandardCharsets.UTF_8)), UUID.randomUUID());
        var initial = publish(task.getId()).getPublishedVersionId();
        var inputs = mapper.valueToTree(new MeetingNotesGradingConfig(true, List.of(
                new MeetingNotesGradingConfig.Case("设备组", "盘点", "周五结束", "小周登记"))));
        grading.saveDraft(task.getId(), inputs);
        assertThat(grading.getDraft(task.getId()).enabled()).isTrue();
        assertThat(grading.getVersion(task.getId(), initial).enabled()).isFalse();
        assertThat(publications.getVersion(task.getId(), initial).getMeetingNotesGradingEnabled()).isNull();

        var enabled = publish(task.getId()).getPublishedVersionId();
        assertThat(enabled).isNotEqualTo(initial);
        assertThat(publications.getVersion(task.getId(), enabled).getMeetingNotesGradingEnabled()).isTrue();
        assertThat(grading.getVersion(task.getId(), enabled)).isEqualTo(grading.getDraft(task.getId()));
        assertThat(publish(task.getId()).getPublishedVersionId()).isEqualTo(enabled);

        grading.saveDraft(task.getId(), mapper.valueToTree(new MeetingNotesGradingConfig(true, List.of(
                new MeetingNotesGradingConfig.Case("设备组", "现场检查", "周五结束", "小周登记")))));
        var updated = publish(task.getId()).getPublishedVersionId();
        assertThat(updated).isNotEqualTo(enabled);
        assertThat(grading.getVersion(task.getId(), enabled).cases().get(0).topic()).isEqualTo("盘点");
        assertThat(grading.getVersion(task.getId(), updated).cases().get(0).topic()).isEqualTo("现场检查");
    }

    @Test
    void genericPublicationFreezesDataAndLegacyGradingCannotBeEnabledInTheSameVersion() throws Exception {
        var mapper = new ObjectMapper();
        var importer = new TaskConfigImportService(mapper, converter, drafts);
        var example = new ClassPathResource("task-config-examples/meeting-notes.json");
        var task = importer.create(mapper.readTree(example.getContentAsString(StandardCharsets.UTF_8)), UUID.randomUUID());
        var id = task.getId();
        var old = publish(id).getPublishedVersionId();
        assertThat(genericGrading.getVersion(id, old).enabled()).isFalse();

        UUID judge = UUID.randomUUID();
        var converted = mapper.readTree("""
                {"enabled":true,"judgeModelId":"%s","cases":[
                  {"name":"会议素材","inputs":{"topic":"原任务","decisions":"原决定","actions":"原待办"},
                   "checks":[{"id":"a","label":"主题","type":"SEMANTIC","output":"minutes","criterion":"保留会议主题"}]}
                ]}
                """.formatted(judge));
        genericGrading.saveDraft(id, converted);
        when(models.resolveLlm(judge)).thenReturn(new PlatformModelBinding(judge, "llm", "unit/provider", "judge", 3L));
        grading.saveDraft(id, mapper.valueToTree(new MeetingNotesGradingConfig(true, List.of(
                new MeetingNotesGradingConfig.Case("原题", "会议", "结束", "登记")))));
        assertThatThrownBy(() -> publish(id)).hasMessageContaining("只能启用一种判题");
        assertThat(drafts.getTaskById(id).getPublishedVersionId()).isEqualTo(old);
        grading.saveDraft(id, mapper.readTree("{\"enabled\":false,\"cases\":[]}"));

        var first = publish(id).getPublishedVersionId();
        var pinned = genericGrading.getVersion(id, first);
        assertThat(first).isNotEqualTo(old);
        assertThat(publications.getVersion(id, first).getGenericGradingEnabled()).isTrue();
        assertThat(publications.getVersion(id, first).getMeetingNotesGradingEnabled()).isNull();
        assertThat(pinned.schemaVersion()).isEqualTo(1);
        assertThat(pinned.judgeModelRevision()).isEqualTo(3L);
        assertThat(pinned.cases().get(0).inputs().get("topic")).isEqualTo("原任务");
        assertThat(publish(id).getPublishedVersionId()).isEqualTo(first);

        ((com.fasterxml.jackson.databind.node.ObjectNode) converted.at("/cases/0/inputs")).put("topic", "新任务");
        var stale = genericGrading.preparePublication(id);
        genericGrading.saveDraft(id, converted);
        assertThatThrownBy(() -> publications.publish(id, knowledgeGrading.preparePublication(id), stale))
                .hasMessageContaining("通用判题草稿已变更");
        var second = publish(id).getPublishedVersionId();
        assertThat(second).isNotEqualTo(first);
        assertThat(genericGrading.getVersion(id, first)).isEqualTo(pinned);
        assertThat(genericGrading.getVersion(id, second).cases().get(0).inputs().get("topic")).isEqualTo("新任务");
        assertThat(genericGrading.getVersion(id, old).enabled()).isFalse();
    }

    @Test
    void knowledgeQaPublicationPinsRevisionsAndBindsPortableReferenceOnly() throws Exception {
        var mapper = new ObjectMapper();
        var graph = """
                {"graph":{"nodes":[
                  {"id":"start","data":{"type":"start","variables":[{"variable":"question","type":"paragraph","required":true}]}},
                  {"id":"retrieval","data":{"type":"knowledge-retrieval","dataset_id":"",
                    "query_variable_selector":["start","question"],"retrieval":{"top_k":4,"reranking_enable":false}}},
                  {"id":"llm","data":{"type":"llm","model":{"provider":"unit/provider","name":"answer","mode":"chat"},
                    "context":{"enabled":true,"variable_selector":["retrieval","result"]},
                    "prompt_template":[{"role":"system","text":"资料 {{#context#}}"},
                      {"role":"user","text":"问题 {{#start.question#}}"}]}},
                  {"id":"end","data":{"type":"end","outputs":[{"variable":"answer","value_selector":["llm","text"]}]}}],
                  "edges":[{"id":"a","source":"start","target":"retrieval"},{"id":"b","source":"retrieval","target":"llm"},
                    {"id":"c","source":"llm","target":"end"}]}}
                """;
        var task = new TaskRepository();
        task.setId(UUID.randomUUID());
        task.setDeleted(0);
        task.setName("设备借用问答");
        task.setWorkflowMode("workflow");
        task.setTemplateGraph(graph);
        task.setReferenceGraph(graph);
        task.setStandardStepProtocol("""
                {"mode":"STANDARD","version":"v1","steps":[{"stepId":"answer","index":1,"title":"配置回答","validators":[]}]}
                """);
        drafts.createTask(task);
        UUID id = task.getId();
        UUID dataset = UUID.randomUUID();
        UUID judgeId = UUID.randomUUID();
        var cases = List.of(new KnowledgeQaGradingConfig.Case("设备借用", "借用时间？", "两个工作日", "工作日两天", "[L-01]"));
        var input = new KnowledgeQaGradingService.Draft(true, dataset, judgeId, cases);
        assertThat(knowledgeGrading.saveDraft(id, mapper.valueToTree(input)).cases().get(0).citation()).isEqualTo("L-01");
        when(corpus.getGradingCorpusRevision(dataset)).thenReturn("corpus-v1", "corpus-v1", "corpus-v2");
        when(models.resolveLlm(judgeId)).thenReturn(new PlatformModelBinding(judgeId, "llm", "unit/provider", "judge", 3L));

        var first = publish(id).getPublishedVersionId();
        var snapshot = publications.getVersion(id, first);
        String datasetPath = "/graph/nodes/1/data/dataset_id";
        assertThat(snapshot.getKnowledgeQaGradingEnabled()).isTrue();
        assertThat(mapper.valueToTree(snapshot.getReferenceGraph()).at(datasetPath).asText()).isEqualTo(dataset.toString());
        assertThat(mapper.valueToTree(snapshot.getTemplateGraph()).at(datasetPath).textValue()).isEmpty();
        assertThat(mapper.readTree(drafts.getTaskById(id).getReferenceGraph()).at(datasetPath).textValue()).isEmpty();
        assertThat(publish(id).getPublishedVersionId()).isEqualTo(first);
        var second = publish(id).getPublishedVersionId();
        assertThat(second).isNotEqualTo(first);
        assertThat(knowledgeGrading.getVersion(id, first).datasetRevision()).isEqualTo("corpus-v1");
        assertThat(knowledgeGrading.getVersion(id, second).datasetRevision()).isEqualTo("corpus-v2");
        assertThat(knowledgeGrading.getVersion(id, second).judgeModelRevision()).isEqualTo(3L);
    }

    @Test
    void rollsBackTheWholeGeneratedDraftWhenGradingCannotBindToItsGraph() {
        var templates = context.getBean(PracticeTemplates.class);
        var source = templates.materialize(new PracticeTemplates.Create("A1007", null, null, null));
        // 两张图都能导入，但检查项绑定了不存在的输出，必须回滚已经写入的任务。
        source.grading().withObject("/cases/0/checks/0").put("output", "missing_output");
        assertThatThrownBy(() -> templates.savePackage(source, UUID.randomUUID()))
                .isInstanceOf(com.agent.training.common.exception.BusinessException.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM task_repository", Long.class)).isZero();
        assertThat(count()).isZero();
    }

    private com.agent.training.task.dto.GenericGradingPreview startTrial(UUID id, int index, boolean starter) {
        var mapper = new ObjectMapper();
        var saved = genericGrading.getDraft(id);
        return genericGrading.preparePreview(id, new com.agent.training.task.dto.GenericGradingPreview.Request(
                saved.datasetId(), saved.judgeModelId(), mapper.valueToTree(saved.cases().get(index)),
                mapper.valueToTree(saved.practice()), starter));
    }

    private void confirmTrials(UUID id) {
        for (int i = 0; i < genericGrading.getDraft(id).cases().size(); i++) {
            var trial = startTrial(id, i, false);
            genericGrading.completeTrial(id, new com.agent.training.task.dto.GenericGradingPreview.Completion(trial.receipt(), true));
        }
    }

    @Test
    void publishingChecksEachCurrentCaseAndRejectsLateReceipts() {
        var id = context.getBean(PracticeTemplates.class).create(
                new PracticeTemplates.Create("A1007", null, null, null), UUID.randomUUID());
        assertThat(startTrial(id, 0, true).receipt()).isNull();
        confirmTrials(id);
        var late = startTrial(id, 0, false);
        var latest = startTrial(id, 0, false);
        assertThatThrownBy(() -> publish(id)).hasMessageContaining("参考图");
        genericGrading.completeTrial(id, new com.agent.training.task.dto.GenericGradingPreview.Completion(latest.receipt(), false));
        assertThatThrownBy(() -> genericGrading.completeTrial(id,
                new com.agent.training.task.dto.GenericGradingPreview.Completion(late.receipt(), true)))
                .hasMessageContaining("已被更新");
        assertThatThrownBy(() -> publish(id)).hasMessageContaining("参考图");
        confirmTrials(id);
        assertThat(publish(id).getPublishedVersionId()).isNotNull();
        var edited = new ObjectMapper().valueToTree(genericGrading.getDraft(id));
        edited.withObject("/practice").put("maxSteps", 20);
        genericGrading.saveDraft(id, edited);
        assertThatThrownBy(() -> publish(id)).hasMessageContaining("参考图");
        confirmTrials(id);
        jdbc.update("UPDATE task_repository SET reference_graph=jsonb_set(reference_graph, '{graph,nodes,0,data,title}', '\"改过\"') WHERE id=?", id);
        assertThatThrownBy(() -> publish(id)).hasMessageContaining("参考图");
    }

    @Test
    void untestedPracticeCannotBePublished() {
        var id = context.getBean(PracticeTemplates.class).create(
                new PracticeTemplates.Create("A1007", null, null, null), UUID.randomUUID());
        assertThatThrownBy(() -> publish(id)).hasMessageContaining("参考图");
        assertThat(count()).isZero();
    }

    @Test
    void copyPracticePreservesBothGraphsAndRulesButCreatesANewUnpublishedTask() {
        var mapper = new ObjectMapper().findAndRegisterModules();
        var templates = new PracticeTemplates(mapper, new TaskConfigImportService(mapper, converter, drafts),
                genericGrading, new NamedParameterJdbcTemplate(jdbc));
        UUID author = UUID.randomUUID();
        UUID original = templates.create(new PracticeTemplates.Create("A1007", null, null, null), author);
        confirmTrials(original);
        var published = publish(original);
        UUID teacher = UUID.randomUUID();
        assertThatThrownBy(() -> templates.copy(original, "A 10", teacher))
                .isInstanceOf(com.agent.training.common.exception.BusinessException.class);
        assertThatThrownBy(() -> templates.copy(original, "a1007", teacher))
                .isInstanceOf(com.agent.training.common.exception.BusinessException.class);
        UUID duplicate = templates.copy(original, "B2007", teacher);
        var copy = drafts.getTaskById(duplicate);
        assertThat(duplicate).isNotEqualTo(original);
        assertThat(copy.getPublishStatus()).isEqualTo("DRAFT");
        assertThat(copy.getPublishedVersionId()).isNull();
        // 正常任务查询不回显监控人；通过授权查询确认归属，不能放开实体字段的读取。
        assertThat(drafts.canReadRuntimeMetrics(original, author)).isTrue();
        assertThat(drafts.canReadRuntimeMetrics(duplicate, teacher)).isTrue();
        assertThat(drafts.canReadRuntimeMetrics(duplicate, author)).isFalse();
        assertThat(copy.getTemplateGraph()).isEqualTo(published.getTemplateGraph());
        assertThat(copy.getReferenceGraph()).isEqualTo(published.getReferenceGraph());
        var source = genericGrading.getDraft(original);
        var rules = genericGrading.getDraft(duplicate);
        assertThat(source.practice().code()).isEqualTo("A1007");
        assertThat(rules.practice().code()).isEqualTo("B2007");
        assertThat(rules.cases()).isEqualTo(source.cases());
        assertThat(count()).isEqualTo(1);
        drafts.deleteTask(duplicate);
        assertThatThrownBy(() -> templates.copy(duplicate, "B2008", teacher))
                .isInstanceOf(com.agent.training.common.exception.BusinessException.class);
    }

    private PracticeJobs jobs() {
        return new PracticeJobs(new NamedParameterJdbcTemplate(jdbc), new ObjectMapper().findAndRegisterModules(),
                genericGrading, context.getBean(PracticeTemplates.class),
                new TransactionTemplate(context.getBean(PlatformTransactionManager.class)));
    }

    @Test
    void durableTrialDoesNotDispatchACancelledOrStaleCase() {
        var jobs = jobs();
        var author = UUID.randomUUID();
        var task = context.getBean(PracticeTemplates.class).create(new PracticeTemplates.Create("A1007", null, null, null), author);
        var id = jobs.submit(author, new PracticeJobs.Request(UUID.randomUUID(), null, null, null, 1, false, task)).get(0).id();
        jobs.prepare(jobs.claim());
        var pending = jobs.claim();
        assertThat(jobs.stop(author, id).stopping()).isTrue();
        assertThat(jobs.begin(pending, pending.data().snapshot.reference(), 0)).isNull();
        assertThat(jobs.detail(author, id).job().status()).isEqualTo("CANCELLED");
        jobs.resume(author, id);
        var stale = jobs.claim();
        jdbc.update("UPDATE task_repository SET name='已修改的草稿' WHERE id=?", task);
        assertThat(jobs.begin(stale, stale.data().snapshot.reference(), 0)).isNull();
        var report = jobs.detail(author, id).job();
        assertThat(report.status()).isEqualTo("REVIEW");
        assertThat(report.stale()).isTrue();
        assertThat(jdbc.queryForObject("SELECT practice_trials::text FROM task_repository WHERE id=?", String.class, task))
                .isEqualTo("{}");
    }

    @Test
    void durableTrialNeverWritesALateRepairOverATeacherEdit() {
        var jobs = jobs();
        var author = UUID.randomUUID();
        var mapper = new ObjectMapper();
        var id = jobs.submit(author, new PracticeJobs.Request(UUID.randomUUID(), "测试修正", null, null, null, true, null)).get(0).id();
        var draft = PracticeTemplates.materialize(new PracticeTemplates.Create("A1007", null, null, null), mapper);
        jobs.generated(jobs.claim(), new PracticeAiService.Proposal(draft, null, mapper.createObjectNode()), null);
        jobs.prepare(jobs.claim());
        var report = jobs.detail(author, id).job();
        var taskId = report.taskId();
        for (int i = 0; i < report.total(); i++) {
            var initial = jobs.claim();
            var ticket = jobs.begin(initial, initial.data().snapshot.reference(), i);
            jobs.recorded(initial, ticket, new com.agent.training.task.dto.PracticeTrial.Answer(
                    mapper.createObjectNode().put("status", "FAILED"), List.of()));
        }
        var repair = jobs.claim();
        var candidate = (com.fasterxml.jackson.databind.node.ObjectNode) repair.data().snapshot.reference().deepCopy();
        ((com.fasterxml.jackson.databind.node.ObjectNode) candidate.at("/graph/nodes/0/data")).put("title", "修正提议");
        jobs.repaired(repair, new PracticeAiService.Repair("尝试修正", candidate));
        for (int i = 0; i < report.total(); i++) {
            var retest = jobs.claim();
            var ticket = jobs.begin(retest, retest.data().candidate, i);
            if (i == report.total() - 1) {
                jdbc.update("""
                        UPDATE task_repository SET reference_graph=jsonb_set(reference_graph,
                        '{graph,nodes,0,data,title}',to_jsonb('教师最新版本'::text)) WHERE id=?
                        """, taskId);
            }
            jobs.recorded(retest, ticket, new com.agent.training.task.dto.PracticeTrial.Answer(
                    mapper.createObjectNode().put("status", "PASSED"), List.of()));
        }
        var finished = jobs.detail(author, id);
        assertThat(finished.job().status()).isEqualTo("REVIEW");
        assertThat(finished.job().repaired()).isFalse();
        assertThat(finished.job().stale()).isTrue();
        assertThat(finished.answers()).hasSize(report.total());
        assertThat(finished.retryAnswers()).hasSize(report.total());
        assertThat(jdbc.queryForObject("SELECT reference_graph#>>'{graph,nodes,0,data,title}' FROM task_repository WHERE id=?",
                String.class, taskId)).isEqualTo("教师最新版本");
        assertThat(count()).isZero();
    }

    @Test
    void durableTrialIsIdempotentOwnerOnlyAndResumesAtTheFirstUnfinishedCase() throws Exception {
        apply("db/migration/V20261216_02_practice_authoring.sql");
        var jobs = jobs();
        var author = UUID.randomUUID();
        var task = context.getBean(PracticeTemplates.class).create(new PracticeTemplates.Create("A1007", null, null, null), author);
        var request = new PracticeJobs.Request(UUID.randomUUID(), null, null, null, 1, false, task);
        var id = jobs.submit(author, request).get(0).id();
        assertThat(jobs.submit(author, request).get(0).id()).isEqualTo(id);
        assertThatThrownBy(() -> jobs.detail(UUID.randomUUID(), id)).hasMessageContaining("不存在");
        assertThatThrownBy(() -> jobs.stop(UUID.randomUUID(), id)).hasMessageContaining("不存在");
        var calls = new java.util.ArrayList<Integer>();
        var client = mock(com.agent.training.task.client.PracticeTrialClient.class);
        when(client.trial(org.mockito.ArgumentMatchers.any())).thenAnswer(invocation -> {
            assertThat(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            com.agent.training.task.dto.PracticeTrial.Request trial = invocation.getArgument(0);
            calls.add(trial.index());
            return new com.agent.training.task.dto.PracticeTrial.Answer(new ObjectMapper().createObjectNode()
                    .put("name", trial.config().cases().get(trial.index()).name()).put("status", "PASSED"), List.of());
        });
        var worker = new PracticeJobRunner(jobs, mock(PracticeAiService.class), client, corpus);
        worker.runNext();
        worker.runNext();
        assertThat(jobs.detail(author, id).job().completed()).isEqualTo(1);
        var claim = jobs.claim();
        assertThat(claim).isNotNull();
        assertThat(jobs.claim()).isNull();
        jdbc.update("UPDATE practice_authoring_job SET lease_until=clock_timestamp()-interval '1 second' WHERE id=?", id);
        assertThat(jobs.claim()).isNull();
        assertThat(jobs.detail(author, id).job().status()).isEqualTo("UNKNOWN");
        jobs.resume(author, id);
        jobs.stop(author, id);
        assertThat(jobs.detail(author, id).job().status()).isEqualTo("CANCELLED");
        jobs.resume(author, id);
        var restarted = new PracticeJobRunner(jobs(), mock(PracticeAiService.class), client, corpus);
        for (int i = 0; i < 15 && restarted.runNext(); i++) { /* 逐例领取 */ }
        var done = jobs.detail(author, id).job();
        assertThat(done.status()).isEqualTo("PASSED");
        assertThat(calls).containsExactlyElementsOf(java.util.stream.IntStream.range(0, done.total()).boxed().toList());
        assertThat(count()).isZero();
        assertThat(publish(task).getPublishedVersionId()).isNotNull();
    }

    private TaskRepository create() {
        var task = new TaskRepository();
        task.setId(UUID.randomUUID());
        task.setDeleted(0);
        task.setName("初始教学要求");
        task.setWorkflowMode("workflow");
        task.setTemplateGraph("""
                {"graph":{"nodes":[{"id":"start","data":{"type":"start","variables":[]}}],"edges":[]}}
                """);
        task.setPublishStatus("PUBLISHED");
        var created = drafts.createTask(task);
        assertThat(created.getPublishStatus()).isEqualTo("DRAFT");
        return created;
    }

    private long count() { return jdbc.queryForObject("SELECT count(*) FROM task_publication", Long.class); }
    private void apply(String resource) throws Exception {
        jdbc.execute(new ClassPathResource(resource).getContentAsString(StandardCharsets.UTF_8));
    }
    private static PGSimpleDataSource dataSource() {
        var ds = new PGSimpleDataSource();
        ds.setURL(System.getenv("LAB_RUN_TEST_JDBC_URL"));
        ds.setUser("postgres");
        ds.setPassword(System.getenv("LAB_RUN_TEST_DB_PASSWORD"));
        return ds;
    }
    @Configuration
    @EnableTransactionManagement
    static class TxConfiguration {}
}
