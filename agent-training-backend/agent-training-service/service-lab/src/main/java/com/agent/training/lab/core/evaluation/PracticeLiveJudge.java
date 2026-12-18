package com.agent.training.lab.core.evaluation;

import com.agent.training.common.workflow.plan.PracticeDoi;
import com.agent.training.lab.common.runtime.student.GradingUsage.Observed;
import com.agent.training.task.dto.GenericGradingConfig;
import com.fasterxml.jackson.databind.JsonNode;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import static com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.*;

/** 依据本次受信工具返回判分，不发第二次查询，避免预报刷新或库存变化造成误判。 */
final class PracticeLiveJudge {
    private PracticeLiveJudge() {}
    private static final Pattern BOOK = Pattern.compile("《([^《》]{1,100})》");

    static List<Check> assess(GenericGradingConfig.Case test, GenericGradingConfig.Check rule, JsonNode outputs,
                              List<Observed> calls) {
        String mode = rule.expected().asText();
        boolean itinerary = "travel.plan".equals(mode);
        boolean coordinateWeather = "geo.weather".equals(mode);
        String tool = coordinateWeather ? "geo.locate" : itinerary ? "travel.weather" : mode;
        String question = test.inputs().values().iterator().next();
        var first = calls.stream().filter(c -> tool.equals(c.receipt().tool()) && matches(question,c)).toList();
        if (first.size()!=1)
            return failed("请针对本次问题查询一次对应资料，核对工具名称、查询参数和调用次数");
        var evidence = first.get(0).receipt();
        var checks = new ArrayList<Check>();
        String expected = evidence.text();
        checks.add(provenance(first.get(0)));
        if (coordinateWeather) {
            var second = calls.stream().filter(c -> "geo.weather".equals(c.receipt().tool())
                    && evidence.text().equals(c.receipt().subject())).toList();
            if (second.size() != 1 || calls.indexOf(second.get(0)) <= calls.indexOf(first.get(0)))
                return failed("请将地名定位的实际结果作为下一步查询坐标，先纬度后经度");
            checks.add(provenance(second.get(0)));
            expected = second.get(0).receipt().text();
        } else if ("paper.title".equals(mode) && "未收录".equals(expected)) {
            expected = "查无记录";
        } else if ("travel.weather".equals(tool) && evidence.weather()!=null) {
            expected = evidence.weather();
            if (itinerary) {
                var hours = calls.stream().filter(c -> "travel.hours".equals(c.receipt().tool())
                        && evidence.venue().equals(c.receipt().subject())).toList();
                if (hours.size()!=1) return failed("场馆应使用本次天气查询推荐的地点，请检查第二次工具调用的参数");
                checks.add(provenance(hours.get(0)));
                expected += " " + hours.get(0).receipt().text();
            }
        } else if ("campus.rules".equals(mode) && evidence.subject().isEmpty()) {
            expected = "资料不足";
        }
        checks.add(new Check("OJ:liveExpected",Status.PASSED,expected));
        var answer = outputs.path(rule.output());
        boolean strict = List.of("paper.title","sun.rise","sun.set","geo.locate","geo.weather").contains(mode);
        boolean matched = answer.isTextual() && (strict ? expected.equals(answer.asText().strip())
                : normalize(expected).equals(normalize(answer.asText())));
        checks.add(new Check("OJ:live", matched ? Status.PASSED : Status.FAILED,
                matched ? "回答与本次查询一致" : "回答与本次查询不符，请检查引用的字段和输出格式"));
        return List.copyOf(checks);
    }

    private static boolean matches(String question, Observed observed) {
        var evidence = observed.receipt();
        if ("paper.title".equals(evidence.tool())) {
            // 只认完整编号。题面可能带句末标点，历史题也可能有不受支持的输入。
            try {
                return PracticeDoi.single(question).equalsIgnoreCase(evidence.subject());
            } catch (IllegalArgumentException invalid) {
                return false;
            }
        }
        var title = BOOK.matcher(question);
        if ("library.stock".equals(evidence.tool()) && title.find()) {
            String asked = title.group(1);
            if (!evidence.subject().isEmpty()) return asked.equals(evidence.subject());
            return question.equals(observed.query()) || asked.equals(observed.query()) ||
                    ("《" + asked + "》").equals(observed.query());
        }
        if (evidence.subject().isEmpty()) {
            if (evidence.terms().stream().anyMatch(question::contains)) return false;
            String q = observed.query().strip();
            return question.equals(q) || "travel.weather".equals(evidence.tool()) && q.length()>=2 &&
                    question.contains(q) && q.matches("[\\p{IsHan}]{2,10}") && !q.matches(".*(明天|出行|景点|天气|推荐|行程).*");
        }
        return evidence.terms().stream().anyMatch(question::contains);
    }

    private static Check provenance(Observed call) {
        var data = call.receipt();
        String time = data.targetDate()!=null ? " · 预报日期 " + data.targetDate() : "";
        return new Check("OJ:sourceReceipt",Status.PASSED,data.provider() + " · " + data.tool() + time
                + " · " + data.observedAt() + (data.revision()>0 ? " · 记录版本 " + data.revision() : " · " + data.subject()));
    }

    private static List<Check> failed(String reason) {
        return List.of(new Check("OJ:source",Status.FAILED,reason));
    }

    private static String normalize(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFKC)
                .replaceAll("(?<=\\d)[\\s,;、。]+(?=\\d)", "|")
                .replaceAll("[\\s,。;、]+", "");
    }
}