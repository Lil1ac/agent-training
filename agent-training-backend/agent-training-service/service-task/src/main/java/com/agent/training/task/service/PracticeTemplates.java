package com.agent.training.task.service;

import com.agent.training.common.exception.BusinessException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.agent.training.task.service.TaskConfigImportService.require;

/** 教师显式选择后才产生任务草稿。模板没有数据库 ID 或模型绑定，查询目录不返回答案及判题规则。 */
@Service
@RequiredArgsConstructor
public class PracticeTemplates {
    private static final List<String> CODES = List.of("A1001", "A1002", "A1003", "A1004", "A1005", "A1006", "A1007", "A1008");
    // 进阶题依赖额外资源或更多模型轮次，目录和批量创建范围与基础八题分开。
    private static final List<String> EXTENSIONS = List.of("X2001", "X2002", "X2003", "X2004");
    private final ObjectMapper mapper;
    private final TaskConfigImportService imports;
    private final GenericGradingService grading;
    private final NamedParameterJdbcTemplate jdbc;

    public record Copy(String code) {}
    public record Create(String source, String provider, String model, String code, UUID datasetId) {
        public Create(String source, String provider, String model, String code) {
            this(source, provider, model, code, null);
        }
    }
    public record Example(String code, String name, String description, String difficulty, List<String> tags,
                          boolean needsModel, int samples, int total, String material) {}
    public record Draft(UUID id, String name, String difficulty, String code, String publishedCode, UUID versionId,
                        String status, int total, OffsetDateTime updatedAt) {}
    record Package(ObjectNode task, ObjectNode grading) {}

    public List<Example> catalog() {
        return catalog(CODES);
    }

    public List<Example> extensions() {
        return catalog(EXTENSIONS);
    }

    private List<Example> catalog(List<String> codes) {
        return codes.stream().map(code -> {
            var root = load(code, mapper);
            var task = root.path("task");
            var cases = root.at("/grading/cases");
            int samples = 0;
            for (var item : cases) if (item.hasNonNull("sample")) samples++;
            return new Example(code, task.path("name").asText(), task.path("description").asText(),
                    task.path("difficulty").asText(), List.of(mapper.convertValue(task.path("tags"), String[].class)),
                    !task.path("answerGraph").findValues("model").isEmpty(), samples, cases.size(), root.path("material").asText(null));
        }).toList();
    }

    public List<Draft> list() {
        // 若教师刚刚关闭题库模式，旧版仍在线，保留管理入口直至其下架或发布新版。
        return jdbc.query("""
                SELECT t.id, t.name, t.difficulty, t.generic_grading #>> '{practice,code}' AS code,
                       p.snapshot #>> '{practice,settings,code}' AS published_code, t.published_version_id,
                       t.publish_status, jsonb_array_length(t.generic_grading -> 'cases') AS count, t.updated_at
                FROM task_repository t
                LEFT JOIN task_publication p ON t.published_version_id=p.id AND t.id=p.task_id
                WHERE t.deleted=0 AND (t.generic_grading #>> '{practice,code}' IS NOT NULL
                       OR t.publish_status='PUBLISHED' AND p.snapshot #>> '{practice,settings,code}' IS NOT NULL)
                ORDER BY t.updated_at DESC, t.id
                """, Map.of(), (row, index) -> new Draft(row.getObject("id", UUID.class), row.getString("name"),
                row.getString("difficulty"), row.getString("code"), row.getString("published_code"),
                row.getObject("published_version_id", UUID.class), row.getString("publish_status"),
                row.getInt("count"), row.getObject("updated_at", OffsetDateTime.class)));
    }

    @Transactional
    public UUID create(Create request, UUID teacherId) {
        return savePackage(materialize(request), teacherId);
    }

    /** 模板、AI 共用同一个事务，判题配置或任一画布校验失败时不留半份草稿。 */
    @Transactional
    public UUID savePackage(Package source, UUID teacherId) {
        var task = imports.create(source.task(), teacherId);
        grading.saveDraft(task.getId(), source.grading());
        return task.getId();
    }

    public UUID copy(UUID source, String code, UUID teacher) {
        GenericGradingDraft.validateCode(code);
        // 共用教师任务库，复制上一次保存的草稿。单条语句读取同一时刻的两张图与规则，
        // 新题不继承旧发布版本、教学进度、提交记录、运行监控人或其他判题模式。
        var ids = jdbc.query("""
                INSERT INTO task_repository
                    (name, description, template_graph, reference_graph, task_type, difficulty, tags,
                     standard_step_protocol, workflow_mode, test_cases, generic_grading, runtime_monitor_teacher_id,
                     publish_status)
                SELECT left(t.name, 250) || '（副本）', t.description, t.template_graph, t.reference_graph,
                       t.task_type, t.difficulty, t.tags, t.standard_step_protocol, t.workflow_mode, t.test_cases,
                       jsonb_set(t.generic_grading, '{practice,code}', to_jsonb(CAST(:code AS text)), false),
                       :teacher, 'DRAFT'
                  FROM task_repository t
                 WHERE t.id=:source AND t.deleted=0
                   AND upper(t.generic_grading #>> '{practice,code}')<>upper(:code)
                RETURNING id
                """, Map.of("source", source, "code", code, "teacher", teacher),
                (row, i) -> row.getObject("id", UUID.class));
        require(!ids.isEmpty(), "请检查原题是否仍在题库，并为副本使用不同的题号");
        return ids.get(0);
    }

    Package materialize(Create request) {
        return materialize(request, mapper);
    }

    // AI 出题复用经过发布测试的容器骨架。每次从只读资源重新解析，避免跨题共享可变图。
    static Package materialize(Create request, ObjectMapper mapper) {
        require(request != null && request.source() != null &&
                (CODES.contains(request.source()) || EXTENSIONS.contains(request.source()) || "blank".equals(request.source())), "请选择有效的题目模板");
        var root = load(request.source(), mapper);
        ObjectNode task = (ObjectNode) root.get("task");
        ObjectNode tests = (ObjectNode) root.get("grading");
        if (root.hasNonNull("material")) {
            require(request.datasetId() != null, "请选择已完成索引的共享知识库");
            // 图内禁止导入资源 ID。试评和发布复用现有的共享资料绑定与版本校验。
            tests.put("datasetId", request.datasetId().toString());
        } else {
            require(request.datasetId() == null, "这道题不使用共享知识库");
        }
        if (request.code() != null && !request.code().isBlank()) {
            ((ObjectNode) tests.get("practice")).put("code", request.code().strip());
        }
        for (var model : task.path("answerGraph").findValues("model")) {
            require(request.provider() != null && !request.provider().isBlank() && request.provider().length() <= 128
                    && request.model() != null && !request.model().isBlank() && request.model().length() <= 255,
                    "这道题需要选择平台提供的对话模型");
            ((ObjectNode) model).put("provider", request.provider().strip()).put("name", request.model().strip());
        }
        // 学生图与教师图独立。只在起始图上留下可练习的字段，随后走原任务包校验和发布校验。
        JsonNode starter = task.path("answerGraph").deepCopy();
        for (var node : starter.at("/graph/nodes")) {
            var patch = root.path("starter").get(node.path("id").asText());
            if (patch != null) ((ObjectNode) node.get("data")).setAll((ObjectNode) patch);
        }
        task.set("templateGraph", starter);
        return new Package(task, tests);
    }

    private static JsonNode load(String code, ObjectMapper mapper) {
        try (var stream = new ClassPathResource("practice/" + code + ".json").getInputStream()) {
            return mapper.readTree(stream);
        } catch (IOException exception) {
            throw new BusinessException("practice_template_unavailable", "题目模板读取失败，请联系管理员");
        }
    }
}
