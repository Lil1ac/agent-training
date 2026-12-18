package com.agent.training.lab.core.evaluation;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.workflow.plan.WorkflowCompiler;
import com.agent.training.task.client.TaskClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** 题库私人草稿不创建进度、不触发运行。修订号仅由数据库推进。 */
@Service
@RequiredArgsConstructor
public class PracticeWorkspace {
    private final JdbcTemplate jdbc;
    private final TaskClient tasks;
    private final ObjectMapper json;

    public record Edit(UUID versionId, long revision, JsonNode graph, String note) {}
    public record Revision(long revision) {}
    public record Toggle(boolean active, long revision) {}
    public record Star(UUID taskId, boolean active, long revision) {}

    public Edit read(UUID user, UUID task, UUID version, String source) {
        requireDraft(task, version, source);
        var rows = jdbc.query("""
                SELECT revision, graph, note FROM lab_practice_draft
                 WHERE user_id=? AND task_id=? AND version_id=? AND source=?
                """, (rs, i) -> {
            try {
                return new Edit(version, rs.getLong(1), json.readTree(rs.getString(2)), rs.getString(3));
            } catch (java.io.IOException invalid) {
                throw new BusinessException(500, "草稿无法读取，请保留本机副本");
            }
        }, user, task, version, source);
        return rows.isEmpty() ? new Edit(version, 0, null, "") : rows.get(0);
    }

    public Revision save(UUID user, UUID task, String source, Edit edit) {
        requireDraft(task, edit.versionId(), source);
        var graph = edit.graph();
        if (edit.revision() < 0 || edit.note() == null || edit.note().length() > 20_000
                || graph == null || !graph.isObject() || graph.has("graph") || !graph.path("nodes").isArray()
                || !graph.path("edges").isArray() || !"training.flow/1".equals(graph.path("flowVersion").asText()))
            throw new BusinessException(400, "请检查草稿格式或笔记长度");
        String snapshot = graph.toString();
        if (snapshot.length() > 1_000_000) throw new BusinessException(400, "草稿过大，请精简示例和节点内容");
        try {
            // 草稿允许尚未连线和必填项不完整，不把未完成的图按可运行图强制编译。
            WorkflowCompiler.validateTemplate(graph);
        } catch (IllegalArgumentException invalid) {
            throw new BusinessException(400, invalid.getMessage());
        }
        int count = edit.revision() == 0 ? jdbc.update("""
                INSERT INTO lab_practice_draft(user_id,task_id,version_id,source,revision,graph,note)
                VALUES (?,?,?,?,1,CAST(? AS jsonb),?) ON CONFLICT DO NOTHING
                """, user, task, edit.versionId(), source, snapshot, edit.note()) : jdbc.update("""
                UPDATE lab_practice_draft SET graph=CAST(? AS jsonb), note=?, revision=revision+1, updated_at=now()
                 WHERE user_id=? AND task_id=? AND version_id=? AND source=? AND revision=?
                """, snapshot, edit.note(), user, task, edit.versionId(), source, edit.revision());
        if (count != 1) throw new BusinessException("draft_conflict", "其他页面已保存此草稿，请先选择保留哪一份");
        return new Revision(edit.revision()+1);
    }

    private void requireDraft(UUID taskId, UUID version, String source) {
        if (version == null || source == null || !Set.of("blank", "starter", "solution").contains(source))
            throw new BusinessException(400, "请选择题目版本和画布起点");
        if (!version.equals(publishedVersion(taskId))) throw new BusinessException(409, "题目已更新，请查看新版本");
    }

    private UUID publishedVersion(UUID taskId) {
        var dto = tasks.getTaskById(taskId);
        if (dto == null || !taskId.equals(dto.getId()) || dto.getPractice() == null || !"PUBLISHED".equals(dto.getPublishStatus()))
            throw new BusinessException(404, "题目不存在或已下架");
        return dto.getPublishedVersionId();
    }

    public List<Star> favorites(UUID user) {
        return jdbc.query("SELECT task_id, active, revision FROM lab_practice_favorite WHERE user_id=?",
                (rs, i) -> new Star(rs.getObject(1, UUID.class), rs.getBoolean(2), rs.getLong(3)), user);
    }

    public Star star(UUID user, UUID taskId, Toggle change) {
        if (change.active()) publishedVersion(taskId);
        int count = change.revision() == 0 ? jdbc.update("""
                INSERT INTO lab_practice_favorite(user_id,task_id,active,revision)
                VALUES (?,?,?,1) ON CONFLICT DO NOTHING
                """, user, taskId, change.active()) : jdbc.update("""
                UPDATE lab_practice_favorite SET active=?,revision=revision+1
                 WHERE user_id=? AND task_id=? AND revision=?
                """, change.active(), user, taskId, change.revision());
        if (count != 1) throw new BusinessException("star_conflict", "收藏已在其他页面更新");
        return new Star(taskId, change.active(), change.revision()+1);
    }
}
