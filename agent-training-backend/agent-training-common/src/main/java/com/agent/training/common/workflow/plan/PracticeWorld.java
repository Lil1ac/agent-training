package com.agent.training.common.workflow.plan;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** 每次用例执行单独创建。通过工具绑定显式传递，同一图中的 Agent 和普通工具共用，跨用例绝不共享。 */
public final class PracticeWorld {
    private final PracticeScenario scenario;
    private final Map<String, String> state = new HashMap<>();
    private final Map<String, String> desired = new HashMap<>();
    private final Set<String> writes = new HashSet<>();
    private boolean duplicate;
    private boolean recommended;
    private boolean matched;

    public PracticeWorld(PracticeScenario scenario) {
        this.scenario = scenario;
        if (scenario != null && scenario.stateful()) {
            for (var row : scenario.rows()) state.put(row.key(), row.value());
            // 从初态独立计算唯一允许的修改，不重放学生动作，也不比较参考解的调用轨迹。
            desired.putAll(state);
            desired.replace(scenario.target(), "空闲", "已预约");
            desired.replace(scenario.target(), "待发货", "已取消");
        }
    }

    public synchronized boolean stateMatches() {
        return !duplicate && state.equals(desired);
    }

    public synchronized boolean evidenceMatches() {
        return matched;
    }

    // 并行分支可能访问同一教学环境。锁内只做内存操作，不调用外部服务。
    synchronized String invoke(String name, String input) {
        if (scenario == null) return null;
        boolean travel = "travel".equals(scenario.kind());
        boolean stock = "stock".equals(scenario.kind()) && "library.stock".equals(name);
        boolean lookup = "lookup".equals(scenario.kind()) && "data.lookup".equals(name);
        if (!stock && !lookup && !((travel || scenario.stateful()) && name.startsWith(scenario.kind() + "."))) return null;
        var selected = scenario.resolve(input, travel && "travel.hours".equals(name));
        if (selected.ambiguous()) return "请指定一个目标";
        var row = selected.row();
        if (travel) {
            if ("travel.weather".equals(name)) {
                if (selected.matchesTarget()) {
                    recommended = true;
                    if (row == null) matched = true;
                }
                return row == null ? "未收录" : row.value() + "，推荐" + row.place();
            }
            if ("travel.hours".equals(name)) {
                if (recommended && selected.matchesTarget()) matched = true;
                return row == null ? "未收录" : row.place() + " " + row.time();
            }
        }
        if (selected.matchesTarget()) matched = true;
        if (scenario.stateful()) {
            if (row == null) return "未收录";
            if (name.endsWith(".status")) return state.get(row.key());
            if (!writes.add(row.key())) duplicate = true;
            if ("room.book".equals(name)) return state.replace(row.key(), "空闲", "已预约") ? "预约成功" : "时段已占用";
            if ("order.cancel".equals(name)) return state.replace(row.key(), "待发货", "已取消") ? "取消成功" : "不可取消";
        }
        return row == null ? "未收录" : scenario.read(row);
    }
}
