package com.agent.training.lab.common.progress.service.impl;

import com.agent.training.lab.common.progress.TaskProgressStatus;
import com.agent.training.lab.common.progress.entity.StudentTaskProgress;
import com.agent.training.lab.common.progress.mapper.StudentTaskProgressMapper;
import com.agent.training.lab.common.progress.service.StudentTaskProgressService;
import com.agent.training.task.client.TaskClient;
import com.agent.training.task.dto.TaskDTO;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
public class StudentTaskProgressServiceImpl extends ServiceImpl<StudentTaskProgressMapper, StudentTaskProgress>
        implements StudentTaskProgressService {

    @Autowired
    private TaskClient taskClient;
    @Autowired
    private ObjectMapper objectMapper;

    @Override
    public StudentTaskProgress getOrCreate(UUID userId, UUID taskId, TaskDTO task, String mode) {
        StudentTaskProgress progress = get(userId, taskId, mode);
        if (progress != null) {
            return progress;
        }
        if (task == null) {
            task = taskClient.getTaskById(taskId);
        }
        String initialGraphData = buildInitialGraphData(task);
        String protocolVersion = extractProtocolVersion(task);
        boolean hasStandardProtocol = task != null && task.getStandardStepProtocol() != null
                && (task.getStandardStepProtocol() instanceof Map ? !((Map<?, ?>) task.getStandardStepProtocol()).isEmpty() : true);

        StudentTaskProgress created = new StudentTaskProgress();
        created.setId(UUID.randomUUID());
        created.setUserId(userId);
        created.setTaskId(taskId);
        created.setMode(mode);
        created.setGraphData(initialGraphData);
        created.setCompletedSteps(writeJson(new ArrayList<>()));
        created.setName("学生工作流进度");
        created.setStatus(TaskProgressStatus.NOT_STARTED);
        created.setDeleted(0);
        if (hasStandardProtocol) {
            created.setCurrentStepIndex(0);
            created.setProtocolVersion(protocolVersion != null ? protocolVersion : "v1");
        }
        save(created);
        log.info("创建统一进度: id={}, userId={}, taskId={}, mode={}", created.getId(), userId, taskId, mode);
        return created;
    }

    @Override
    public StudentTaskProgress get(UUID userId, UUID taskId, String mode) {
        QueryWrapper<StudentTaskProgress> qw = new QueryWrapper<>();
        qw.eq("user_id", userId).eq("task_id", taskId).eq("mode", mode).eq("deleted", 0);
        return getOne(qw);
    }

    @Override
    public StudentTaskProgress getById(UUID id) {
        return super.getById(id);
    }

    @Override
    public List<StudentTaskProgress> list(UUID userId, UUID taskId, String mode) {
        QueryWrapper<StudentTaskProgress> qw = new QueryWrapper<>();
        qw.eq("deleted", 0);
        if (userId != null) qw.eq("user_id", userId);
        if (taskId != null) qw.eq("task_id", taskId);
        if (mode != null) qw.eq("mode", mode);
        return list(qw);
    }

    @Override
    public List<StudentTaskProgress> listByTaskIds(UUID userId, List<UUID> taskIds, String mode) {
        if (taskIds == null || taskIds.isEmpty()) {
            return List.of();
        }
        QueryWrapper<StudentTaskProgress> qw = new QueryWrapper<>();
        qw.eq("deleted", 0);
        if (userId != null) qw.eq("user_id", userId);
        qw.in("task_id", taskIds);
        if (mode != null) qw.eq("mode", mode);
        return list(qw);
    }

    @Override
    public void saveGraph(UUID progressId, String graphData) {
        lambdaUpdate()
                .eq(StudentTaskProgress::getId, progressId)
                .set(StudentTaskProgress::getGraphData, graphData)
                .update();
    }

    @Override
    public void saveGraph(StudentTaskProgress progress, String graphData) {
        if (progress != null) {
            progress.setGraphData(graphData);
            if (TaskProgressStatus.isNotStartedOrNull(progress.getStatus())) {
                progress.setStatus(TaskProgressStatus.IN_PROGRESS);
            }
            lambdaUpdate()
                    .eq(StudentTaskProgress::getId, progress.getId())
                    .set(StudentTaskProgress::getGraphData, progress.getGraphData())
                    .set(TaskProgressStatus.IN_PROGRESS.equals(progress.getStatus()),
                            StudentTaskProgress::getStatus, TaskProgressStatus.IN_PROGRESS)
                    .update();
        }
    }

    @Override
    public void updateProgress(StudentTaskProgress progress) {
        if (progress != null) updateById(progress);
    }

    @Override
    public void updateCompletedSteps(UUID progressId, String completedSteps) {
        lambdaUpdate()
                .eq(StudentTaskProgress::getId, progressId)
                .set(StudentTaskProgress::getCompletedSteps, completedSteps)
                .update();
    }

    @Override
    public void updateStepIndex(UUID progressId, int stepIndex, String protocolVersion) {
        lambdaUpdate()
                .eq(StudentTaskProgress::getId, progressId)
                .set(StudentTaskProgress::getCurrentStepIndex, stepIndex)
                .set(protocolVersion != null, StudentTaskProgress::getProtocolVersion, protocolVersion)
                .update();
    }

    @Override
    public void updateLastRunId(UUID progressId, String lastRunId) {
        lambdaUpdate()
                .eq(StudentTaskProgress::getId, progressId)
                .set(StudentTaskProgress::getLastRunId, lastRunId)
                .update();
    }

    @Override
    public void updateStatus(UUID progressId, String status) {
        lambdaUpdate()
                .eq(StudentTaskProgress::getId, progressId)
                .set(StudentTaskProgress::getStatus, status)
                .update();
    }

    @Override
    public void resetForStandard(UUID userId, UUID taskId, TaskDTO task, String mode) {
        StudentTaskProgress progress = get(userId, taskId, mode);
        if (progress == null) {
            return;
        }
        if (task == null) {
            task = taskClient.getTaskById(taskId);
        }
        String initialGraphData = buildInitialGraphData(task);
        String protocolVersion = extractProtocolVersion(task);
        lambdaUpdate()
                .eq(StudentTaskProgress::getId, progress.getId())
                .set(StudentTaskProgress::getGraphData, initialGraphData)
                .set(StudentTaskProgress::getCompletedSteps, writeJson(new ArrayList<>()))
                .set(StudentTaskProgress::getCurrentStepIndex, 0)
                .set(StudentTaskProgress::getProtocolVersion, protocolVersion != null ? protocolVersion : "v1")
                .set(StudentTaskProgress::getStatus, TaskProgressStatus.NOT_STARTED)
                .update();
    }

    @Override
    public boolean removeById(UUID progressId) {
        return super.removeById(progressId);
    }

    private String buildInitialGraphData(TaskDTO task) {
        if (task != null && task.getTemplateGraph() != null && !task.getTemplateGraph().isEmpty()) {
            try {
                return objectMapper.writeValueAsString(task.getTemplateGraph());
            } catch (Exception e) {
                log.warn("Failed to serialize template_graph as initial graph_data", e);
            }
        }
        try {
            Map<String, Object> emptyGraph = new HashMap<>();
            emptyGraph.put("nodes", new ArrayList<>());
            emptyGraph.put("edges", new ArrayList<>());
            return objectMapper.writeValueAsString(emptyGraph);
        } catch (Exception e) {
            log.warn("Failed to serialize empty graph", e);
            return "{}";
        }
    }

    @SuppressWarnings("unchecked")
    private String extractProtocolVersion(TaskDTO task) {
        if (task == null || task.getStandardStepProtocol() == null) {
            return null;
        }
        Object raw = task.getStandardStepProtocol();
        if (raw instanceof Map) {
            Object v = ((Map<String, Object>) raw).get("version");
            return v != null ? v.toString() : null;
        }
        try {
            JsonNode node = objectMapper.valueToTree(raw);
            return node.has("version") ? node.get("version").asText(null) : null;
        } catch (Exception e) {
            return null;
        }
    }

    private String writeJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            return "[]";
        }
    }

    /** 判断图数据是否为空（用于动态加载模板时是否覆盖返回） */
    public boolean isGraphEmpty(String graphData) {
        if (graphData == null || graphData.isEmpty()) return true;
        try {
            JsonNode node = objectMapper.readTree(graphData);
            if (node.isObject()) {
                if (node.isEmpty()) return true;
                if (node.has("nodes")) {
                    return node.get("nodes").isEmpty();
                }
            }
        } catch (Exception e) {
            return false;
        }
        return false;
    }
}
