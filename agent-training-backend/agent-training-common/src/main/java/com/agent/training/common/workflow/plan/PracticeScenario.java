package com.agent.training.common.workflow.plan;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static com.agent.training.common.workflow.plan.WorkflowCompiler.require;

/** 一份私有的教学数据快照。题目作者只给初始数据和目标，预期结果不依赖模型的参考回答。 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PracticeScenario(String kind, String target, List<Row> rows, String format, boolean evidence) {
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Row(String key, String value, String place, String time) {}

    public PracticeScenario {
        require(kind != null && Set.of("stock", "lookup", "travel", "room", "order").contains(kind), "未知的模拟工具环境");
        require(valid(target, 100) && rows != null && !rows.isEmpty() && rows.size() <= 24, "请检查查询目标与环境数据行数");
        require(format == null || "stock".equals(kind) && "count".equals(format), "不支持此环境输出格式");
        var keys = new HashSet<String>();
        var venues = new HashSet<String>();
        for (var row : rows) {
            require(row != null && valid(row.key(), 100) && keys.add(row.key()) && valid(row.value(), 300),
                    "模拟数据名称须唯一，值不能为空");
            if ("travel".equals(kind)) {
                require(valid(row.place(), 80) && venues.add(row.place()) && row.time() != null
                        && row.time().matches("([01][0-9]|2[0-3]):[0-5][0-9]"), "场馆名须唯一，时间应为 HH:mm");
                continue;
            }
            require(row.time() == null, "此环境不需要时间");
            if ("stock".equals(kind)) {
                require(row.value().matches("0|[1-9][0-9]{0,5}") && valid(row.place(), 80), "请填写可借数量和楼层");
            } else {
                require(row.place() == null, "此环境不需要地点");
                if ("room".equals(kind)) require(Set.of("空闲", "已预约").contains(row.value()), "会议室状态无效");
                if ("order".equals(kind)) require(Set.of("待发货", "已发货", "已取消").contains(row.value()), "订单状态无效");
            }
        }
        rows = List.copyOf(rows);
    }

    private static boolean valid(String text, int limit) {
        return text != null && !text.isBlank() && text.equals(text.strip()) && text.length() <= limit
                && text.indexOf(0) < 0;
    }

    public Row selected() {
        return rows.stream().filter(row -> target.equals(row.key())).findFirst().orElse(null);
    }

    public boolean identifiesTarget(String input) {
        return resolve(input, false).matchesTarget();
    }

    record Selection(Row row, boolean ambiguous, boolean matchesTarget) {}

    Selection resolve(String input, boolean byPlace) {
        var keys = new ArrayList<String>();
        for (Row row : rows) keys.add(byPlace ? row.place() : row.key());
        if (!byPlace && !keys.contains(target)) keys.add(target);
        // 例如 A10 中的 A1 属于同一编号。但若另有一个独立的 A1，不允许替用户选择其中一个。
        String key = keys.stream().filter(k -> contains(input, k)).max(Comparator.comparingInt(String::length)).orElse(null);
        if (key == null) return new Selection(null, false, false);
        String rest = input.replace(key, "\u0000");
        if (keys.stream().anyMatch(k -> !k.equals(key) && contains(rest, k))) return new Selection(null, true, false);
        Row found = rows.stream().filter(row -> key.equals(byPlace ? row.place() : row.key())).findFirst().orElse(null);
        return new Selection(found, false, byPlace ? found != null && target.equals(found.key()) : target.equals(key));
    }

    private static boolean contains(String input, String key) {
        for (int pos = input.indexOf(key); pos >= 0; pos = input.indexOf(key, pos + 1)) {
            int end = pos + key.length();
            if (pos > 0 && identifier(key.charAt(0)) && identifier(input.charAt(pos - 1))) continue;
            if (end < input.length() && identifier(key.charAt(key.length() - 1)) && identifier(input.charAt(end))) continue;
            return true;
        }
        return false;
    }

    private static boolean identifier(char c) {
        return c >= '0' && c <= '9' || c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c == '_';
    }

    public String expected() {
        var row = selected();
        if (row == null) return "未收录";
        if ("count".equals(format)) return row.value();
        return switch (kind) {
            case "travel" -> row.value() + " " + row.place() + " " + row.time();
            case "room" -> "空闲".equals(row.value()) ? "预约成功" : "时段已占用";
            case "order" -> "待发货".equals(row.value()) ? "取消成功" : "不可取消";
            default -> read(row);
        };
    }

    public boolean stateful() { return "room".equals(kind) || "order".equals(kind); }

    String read(Row row) {
        return "stock".equals(kind) ? "《" + row.key() + "》可借" + row.value() + "本，位于" + row.place() + "。" : row.value();
    }
}
