package com.agent.training.task.converter;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.task.dto.TestCaseDTO;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** 只转换 JSON 字段；坏数据直接失败，不能以残缺教学内容发布成功。 */
public final class TaskJsonMapping {
    private static final ObjectMapper JSON = new ObjectMapper();
    private TaskJsonMapping() {}
    public static Map<String, Object> map(String value) { return read(value, new TypeReference<>() {}); }
    public static Object object(String value) { return read(value, new TypeReference<Object>() {}); }
    public static List<TestCaseDTO> testCases(String value) { return read(value, new TypeReference<>() {}); }
    private static <T> T read(String value, TypeReference<T> type) {
        if (value == null || value.isBlank()) return null;
        try { return JSON.readValue(value, type); }
        catch (Exception error) { throw new BusinessException("bad_task_json", "任务 JSON 配置不正确"); }
    }
    public static String json(Object value) {
        if (value == null) return null;
        try { return JSON.writeValueAsString(value); }
        catch (Exception error) { throw new BusinessException("bad_task_json", "任务 JSON 配置不正确"); }
    }
    public static List<String> tags(String value) {
        return value == null ? List.of() : Arrays.stream(value.split(",")).map(String::trim)
                .filter(tag -> !tag.isEmpty()).toList();
    }
    public static String tagsJson(List<String> tags) {
        return tags == null ? null : String.join(",", tags.stream().map(String::trim).filter(tag -> !tag.isEmpty()).toList());
    }
}
