package com.agent.training.resource.nativeflow;

import org.apache.lucene.analysis.cn.smart.SmartChineseAnalyzer;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

/** SmartCN 处理中文词界。补充低权重相邻双字以覆盖课程专有名词和未登录词。 */
record SearchTerms(String words, String grams) {
    private static final SmartChineseAnalyzer ANALYZER = new SmartChineseAnalyzer();
    private static final Pattern WORDS = Pattern.compile("\\p{IsHan}+|[\\p{L}\\p{N}_&&[^\\p{IsHan}]]+");

    static SearchTerms document(String text) {
        var parts = tokens(text, true);
        return new SearchTerms(String.join(" ", parts.get(0)), String.join(" ", parts.get(1)));
    }

    static String query(String question) {
        var unique = new LinkedHashSet<String>();
        tokens(question, false).forEach(unique::addAll);
        // 限制 OR 项数，避免长问题生成过深的 tsquery 表达式树。
        return String.join(" | ", unique.stream().limit(128).toList());
    }

    private static List<List<String>> tokens(String value, boolean writing) {
        String normalized = Normalizer.normalize(value, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        var words = new ArrayList<String>();
        var grams = new ArrayList<String>();
        var matcher = WORDS.matcher(normalized);
        while (matcher.find()) {
            var text = matcher.group();
            if (Character.UnicodeScript.of(text.codePointAt(0)) != Character.UnicodeScript.HAN) {
                words.add(token(text));
                continue;
            }
            try (var stream = ANALYZER.tokenStream("body", text)) {
                var term = stream.addAttribute(CharTermAttribute.class);
                stream.reset();
                while (stream.incrementToken()) {
                    String word = term.toString();
                    if (word.codePointCount(0, word.length()) > 1) words.add(token(word));
                }
                stream.end();
            } catch (IOException failed) {
                throw new IllegalStateException("中文分词失败", failed);
            }
            int previous = 0;
            for (int at = 0; at < text.length();) {
                int end = at + Character.charCount(text.codePointAt(at));
                if (at > 0) grams.add(token(text.substring(previous, end)));
                if (writing || at == 0 && end == text.length()) grams.add(token(text.substring(at, end)));
                previous = at;
                at = end;
            }
        }
        return List.of(words, grams);
    }

    private static String token(String text) {
        // 不把用户文本拼入 tsquery。编码后一个词始终落为单个 simple 词元，不受数据库地区和标点影响。
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > 256) return "h" + com.agent.training.resource.archive.ObjectTransfer.digest(bytes);
        return "w" + HexFormat.of().formatHex(bytes);
    }
}
