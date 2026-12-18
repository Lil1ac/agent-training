package com.agent.training.lab.core.evaluation;

import com.agent.training.task.dto.GenericGradingConfig.Check;
import com.agent.training.task.dto.GenericGradingConfig.CheckType;

import java.text.Normalizer;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/** 短语校验保留字面含义。识别有边界的事实，避免把 13 本的后两字当作 3 本。 */
final class PracticeFacts {
    private static final String HAN = "零〇一二三四五六七八九十百千万亿两";
    private static final Pattern FACT = Pattern.compile(
            "《[^《》\\r\\n]{1,100}》|[0-9]{1,2}:[0-9]{2}(?::[0-9]{2})?|"
            + "[+\\-]?(?:[0-9]{1,20}(?:\\.[0-9]{1,10})?|[" + HAN + "]{1,12})\\s{0,4}(本|楼|层|次|天|册|分钟|小时)");
    private PracticeFacts() {}

    static boolean contains(String text, String expected) {
        if (expected.isEmpty()) return true;
        if (!hasNumber(expected)) return text.contains(expected);
        var target = clean(expected);
        text = clean(text);
        for (int i = text.indexOf(target); i >= 0; i = text.indexOf(target, i + 1)) {
            int end = i + target.length();
            if (numberAt(target, 0) && i > 0 && (numberAt(text, i - 1)
                    || "+-".indexOf(text.charAt(i - 1)) >= 0
                    || (i > 1 && ".:".indexOf(text.charAt(i - 1)) >= 0 && numberAt(text, i - 2)))) continue;
            if (numberAt(target, target.length() - 1) && end < text.length()
                    && (numberAt(text, end) || end + 1 < text.length()
                    && ".:".indexOf(text.charAt(end)) >= 0 && numberAt(text, end + 1))) continue;
            return true;
        }
        return false;
    }

    private static boolean hasNumber(String value) {
        return numberAt(value, 0) || numberAt(value, value.length() - 1);
    }

    private static boolean numberAt(String value, int i) {
        return Character.isDigit(value.charAt(i)) || HAN.indexOf(value.charAt(i)) >= 0;
    }

    private static String clean(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFKC)
                .replaceAll("(?<=\\d)\\s{1,4}(?=本|楼|层|次|天|册|分钟|小时)", "");
    }

    // 只对教师独立列出的同字段事实要求排除矛盾；涉及多个指定数值时全部保留。
    static boolean conflicts(String text, Check rule, List<Check> rules) {
        if (rule.type() != CheckType.CONTAINS || !rule.expected().isTextual()) return false;
        var fact = FACT.matcher(clean(rule.expected().asText()));
        if (!fact.matches()) return false;
        var key = kind(fact.group(), fact.group(1));
        var allowed = new HashSet<String>();
        for (var sibling : rules) {
            if (sibling.type() != CheckType.CONTAINS || !Objects.equals(sibling.output(), rule.output())
                    || !Objects.equals(sibling.path(), rule.path()) || !sibling.expected().isTextual()) continue;
            var atoms = FACT.matcher(clean(sibling.expected().asText()));
            while (atoms.find()) if (key.equals(kind(atoms.group(), atoms.group(1)))) allowed.add(atoms.group());
        }
        var actual = FACT.matcher(clean(text));
        while (actual.find()) {
            if (key.equals(kind(actual.group(), actual.group(1))) && !allowed.contains(actual.group())) return true;
        }
        return false;
    }

    private static String kind(String value, String unit) {
        if (unit == null) return value.startsWith("《") ? "title" : "clock";
        return switch (unit) {
            case "册", "本" -> "stock";
            case "楼", "层" -> "floor";
            default -> unit;
        };
    }
}
