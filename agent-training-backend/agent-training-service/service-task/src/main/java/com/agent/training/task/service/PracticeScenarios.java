package com.agent.training.task.service;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.workflow.plan.PracticeScenario;
import com.agent.training.common.workflow.plan.PracticeScenario.Row;
import com.agent.training.task.dto.GenericGradingConfig.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.agent.training.task.service.TaskConfigImportService.*;

/** 从教师填写或 AI 生成的数据构造环境与答案，保存和单例试评走同一校验。 */
public final class PracticeScenarios {
    private PracticeScenarios() {}

    static final String ANSWER_ID = "scenario-answer";

    /** 扩充发生在出题阶段，所有变体随草稿、发布版本冻结，提交时绝不重新抽样。 */
    public static List<Case> generate(JsonNode item) {
        fields(item, Set.of("mode", "name", "input", "public", "scenario", "variants", "action"), "环境用例");
        require("environment".equals(item.path("mode").asText()) && item.path("public").isBoolean()
                && (!item.has("variants") || item.path("variants").isBoolean()), "请指定样例可见性和生成方式");
        var scene = read(item.path("scenario"));
        String input = requiredText(item.path("input"), "问题", 4000);
        String name = requiredText(item.path("name"), "样例名称", 72);
        String action = optionalText(item.path("action"), "行为要求", 80, null);
        var tests = new ArrayList<Case>();
        add(tests, scene, name, input, item.path("public").booleanValue(), action);
        if (!item.path("variants").asBoolean()) return List.copyOf(tests);
        Row row = scene.selected();
        require(row != null, "自动变体需要在数据表中找到查询目标");
        var other = scene.rows().stream().filter(r -> !r.key().equals(row.key())).findFirst().orElse(null);
        switch (scene.kind()) {
            case "stock" -> {
                replace(tests, scene, name + "·数量变化", input, action,
                        new Row(row.key(), "7".equals(row.value()) ? "3" : "7", row.place(), null));
                replace(tests, scene, name + "·库存边界", input, action,
                        new Row(row.key(), "0".equals(row.value()) ? "1" : "0", row.place(), null));
            }
            case "travel" -> {
                replace(tests, scene, name + "·时间变化", input, action,
                        new Row(row.key(), row.value(), row.place(), "10:30".equals(row.time()) ? "08:15" : "10:30"));
                String venue = "新展馆";
                var venues = scene.rows().stream().map(Row::place).toList();
                while (venues.contains(venue)) venue += "甲";
                replace(tests, scene, name + "·推荐变化", input, action,
                        new Row(row.key(), "晴".equals(row.value()) ? "小雨" : "晴", venue, "09:15"));
            }
            case "room" -> replace(tests, scene, name + "·时段变化", input, action,
                    new Row(row.key(), "空闲".equals(row.value()) ? "已预约" : "空闲", null, null));
            case "order" -> replace(tests, scene, name + "·发货变化", input, action,
                    new Row(row.key(), "待发货".equals(row.value()) ? "已发货" : "待发货", null, null));
            case "lookup" -> replace(tests, scene, name + "·数据更新", input, action,
                    new Row(row.key(), other != null && !other.value().equals(row.value()) ? other.value()
                            : "新值".equals(row.value()) ? "更新" : "新值", null, null));
        }
        // 换查询对象可区分“固定工具参数”和“按用户输入查询”。没有第二行时补一个未收录目标。
        String next = other == null ? "未登记编号" : other.key();
        if (other == null && next.contains(row.key())) next = "X404";
        add(tests, new PracticeScenario(scene.kind(), next, scene.rows(), scene.format(), scene.evidence()),
                name + "·切换目标", input.replace(row.key(), next), false, action);
        return List.copyOf(tests);
    }

    private static void replace(List<Case> tests, PracticeScenario original, String name, String input, String action, Row change) {
        var rows = original.rows().stream().map(row -> row.key().equals(change.key()) ? change : row).toList();
        add(tests, new PracticeScenario(original.kind(), original.target(), rows, original.format(), original.evidence()),
                name, input, false, action);
    }

    private static void add(List<Case> tests, PracticeScenario scene, String name, String input, boolean visible, String action) {
        require(input.length() <= 4000, "变体问题过长");
        require(scene.identifiesTarget(input), "问题需要包含完整且唯一的查询目标");
        tests.add(new Case(name, Map.of("question", input), List.of(answer(scene)),
                visible ? scene.expected() : null, null, action, null, scene));
    }

    static PracticeScenario read(JsonNode data) {
        fields(data, Set.of("kind", "target", "rows", "format", "evidence"), "模拟环境");
        require(data.path("rows").isArray() && data.path("rows").size() <= 24, "每个环境最多 24 行");
        require(!data.has("evidence") || data.get("evidence").isBoolean(), "请确认是否核验工具证据");
        TaskConfigGraph.rejectSensitiveData(data);
        var rows = new ArrayList<Row>();
        for (JsonNode raw : data.path("rows")) {
            fields(raw, Set.of("key", "value", "place", "time"), "数据行");
            rows.add(new Row(requiredText(raw.path("key"), "名称", 100), requiredText(raw.path("value"), "值", 300),
                    optionalText(raw.path("place"), "地点", 80, null), optionalText(raw.path("time"), "时间", 5, null)));
        }
        try {
            return new PracticeScenario(data.path("kind").textValue(), data.path("target").textValue(), rows,
                    optionalText(data.path("format"), "格式", 10, null), data.path("evidence").asBoolean());
        } catch (IllegalArgumentException invalid) {
            throw new BusinessException("bad_request", invalid.getMessage());
        }
    }

    record Identity(Map<String,String> inputs, String kind, Set<Row> rows) {}
    static Identity identity(Case item) {
        var scene = item.scenario();
        return new Identity(item.inputs(), scene == null ? null : scene.kind(), scene == null ? Set.of() : Set.copyOf(scene.rows()));
    }

    static Check answer(PracticeScenario scenario) {
        return new Check(ANSWER_ID, "环境推导答案", CheckType.EQUALS, "answer", null, OutputFormat.TEXT,
                null, TextNode.valueOf(scenario.expected()), null, null, null, null, null);
    }
}
