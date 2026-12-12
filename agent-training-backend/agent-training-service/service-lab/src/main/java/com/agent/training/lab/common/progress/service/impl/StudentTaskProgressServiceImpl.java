package com.agent.training.lab.common.progress.service.impl;

import com.agent.training.common.exception.BusinessException;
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
import com.agent.training.lab.exam.ExamWorkspace;
import java.util.UUID;

@Slf4j
@Service
public class StudentTaskProgressServiceImpl extends ServiceImpl<StudentTaskProgressMapper, StudentTaskProgress>
        implements StudentTaskProgressService {

    @Autowired
    private TaskClient taskClient;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private com.agent.training.lab.common.step.StandardStepProtocolReader protocolReader;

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
        String protocolVersion = protocolReader.read(task, taskId).getVersion();

        StudentTaskProgress created = new StudentTaskProgress();
        created.setId(UUID.randomUUID());
        created.setUserId(userId);
        created.setTaskId(taskId);
        created.setMode(mode);
        created.setExamId(ExamWorkspace.id());
        created.setGraphData(initialGraphData);
        created.setCompletedSteps(writeJson(new ArrayList<>()));
        created.setName("学生工作流进度");
        created.setStatus(TaskProgressStatus.NOT_STARTED);
        created.setDeleted(0);
        created.setCurrentStepIndex(0);
        created.setProtocolVersion(protocolVersion);
        created.setTaskVersionId(task == null ? null : task.getPublishedVersionId());
        if (baseMapper.insertIfAbsent(created) == 0) {
            return get(userId, taskId, mode);
        }
        log.info("创建统一进度: id={}, userId={}, taskId={}, mode={}", created.getId(), userId, taskId, mode);
        return created;
    }

    @Override
    public StudentTaskProgress get(UUID userId, UUID taskId, String mode) {
        return getOne(progressQuery(userId, taskId, mode));
    }

    @Override
    public StudentTaskProgress getForUpdate(UUID userId, UUID taskId, String mode) {
        return getOne(progressQuery(userId, taskId, mode).last("FOR UPDATE"));
    }

    private QueryWrapper<StudentTaskProgress> progressQuery(UUID userId, UUID taskId, String mode) {
        QueryWrapper<StudentTaskProgress> qw = new QueryWrapper<>();
        UUID examId = ExamWorkspace.id();
        if (examId == null) qw.isNull("exam_id"); else qw.eq("exam_id", examId);
        qw.eq("user_id", userId).eq("task_id", taskId).eq("mode", mode).eq("deleted", 0);
        return qw;
    }

    @Override
    public StudentTaskProgress getById(UUID id) {
        return super.getById(id);
    }

    @Override
    public List<StudentTaskProgress> list(UUID userId, UUID taskId, String mode) {
        QueryWrapper<StudentTaskProgress> qw = new QueryWrapper<>();
        qw.eq("deleted", 0).isNull("exam_id");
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
        qw.eq("deleted", 0).isNull("exam_id");
        if (userId != null) qw.eq("user_id", userId);
        qw.in("task_id", taskIds);
        if (mode != null) qw.eq("mode", mode);
        return list(qw);
    }

    @Override
    public void saveGraph(UUID progressId, String graphData) {
        baseMapper.updateGraphData(progressId, graphData);
    }

    @Override
    public void saveGraph(StudentTaskProgress progress, String graphData) {
        if (progress != null) {
            baseMapper.saveActiveGraph(progress.getId(), graphData);
        }
    }

    @Override
    public void updateCompletedSteps(UUID progressId, String completedSteps) {
        baseMapper.updateCompletedSteps(progressId, completedSteps);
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
    public void markSubmitted(StudentTaskProgress progress, UUID runId) {
        if (baseMapper.markSubmitted(progress.getId(), progress.getGraphRevision(), runId) == 0) {
            throw new BusinessException("progress_changed", "演练进度已变化，请刷新后提交");
        }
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
        String protocolVersion = protocolReader.read(task, taskId).getVersion();
        baseMapper.resetForStandard(progress.getId(), initialGraphData, writeJson(new ArrayList<>()),
                0, protocolVersion, TaskProgressStatus.NOT_STARTED, task == null ? null : task.getPublishedVersionId());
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
