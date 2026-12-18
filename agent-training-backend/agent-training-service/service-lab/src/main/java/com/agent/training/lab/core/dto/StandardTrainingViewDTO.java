package com.agent.training.lab.core.dto;

import com.agent.training.task.dto.TestCaseDTO;
import lombok.Data;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Data
public class StandardTrainingViewDTO {
    private UUID taskId;
    private String taskName;
    private String taskDescription;
    private String difficulty;

    private StandardStepProtocolDTO protocol;
    private StudentStandardStateDTO state;

    private Map<String, Object> taskGraphData;

    /** 发布任务指定的运行方式，普通工作流或多轮聊天。 */
    private String workflowMode;

    /** 建议测试用例（编排后测试用） */
    private List<TestCaseDTO> testCases;
}
