package com.agent.training.resource.nativeflow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** 文本和容器解析结果共用分段算法。按页切分，保留原文顺序和可核对的提取来源。 */
public final class NativeDocuments {
    public static final int MAX_SEGMENT_LENGTH = 4000;
    private static final int CHUNK_LENGTH = 1000;
    private static final int MAX_SEGMENTS = 256;

    private NativeDocuments() {}

    public static JsonNode parse(String documentId, String fileName, byte[] bytes) {
        String name = fileName.toLowerCase(Locale.ROOT);
        if (!name.endsWith(".txt") && !name.endsWith(".md")) {
            throw new IllegalArgumentException("请上传 UTF-8 编码的 TXT 或 Markdown 文件");
        }
        if (bytes.length > MAX_SEGMENTS * CHUNK_LENGTH * 3 + 3) throw tooLarge();
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException invalid) {
            throw new IllegalArgumentException("请将文件保存为 UTF-8 编码");
        }
        if (text.startsWith("\uFEFF")) text = text.substring(1);
        if (text.indexOf('\0') >= 0 || text.isBlank()) throw new IllegalArgumentException("文件没有有效正文");
        if (text.length() > CHUNK_LENGTH * MAX_SEGMENTS) throw tooLarge();
        var parsed = JsonNodeFactory.instance.objectNode().put("originalText", text);
        var segments = parsed.putArray("segments");
        append(segments, documentId, text, 0, null);
        return parsed;
    }

    static JsonNode pages(String documentId, String format, JsonNode result) {
        var pages = result.path("pages");
        boolean pdf = "pdf".equals(format);
        if (!pages.isArray() || pages.isEmpty() || pages.size() > (pdf ? 32 : 1)) throw invalidPages();
        var parsed = JsonNodeFactory.instance.objectNode().put("sourceFormat", format).put("pageCount", pages.size());
        var segments = parsed.putArray("segments");
        var text = new StringBuilder();
        for (int index = 0; index < pages.size(); index++) {
            var page = pages.get(index);
            String method = page.path("method").asText();
            String body = page.path("text").textValue();
            boolean valid = pdf ? Set.of("ocr", "text").contains(method)
                    : "docx".equals(format) ? "docx".equals(method)
                    : Set.of("png", "jpeg").contains(format) && "ocr".equals(method);
            if (!valid || !page.path("page").isInt() || page.path("page").intValue() != index + 1
                    || body == null || body.indexOf(0) >= 0 || !StandardCharsets.UTF_8.newEncoder().canEncode(body)) {
                throw invalidPages();
            }
            if (index > 0) text.append('\n');
            if (text.length() + body.length() > MAX_SEGMENTS * CHUNK_LENGTH) throw tooLarge();
            text.append(body);
            append(segments, documentId, body, index + 1, method);
        }
        if (segments.isEmpty()) throw invalidPages();
        return parsed.put("originalText", text.toString());
    }

    private static IllegalArgumentException invalidPages() {
        return new IllegalArgumentException("解析结果没有有效正文或页序错误");
    }

    private static void append(com.fasterxml.jackson.databind.node.ArrayNode segments, String documentId,
                               String text, int page, String method) {
        int start = 0;
        while (start < text.length()) {
            int end = Math.min(start + CHUNK_LENGTH, text.length());
            if (end < text.length()) {
                // 优先按后半段的换行切开，连续长文本也始终前进，且不拆开代理对。
                int newline = text.lastIndexOf('\n', end - 1);
                if (newline >= start + CHUNK_LENGTH / 2) end = newline + 1;
                if (Character.isHighSurrogate(text.charAt(end - 1))) end--;
            }
            String body = text.substring(start, end);
            if (!body.isBlank()) {
                if (segments.size() == MAX_SEGMENTS) throw tooLarge();
                // 分段标识包含文档、页码和起始位置。相同正文出现在不同页时仍有不同标识。
                String source = page == 0 ? documentId : documentId + ":p" + page;
                var id = UUID.nameUUIDFromBytes((source + ":" + start + ":" + body).getBytes(StandardCharsets.UTF_8));
                var segment = segments.addObject().put("id", id.toString()).put("content", body).put("enabled", true)
                        .put("position", segments.size());
                if (page > 0) segment.put("sourcePage", page).put("extractionMethod", method);
            }
            start = end;
        }
    }

    private static IllegalArgumentException tooLarge() {
        return new IllegalArgumentException("单份资料最多 256 个分段，每段约 1000 字符，请拆分文件");
    }

    record Segment(UUID id, String body) {}

    static List<Segment> enabled(JsonNode content) {
        var segments = content.path("segments");
        if (!segments.isArray()
                || segments.isEmpty() || segments.size() > MAX_SEGMENTS) throw tooLarge();
        var result = new ArrayList<Segment>();
        var ids = new HashSet<UUID>();
        for (var segment : segments) {
            if (!segment.path("enabled").asBoolean(true)) continue;
            String body = segment.path("content").asText("");
            UUID id = UUID.fromString(segment.path("id").asText());
            if (!ids.add(id) || body.isBlank() || body.length() > MAX_SEGMENT_LENGTH) {
                throw new IllegalArgumentException("请检查分段编号和内容，每段最多 4000 字符");
            }
            result.add(new Segment(id, body));
        }
        return List.copyOf(result);
    }
}
