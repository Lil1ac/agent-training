package com.agent.training.lab.standard.dto;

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

    private Map<String, Object> parameters;
    private Map<String, Object> taskGraphData;

    /** Dify 应用模式：workflow / advanced-chat，用于前端区分聊天工作流与普通工作流 */
    private String difyAppMode;

    /** 建议测试用例（编排后测试用） */
    private List<TestCaseDTO> testCases;
}

