package com.agent.training.task.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * 任务建议测试用例（编排后测试用）.
 * question: 一组建议输入，key 为变量名，value 为建议值（Map）；
 *           兼容旧格式时也可为字符串（变量名）。
 * hint: 与该组输入对应的预期输出/参考答案（可选）.
 */
@Data
public class TestCaseDTO implements Serializable {
    /** 变量名 -> 建议输入值 的 Map，或旧格式下的单个变量名字符串 */
    private Object question;
    private String hint;
}
