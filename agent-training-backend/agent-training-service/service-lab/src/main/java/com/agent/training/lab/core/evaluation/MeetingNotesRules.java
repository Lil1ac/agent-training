package com.agent.training.lab.core.evaluation;

import java.text.Normalizer;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import static com.agent.training.lab.core.evaluation.MeetingNotesEvaluation.*;

final class MeetingNotesRules {
    private static final Pattern BLOCK_MARKUP = Pattern.compile("(?m)^\\h*(?:>\\h*|#{1,6}\\h+|[-+*]\\h+|\\d+[.)]\\h+)+");
    private static final Pattern INLINE_MARKUP = Pattern.compile("(\\*{1,3}|_{1,3}|~~|`)(?=\\S)(.+?)(?<=\\S)\\1");
    private static final Pattern WHITESPACE = Pattern.compile("\\h+");

    private MeetingNotesRules() {}

    static Case assess(String name, Map<String, String> inputs, String minutes) {
        List<String> output = normalizedLines(minutes == null ? "" : minutes);
        if (output.isEmpty()) {
            return new Case(name, Status.FAILED, inputs, minutes,
                    List.of(check("MINUTES", false, "纪要已输出", "缺少有效的 minutes 输出")), null);
        }

        List<Check> checks = List.of(
                check("MINUTES", true, "纪要已输出", "缺少有效的 minutes 输出"),
                check("TOPIC", containsLines(output, inputs.get("topic")), "已保留会议主题", "会议主题未保留"),
                check("DECISIONS", containsLines(output, inputs.get("decisions")), "已保留每条决定", "有会议决定未保留"),
                check("ACTIONS", containsLines(output, inputs.get("actions")), "已保留每条待办", "有待办未保留，请检查模板是否使用 actions"));
        return new Case(name, checks.stream().allMatch(c -> c.status() == Status.PASSED) ? Status.PASSED : Status.FAILED,
                inputs, minutes, checks, null);
    }

    private static boolean containsLines(List<String> output, String input) {
        List<String> facts = normalizedLines(input);
        // 按条核对，避免用两行无关文字的拼接凑出一条决定或待办。
        return !facts.isEmpty() && facts.stream().allMatch(fact -> output.stream().anyMatch(line -> line.contains(fact)));
    }

    private static List<String> normalizedLines(String text) {
        return text.lines().map(MeetingNotesRules::normalize).filter(line -> !line.isEmpty()).toList();
    }

    private static String normalize(String text) {
        String canonical = Normalizer.normalize(text, Normalizer.Form.NFC);
        String blockText = BLOCK_MARKUP.matcher(canonical).replaceAll("");
        return WHITESPACE.matcher(INLINE_MARKUP.matcher(blockText).replaceAll("$2")).replaceAll("");
    }

    private static Check check(String code, boolean passed, String success, String failure) {
        return new Check(code, passed ? Status.PASSED : Status.FAILED, passed ? success : failure);
    }
}
