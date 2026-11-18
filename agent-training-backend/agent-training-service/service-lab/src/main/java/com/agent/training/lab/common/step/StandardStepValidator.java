package com.agent.training.lab.common.step;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.lab.common.progress.entity.StudentTaskProgress;
import com.agent.training.lab.common.progress.service.StudentTaskProgressService;
import com.agent.training.lab.core.dto.StandardStepProtocolDTO;
import com.agent.training.lab.core.dto.StepValidationResultDTO;
import com.agent.training.task.dto.TaskDTO;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 步骤校验门面：仅当任务配置 standard_step_protocol 时使用。
 * 校验当前步骤、完成当前步骤、判断是否允许执行。
 */
@Component
@RequiredArgsConstructor
public class StandardStepValidator {

    private final StandardStepValidatorEngine engine = new StandardStepValidatorEngine();
    private final StudentTaskProgressService progressService;
    private final ObjectMapper objectMapper;
    private final StandardStepProtocolReader protocolReader;

    public StandardStepProtocolDTO parseProtocol(TaskDTO task, UUID taskId) {
        return protocolReader.read(task, taskId);
    }

    public boolean isProtocolCurrent(StudentTaskProgress progress, TaskDTO task) {
        return progress != null && java.util.Objects.equals(progress.getTaskVersionId(), task.getPublishedVersionId()) && parseProtocol(task, progress.getTaskId()).getVersion()
                .equals(progress.getProtocolVersion());
    }

    public void requireCurrentProtocol(StudentTaskProgress progress, TaskDTO task) {
        if (!isProtocolCurrent(progress, task)) {
            throw new BusinessException("protocol_changed", "教学步骤已更新，请先重置演练进度后再继续；原有运行记录仍可查看");
        }
    }

    public StandardStepProtocolDTO.StepDTO getCurrentStep(StandardStepProtocolDTO protocol, Integer index) {
        if (protocol == null || protocol.getSteps() == null) return null;
        int i = index != null ? index : 0;
        if (i < 0 || i >= protocol.getSteps().size()) return null;
        return protocol.getSteps().get(i);
    }

    /** 校验当前步骤，返回校验结果（不写库）。 */
    public StepValidationResultDTO validateCurrentStep(StudentTaskProgress progress, TaskDTO task) {
        requireCurrentProtocol(progress, task);
        StandardStepProtocolDTO protocol = parseProtocol(task, progress.getTaskId());
        StandardStepProtocolDTO.StepDTO step = getCurrentStep(protocol, progress.getCurrentStepIndex());
        Map<String, Object> graphData = readMap(progress.getGraphData());
        return engine.validate(step, graphData);
    }

    /** 完成当前步骤：校验通过后更新 completed_steps、current_step_index。 */
    public void completeCurrentStep(StudentTaskProgress progress, TaskDTO task, StandardStepProtocolDTO.StepDTO step) {
        requireCurrentProtocol(progress, task);
        if (step == null) return;
        List<String> completed = readStringList(progress.getCompletedSteps());
        if (step != null && step.getStepId() != null && !completed.contains(step.getStepId())) {
            completed.add(step.getStepId());
        }
        int nextIndex = (progress.getCurrentStepIndex() != null ? progress.getCurrentStepIndex() : 0) + 1;
        String completedJson = writeJson(completed);
        progressService.updateCompletedSteps(progress.getId(), completedJson);
        progressService.updateStepIndex(progress.getId(), nextIndex, protocolVersion(task));
    }

    /** 是否允许执行：协议为空或全部步骤已完成。 */
    public boolean canRun(StudentTaskProgress progress, TaskDTO task) {
        requireCurrentProtocol(progress, task);
        StandardStepProtocolDTO protocol = parseProtocol(task, progress.getTaskId());
        if (protocol == null || protocol.getSteps() == null || protocol.getSteps().isEmpty()) return true;
        int total = protocol.getSteps().size();
        int current = progress.getCurrentStepIndex() != null ? progress.getCurrentStepIndex() : 0;
        if (current < total) return false;
        List<String> completed = readStringList(progress.getCompletedSteps());
        long completedCount = protocol.getSteps().stream()
                .filter(s -> s != null && s.getStepId() != null && completed.contains(s.getStepId()))
                .count();
        return completedCount >= total;
    }

    private String protocolVersion(TaskDTO task) {
        StandardStepProtocolDTO p = parseProtocol(task, null);
        return p != null ? p.getVersion() : null;
    }

    private Map<String, Object> readMap(String json) {
        if (json == null || json.isBlank()) return Collections.emptyMap();
        try {
            return objectMapper.readValue(json, Map.class);
        } catch (Exception e) {
            return Collections.emptyMap();
        }
    }

    private List<String> readStringList(String json) {
        if (json == null || json.isBlank()) return new ArrayList<>();
        try {
            List<?> list = objectMapper.readValue(json, List.class);
            if (list == null) return new ArrayList<>();
            List<String> out = new ArrayList<>();
            for (Object o : list) {
                if (o != null) out.add(o.toString());
            }
            return out;
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    private String writeJson(Object o) {
        try {
            return objectMapper.writeValueAsString(o != null ? o : Collections.emptyList());
        } catch (Exception e) {
            return "[]";
        }
    }
}
