package com.agent.training.resource.nativeflow;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

class NativeParsingTest {
    private final ObjectMapper json = new ObjectMapper();
    private final String id = UUID.randomUUID().toString();

    @Test
    void keepsStablePageBoundariesAndMethodsIncludingBlankPages() throws Exception {
        var result = json.readTree("""
                {"pages":[{"page":1,"method":"text","text":"page one"},
                          {"page":2,"method":"ocr","text":""},
                          {"page":3,"method":"ocr","text":"page three"}]}
                """);
        var content = NativeDocuments.pages(id, "pdf", result);
        assertThat(content.has("docForm") || content.has("stage")).isFalse();
        assertThat(content.at("/segments/1/sourcePage").asInt()).isEqualTo(3);
        assertThat(content.at("/segments/1/extractionMethod").asText()).isEqualTo("ocr");
        assertThat(content.at("/segments/0/content").asText()).isEqualTo("page one");
        assertThat(content.path("originalText").textValue()).isEqualTo("page one\n\npage three");
        assertThat(NativeDocuments.pages(id, "pdf", result)).isEqualTo(content);
    }

    @Test
    void rejectsInvalidOrForgedResponsesAndMismatchedOriginals() throws Exception {
        for (var raw : new String[]{"{}", "{\"pages\":[]}", "{\"pages\":[{\"page\":1,\"method\":\"ocr\",\"text\":\" \"}]}",
                "{\"pages\":[{\"page\":1,\"method\":\"docx\",\"text\":\"test\"}]}",
                "{\"pages\":[{\"page\":2,\"method\":\"text\",\"text\":\"out of order\"}]}"}) {
            var value = json.readTree(raw);
            assertThatThrownBy(() -> NativeDocuments.pages(id, "pdf", value)).isInstanceOf(IllegalArgumentException.class);
        }
        var doc = new NativeDocumentReader("http://127.0.0.1:9", "fixture_".repeat(5));
        assertThatThrownBy(() -> doc.validate("invalid.pdf", "plain".getBytes()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(doc.validate("name.PDF", "%PDF-1.4".getBytes(StandardCharsets.US_ASCII))).isTrue();
        assertThat(doc.validate("name.txt", "plain".getBytes())).isFalse();
        var disabled = new NativeDocumentReader("", "");
        assertThat(disabled.extensions()).containsExactly("txt", "md");
        assertThatThrownBy(() -> disabled.validate("test.pdf", "%PDF-1.4".getBytes())).isInstanceOf(IllegalArgumentException.class);
    }
}
