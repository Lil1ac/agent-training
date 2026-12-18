package com.agent.training.common.workflow.plan;

import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.List;
import java.util.Map;

import static com.agent.training.common.workflow.plan.WorkflowPlan.Kind;

/** 小型只读教学资料，内容为虚构示例。普通运行和独立判题使用完全相同的工具签名、输入与结果。 */
final class PracticeTools {
    private PracticeTools() {}
    private static final Map<String, Kind> TEXT = Map.of("text", Kind.TEXT);
    private static final List<String> TYPOS = List.of("己经", "在接再厉", "按步就班", "迫不急待");
    private static final List<String> FIXES = List.of("已经", "再接再厉", "按部就班", "迫不及待");

    static List<ToolCatalog.Signature> list() {
        return List.of(
                lookup("data.lookup", "资料表查询", "按名称查询当前题目样例的模拟数据"),
                lookup("room.status", "会议室查询", "按会议室和时段查询，返回空闲、已预约或未收录"),
                lookup("room.book", "预约会议室", "用完整时段标识在当前用例内预约，返回预约成功、时段已占用或未收录"),
                lookup("order.status", "查询订单", "用订单号查询待发货、已发货、已取消或未收录"),
                lookup("order.cancel", "取消订单", "仅取消当前用例内的待发货订单，返回取消成功、不可取消或未收录"),
                new ToolCatalog.Signature("paper.title", "论文题名查询（Crossref）输入一个 DOI，返回英文原题名，404 返回未收录", TEXT, TEXT),
                new ToolCatalog.Signature("sun.rise", "日出时间（Open-Meteo）输入城市，返回明日日出时间 HH:mm", TEXT, TEXT),
                new ToolCatalog.Signature("sun.set", "日落时间（Open-Meteo）输入城市，返回明日日落时间 HH:mm", TEXT, TEXT),
                new ToolCatalog.Signature("geo.locate", "地名定位（GeoNames）输入杭州、苏州、南京、上海、北京或广州，返回纬度,经度", TEXT, TEXT),
                new ToolCatalog.Signature("geo.weather", "坐标天气（Open-Meteo）输入地名定位的原文，返回明日天气词", TEXT, TEXT),
                lookup("library.stock", "馆藏查询", "输入书名或含书名的提问，返回书名、可借册数和楼层"),
                lookup("library.policy", "借阅规则检索", "查询借期、续借和借阅上限"),
                lookup("campus.rules", "校园规章检索", "按问题检索带编号的请假、活动室和证件条款"),
                lookup("travel.weather", "城市天气", "输入城市，返回天气和推荐场馆"),
                lookup("travel.hours", "场馆查询", "根据场馆名查询开放时间"),
                new ToolCatalog.Signature("writing.proofread", "逐处审校（教学数据）每次改正一处，done 表示已无待改内容",
                        TEXT, Map.of("text", Kind.TEXT, "done", Kind.BOOLEAN)),
                new ToolCatalog.Signature("survey.split", "问卷拆分（教学数据）按中英文逗号逐条拆分，保留重复项",
                        TEXT, Map.of("items", Kind.TEXTS)));
    }

    private static ToolCatalog.Signature lookup(String id, String name, String help) {
        return new ToolCatalog.Signature(id, name + "（教学数据）" + help, TEXT, TEXT);
    }

    static ObjectNode invoke(String name, String text, ObjectNode out) {
        if ("writing.proofread".equals(name)) {
            int pos = text.length(), rule = -1;
            for (int i = 0; i < TYPOS.size(); i++) {
                int index = text.indexOf(TYPOS.get(i));
                if (index >= 0 && index < pos) {
                    pos = index;
                    rule = i;
                }
            }
            String result = rule < 0 ? text
                    : text.substring(0, pos) + FIXES.get(rule) + text.substring(pos + TYPOS.get(rule).length());
            return out.put("text", result).put("done", TYPOS.stream().noneMatch(result::contains));
        }
        if ("survey.split".equals(name)) {
            String[] items = text.split("[,，]", 33);
            WorkflowCompiler.require(items.length <= 32, "最多拆分为 32 项");
            var values = out.putArray("items");
            for (String item : items) if (!item.isBlank()) values.add(item.strip());
            return out;
        }
        String result = switch (name) {
            case "data.lookup", "room.status", "room.book", "order.status", "order.cancel" -> "请在题目样例中试评";
            case "library.stock" -> match(text, "活着", "《活着》可借3本，位于二楼。",
                    "围城", "《围城》可借0本，位于三楼。", "边城", "《边城》可借1本，位于一楼。");
            case "library.policy" -> match(text, "续借", "每本书可续借1次。", "借期|多久|多少天|几天", "图书借期为30天。",
                    "几本|上限", "每人最多借5本书。");
            case "campus.rules" -> match(text, "请假|审批", "[D1] 请假不超过3天由辅导员审批，超过3天由学院审批。",
                    "活动室|预约", "[D2] 活动室需提前2天预约。", "学生证|补办", "[D3] 补办学生证请前往学生服务中心。");
            case "travel.weather" -> match(text, "杭州", "小雨，推荐浙江省博物馆", "苏州", "晴，推荐拙政园",
                    "南京", "小雨，推荐南京博物院");
            case "travel.hours" -> match(text, "浙江省博物馆", "浙江省博物馆 09:00", "拙政园", "拙政园 07:30",
                    "南京博物院", "南京博物院 08:30");
            default -> throw new IllegalArgumentException("未知工具");
        };
        return out.put("text", result);
    }

    private static String match(String text, String... pairs) {
        for (int i = 0; i < pairs.length; i += 2) {
            for (String word : pairs[i].split("[|]")) if (text.contains(word)) return pairs[i + 1];
        }
        return "未收录";
    }
}
