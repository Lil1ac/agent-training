package com.agent.training.resource.nativeflow;

import com.agent.training.runner.RunnerClient;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 上传路径只做本地检查，原件由异步索引任务在无数据库事务的上下文中送往专用解析器。 */
@Component
public final class NativeDocumentReader {
    private static final List<String> TEXT = List.of("txt", "md");
    private static final List<String> FORMATS = List.of("txt", "md", "pdf", "docx", "png", "jpg", "jpeg");
    private static final Map<String, String> PREFIX = Map.of("pdf", "255044462d", "docx", "504b0304",
            "png", "89504e470d0a1a0a", "jpeg", "ffd8ff");
    private final RunnerClient parser;

    public NativeDocumentReader(@Value("${workflow.documents.url:}") String url,
                                @Value("${workflow.documents.token:}") String token) {
        parser = new RunnerClient(url, token);
    }

    public List<String> extensions() {
        return parser.configured() ? FORMATS : TEXT;
    }

    private static String format(String name) {
        String suffix = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        return "jpg".equals(suffix) ? "jpeg" : suffix;
    }

    /** 返回 true 表示需要后台解析。文件头只能排除明显不匹配，完整内容由解析容器检查。 */
    public boolean validate(String name, byte[] bytes) {
        String kind = format(name);
        if (TEXT.contains(kind)) return false;
        if (!parser.configured()) throw new IllegalArgumentException("未启用独立文档解析服务，请使用 UTF-8 的 TXT 或 MD");
        if (!PREFIX.containsKey(kind) || bytes.length > 10 * 1024 * 1024
                || !HexFormat.of().formatHex(bytes, 0, Math.min(8, bytes.length)).startsWith(PREFIX.get(kind))) {
            throw new IllegalArgumentException("请检查文件内容与扩展名，单份文件不超过 10 MB");
        }
        return true;
    }

    JsonNode parse(String id, String name, byte[] bytes) {
        if (!validate(name, bytes)) return NativeDocuments.parse(id, name, bytes);
        String kind = format(name);
        return NativeDocuments.pages(id, kind, parser.document(kind, bytes));
    }
}
