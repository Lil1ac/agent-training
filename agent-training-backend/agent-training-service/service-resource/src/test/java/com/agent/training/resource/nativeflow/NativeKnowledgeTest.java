package com.agent.training.resource.nativeflow;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class NativeKnowledgeTest {
    private final ObjectMapper json = new ObjectMapper();
    private final String doc = UUID.randomUUID().toString();

    @Test
    void segmentsAreDeterministicLosslessAndSurrogateSafe() {
        String text = "填".repeat(999) + "😃学习\n\n" + "甲".repeat(1100);
        byte[] original = text.getBytes(StandardCharsets.UTF_8);
        var content = NativeDocuments.parse(doc, "lesson.MD", original);
        assertEquals(content, NativeDocuments.parse(doc, "lesson.MD", original));
        var parts = content.path("segments");
        assertTrue(parts.size() >= 3);
        var result = new StringBuilder();
        for (var part : parts) {
            String body = part.path("content").asText();
            assertTrue(part.path("enabled").asBoolean());
            assertFalse(Character.isLowSurrogate(body.charAt(0)));
            assertFalse(Character.isHighSurrogate(body.charAt(body.length() - 1)));
            result.append(body);
        }
        assertEquals(text, result.toString());
        assertNotEquals(parts.path(0).path("id"), parts.path(1).path("id"));
        assertEquals(text, content.path("originalText").asText());
    }

    @Test
    void invalidAndOversizeFilesAreRejected() throws Exception {
        assertThrows(IllegalArgumentException.class, () -> NativeDocuments.parse(doc, "bad.txt", new byte[]{-1}));
        assertThrows(IllegalArgumentException.class, () -> NativeDocuments.parse(doc, "bad.pdf", new byte[]{1}));
        assertThrows(IllegalArgumentException.class, () -> NativeDocuments.parse(doc, "text.txt", " ".getBytes()));
        assertThrows(IllegalArgumentException.class, () -> NativeDocuments.parse(doc, "text.txt", "a".repeat(256001).getBytes()));
    }

    @Test
    void disabledSegmentsAreExcludedFromTheSearchProjection() {
        var content = NativeDocuments.parse(doc, "doc.md", ("失效".repeat(500) + "检索要求").getBytes(StandardCharsets.UTF_8));
        ((com.fasterxml.jackson.databind.node.ObjectNode) content.at("/segments/0")).put("enabled", false);
        var segments = NativeDocuments.enabled(content);
        assertEquals(1, segments.size());
        assertEquals("检索要求", segments.get(0).body());
    }

    @Test
    void fullTextTokensAreNormalizedAndDoNotContainQueryOperators() {
        assertEquals(SearchTerms.query("Hello"), SearchTerms.query("ＨＥＬＬＯ"));
        assertNotEquals(SearchTerms.query("hello"), SearchTerms.query("helloworld"));
        assertFalse(SearchTerms.query("知识库").isBlank());
        assertTrue(SearchTerms.query(" | !:* & ()").isEmpty());
        assertTrue(SearchTerms.document("中文字").grams().contains(SearchTerms.query("字")));
    }

    @Test
    void vectorPairsRequireMatchingDimensionsAndFiniteCoordinates() {
        var vector = NativeRanker.encode(new float[]{-0.6f, 0.8f});
        assertEquals(1d, NativeRanker.similarity(vector, new float[]{-0.6f, 0.8f}), 1e-6);
        assertThrows(IllegalArgumentException.class, () -> NativeRanker.similarity(vector, new float[]{1}));
        assertThrows(IllegalArgumentException.class, () -> NativeRanker.encode(new float[]{Float.NaN}));
    }
}
