package com.agent.training.task.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * 任务建议测试用例（编排后测试用）.
 * question: 建议的测试问题；hint: 给学生的期望/提示（可选）.
 */
@Data
public class TestCaseDTO implements Serializable {
    private String question;
    private String hint;
}
