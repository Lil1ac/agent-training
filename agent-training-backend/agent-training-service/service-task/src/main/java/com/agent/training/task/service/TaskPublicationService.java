package com.agent.training.task.service;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.workflow.plan.WorkflowCompiler;
import com.agent.training.task.converter.TaskConverter;
import com.agent.training.task.dto.TaskDTO;
import com.agent.training.task.entity.TaskRepository;
import com.agent.training.task.mapper.TaskRepositoryMapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 任务发布的唯一入口：草稿、不可变快照和当前发布指针在 Task 内管理。 */
@Service
@RequiredArgsConstructor
public class TaskPublicationService {
    private final TaskRepositoryMapper tasks;
    private final TaskConverter converter;
    private final NamedParameterJdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final MeetingNotesGradingService grading;
    private final KnowledgeQaGradingService knowledgeGrading;
    private final GenericGradingService genericGrading;
    private final ApplicationEventPublisher events;

    @Transactional
    public TaskRepository publish(UUID taskId, KnowledgeQaGradingService.Prepared preparedKnowledgeGrading,
                                  GenericGradingService.Prepared preparedGenericGrading) {
        // 与草稿更新、下架竞争同一任务行，快照和发布指针必须原子提交。
        TaskRepository task = tasks.selectOne(new QueryWrapper<TaskRepository>().eq("id", taskId).last("FOR UPDATE"));
        if (task == null) throw new BusinessException("task_not_found", "任务不存在");
        TaskDTO draft = converter.toDTO(task);
        JsonNode template = mapper.valueToTree(draft.getTemplateGraph());
        JsonNode graph = graph(template);
        if (!graph.path("nodes").isArray() || graph.path("nodes").isEmpty() || !graph.path("edges").isArray()) {
            throw new BusinessException("bad_request", "模板必须包含有效的 graph.nodes 和 graph.edges");
        }
        var meetingDraft = grading.getDraft(taskId);
        var knowledgeDraft = knowledgeGrading.getDraft(taskId);
        var genericDraft = genericGrading.getDraft(taskId);
        boolean chat = "chat".equals(draft.getWorkflowMode());
        if (!chat && !"workflow".equals(draft.getWorkflowMode())) {
            throw new BusinessException("bad_request", "该工作流模式不受支持");
        }
        if (chat && (meetingDraft.enabled() || knowledgeDraft.enabled() || genericDraft.enabled())) {
            throw new BusinessException("bad_request", "隐藏用例只支持普通工作流，请关闭对话任务判题");
        }
        try {
            WorkflowCompiler.validateTemplate(chat ? WorkflowCompiler.chatGraph(template) : template);
        } catch (IllegalArgumentException invalid) {
            throw new BusinessException("bad_request", invalid.getMessage());
        }
        if (List.of(meetingDraft.enabled(), knowledgeDraft.enabled(), genericDraft.enabled()).stream()
                .filter(Boolean::booleanValue).count() > 1) {
            throw new BusinessException(409, "每个任务版本只能启用一种判题，请先关闭其他判题配置");
        }
        var gradingConfig = grading.forPublication(draft, meetingDraft);
        var knowledgeConfig = knowledgeGrading.forPublication(draft, knowledgeDraft, preparedKnowledgeGrading);
        var genericConfig = genericGrading.forPublication(draft, genericDraft, preparedGenericGrading);
        // 公开样例单独投影，隐藏用例与该版本在同一事务冻结。
        if (gradingConfig.enabled()) draft.setMeetingNotesGradingEnabled(true);
        if (knowledgeConfig.enabled()) draft.setKnowledgeQaGradingEnabled(true);
        if (genericConfig.enabled()) draft.setGenericGradingEnabled(true);
        draft.setPractice(com.agent.training.task.dto.PracticeProblem.from(genericConfig));
        if (draft.getPractice() != null) {
            requireAvailableCode(taskId, draft.getPractice().settings().code());
            // 仍持有任务行锁，核对与即将冻结的参考图和每一条用例一一对应的试评。
            PracticeTrials.requirePassed(jdbc, mapper, taskId, mapper.valueToTree(draft.getReferenceGraph()), genericConfig);
        }
        TaskDTO previous = task.getPublishedVersionId() == null ? null : getVersion(taskId, task.getPublishedVersionId());
        // 无内容变更的重复发布沿用原版本，不让学生无故丢失有效进度。
        if (previous != null && content(previous).equals(content(draft))
                && grading.getVersion(taskId, task.getPublishedVersionId()).equals(gradingConfig)
                && knowledgeGrading.getVersion(taskId, task.getPublishedVersionId()).equals(knowledgeConfig)
                && genericGrading.getVersion(taskId, task.getPublishedVersionId()).equals(genericConfig)) {
            jdbc.update("UPDATE task_repository SET publish_status='PUBLISHED', updated_at=CURRENT_TIMESTAMP WHERE id=:id",
                    Map.of("id", taskId));
            events.publishEvent(new StudentSnapshotCache.Published(previous));
        } else {
            UUID versionId = UUID.randomUUID();
            OffsetDateTime publishedAt = OffsetDateTime.now();
            draft.setPublishedVersionId(versionId);
            draft.setPublishedAt(publishedAt);
            draft.setPublishStatus("PUBLISHED");
            jdbc.update("""
                    INSERT INTO task_publication(id,task_id,snapshot,meeting_notes_grading,knowledge_qa_grading,generic_grading,published_at)
                    VALUES (:id,:taskId,CAST(:snapshot AS jsonb),CAST(:grading AS jsonb),CAST(:knowledge AS jsonb),
                            CAST(:generic AS jsonb),:publishedAt)
                    """, Map.of("id", versionId, "taskId", taskId, "snapshot", serialize(draft),
                    "grading", grading.serialize(gradingConfig), "knowledge", knowledgeGrading.serialize(knowledgeConfig),
                    "generic", genericGrading.serialize(genericConfig), "publishedAt", publishedAt));
            jdbc.update("""
                    UPDATE task_repository SET publish_status='PUBLISHED', published_version_id=:versionId,
                        published_at=:publishedAt, updated_at=CURRENT_TIMESTAMP WHERE id=:id
                    """, Map.of("id", taskId, "versionId", versionId, "publishedAt", publishedAt));
            events.publishEvent(new StudentSnapshotCache.Published(draft));
        }
        return tasks.selectById(taskId);
    }

    @Transactional
    public TaskRepository unpublish(UUID taskId) {
        if (jdbc.update("""
                UPDATE task_repository SET publish_status='DRAFT',updated_at=CURRENT_TIMESTAMP
                WHERE id=:id AND deleted=0
                """, Map.of("id", taskId)) != 1) throw new BusinessException("task_not_found", "任务不存在");
        return tasks.selectById(taskId);
    }

    private void requireAvailableCode(UUID taskId, String code) {
        // 草稿可复制。同一题号并发发布时按题号串行，避免两个不同任务同时进入题库。
        var params = Map.of("id", taskId, "code", code.toUpperCase(java.util.Locale.ROOT));
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(:code, 73))", params,
                (org.springframework.jdbc.core.ResultSetExtractor<Void>) rows -> null);
        Boolean conflict = jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM task_repository t JOIN task_publication p
                    ON t.published_version_id=p.id AND p.task_id=t.id
                    WHERE t.deleted=0 AND t.publish_status='PUBLISHED' AND t.id<>:id
                    AND upper(p.snapshot #>> '{practice,settings,code}')=:code)
                """, params, Boolean.class);
        if (Boolean.TRUE.equals(conflict)) throw new BusinessException(409, "题号已被其他在架题目占用，请更换题号");
    }

    public List<UUID> practiceVersions() {
        return jdbc.query("""
                SELECT p.id FROM task_repository t
                JOIN task_publication p ON p.task_id=t.id AND p.id=t.published_version_id
                WHERE t.publish_status='PUBLISHED' AND t.deleted=0
                  AND p.snapshot #>> '{practice,settings,code}' IS NOT NULL
                """, Map.of(), (rs, row) -> rs.getObject(1, UUID.class));
    }

    public TaskDTO effective(TaskRepository task) {
        return effective(List.of(task), false).get(0);
    }

    /** 批量读取发布内容；草稿只供教师和内部授权判断使用，学生控制器先过滤可见性。 */
    public List<TaskDTO> effective(List<TaskRepository> rows, boolean summaryOnly) {
        var ids = rows.stream().filter(t -> "PUBLISHED".equals(t.getPublishStatus()))
                .map(TaskRepository::getPublishedVersionId).filter(java.util.Objects::nonNull).toList();
        Map<UUID, TaskDTO> snapshots = ids.isEmpty() ? Map.of() : jdbc.query("SELECT " +
                        (summaryOnly ? "snapshot - ARRAY['description','templateGraph','referenceGraph','testCases','standardStepProtocol']" : "snapshot") +
                        " AS snapshot FROM task_publication WHERE id IN (:ids)", Map.of("ids", ids),
                (row, index) -> deserialize(row.getString("snapshot"))).stream()
                .collect(Collectors.toMap(TaskDTO::getPublishedVersionId, Function.identity()));
        return rows.stream().map(task -> {
            if (!"PUBLISHED".equals(task.getPublishStatus())) return converter.toDTO(task);
            TaskDTO snapshot = task.getPublishedVersionId() == null ? null : snapshots.get(task.getPublishedVersionId());
            if (snapshot == null || !task.getId().equals(snapshot.getId())) {
                // 学生端不能读取可变草稿。
                throw new BusinessException("task_publication_missing", "任务发布版本缺失，请联系教师重新发布");
            }
            snapshot.setSortOrder(task.getSortOrder());
            return snapshot;
        }).toList();
    }

    /** 仅内部契约使用；下架或软删除不改写历史快照。 */
    public TaskDTO getVersion(UUID taskId, UUID versionId) {
        var results = jdbc.query("SELECT snapshot FROM task_publication WHERE task_id=:taskId AND id=:id",
                Map.of("taskId", taskId, "id", versionId), (row, index) -> deserialize(row.getString("snapshot")));
        if (results.isEmpty()) throw new BusinessException("task_version_not_found", "任务发布版本不存在");
        return results.get(0);
    }

    static JsonNode graph(JsonNode template) {
        return template.path("graph");
    }

    private JsonNode content(TaskDTO task) {
        ObjectNode value = mapper.valueToTree(task);
        value.remove(List.of("publishedVersionId", "publishStatus", "publishedAt", "createdAt", "updatedAt",
                "sortOrder"));
        return value;
    }

    private String serialize(TaskDTO task) {
        try { return mapper.writeValueAsString(task); }
        catch (Exception error) { throw new BusinessException("bad_task_json", "任务快照序列化失败"); }
    }

    private TaskDTO deserialize(String json) {
        try { return mapper.readValue(json, TaskDTO.class); }
        catch (Exception error) { throw new BusinessException("bad_task_snapshot", "任务发布快照不完整"); }
    }
}
