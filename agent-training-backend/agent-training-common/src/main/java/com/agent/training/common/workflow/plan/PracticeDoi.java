package com.agent.training.common.workflow.plan;

import java.util.Locale;
import java.util.regex.Pattern;

/** 题库论文查询支持的 DOI 子集。资源服务与判题共享边界，避免把句号或相似编号当成结果。 */
public final class PracticeDoi {
    private static final Pattern IDENTIFIER = Pattern.compile(
            "(?i)(?<![a-z0-9])10\\.[0-9]{4,9}/[a-z0-9_-](?:[a-z0-9_.-]{0,78}[a-z0-9_-])?"
            + "(?![a-z0-9_/-]|\\.+[a-z0-9_/-])");

    private PracticeDoi() {}

    public static String single(String question) {
        var matcher = IDENTIFIER.matcher(question == null ? "" : question);
        if (!matcher.find()) {
            throw new IllegalArgumentException("请输入包含一个 DOI 的查询，例如 10.1038/nature14539");
        }
        String id = matcher.group().toLowerCase(Locale.ROOT);
        if (matcher.find()) {
            throw new IllegalArgumentException("一次只能查询一个 DOI");
        }
        return id;
    }
}
