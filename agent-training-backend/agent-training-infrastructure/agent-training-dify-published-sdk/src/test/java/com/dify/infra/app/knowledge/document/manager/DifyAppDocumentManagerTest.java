package com.dify.infra.app.knowledge.document.manager;

import com.dify.infra.app.core.DifyAppWebClientProvider;
import com.dify.infra.app.knowledge.document.dto.CreateDocumentByFileRequest;
import com.dify.infra.app.knowledge.document.dto.ProcessRule;
import com.fasterxml.jackson.databind.ObjectMapper;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.web.reactive.function.client.WebClient;

import java.lang.reflect.Field;

class DifyAppDocumentManagerTest {

    private MockWebServer mockWebServer;

    @BeforeEach
    void setUp() throws Exception {
        mockWebServer = new MockWebServer();
        mockWebServer.start();
    }

    @AfterEach
    void tearDown() throws Exception {
        mockWebServer.shutdown();
    }

    @Test
    void createDocumentByFileShouldSendDataAsPlainMultipartField() throws Exception {
        mockWebServer.enqueue(new MockResponse()
                .setResponseCode(200)
                .addHeader("Content-Type", "application/json")
                .setBody("""
                        {
                          "document": {
                            "id": "doc-1",
                            "name": "notes.txt",
                            "indexing_status": "waiting"
                          },
                          "batch": "batch-1"
                        }
                        """));

        DifyAppDocumentManager manager = new DifyAppDocumentManager(createProvider(), new ObjectMapper());
        CreateDocumentByFileRequest request = new CreateDocumentByFileRequest();
        request.setIndexingTechnique("high_quality");
        ProcessRule processRule = new ProcessRule();
        processRule.setMode("custom");
        ProcessRule.ProcessRuleRules rules = new ProcessRule.ProcessRuleRules();
        ProcessRule.SegmentationRule segmentation = new ProcessRule.SegmentationRule();
        segmentation.setSeparator("\n");
        segmentation.setMaxTokens(500);
        segmentation.setChunkOverlap(50);
        rules.setSegmentation(segmentation);
        processRule.setRules(rules);
        request.setProcessRule(processRule);

        ByteArrayResource file = new ByteArrayResource("hello".getBytes()) {
            @Override
            public String getFilename() {
                return "notes.txt";
            }
        };

        var response = manager.createDocumentByFile("kb-key", "dataset-1", file, request).block();
        Assertions.assertNotNull(response);
        Assertions.assertEquals("batch-1", response.getBatch());

        var recorded = mockWebServer.takeRequest();
        Assertions.assertEquals("/v1/datasets/dataset-1/document/create-by-file", recorded.getPath());
        Assertions.assertEquals("Bearer kb-key", recorded.getHeader("Authorization"));
        String body = recorded.getBody().readUtf8();
        Assertions.assertTrue(body.contains("name=\"data\""));
        Assertions.assertFalse(body.contains("name=\"data\"\r\nContent-Type: application/json"));
        Assertions.assertTrue(body.contains("\"indexing_technique\":\"high_quality\""));
        Assertions.assertTrue(body.contains("\"chunk_overlap\":50"));
        Assertions.assertTrue(body.contains("name=\"file\""));
    }

    private DifyAppWebClientProvider createProvider() {
        try {
            String baseUrl = mockWebServer.url("/v1").toString();
            WebClient webClient = WebClient.builder().baseUrl(baseUrl).build();

            DifyAppWebClientProvider provider = new DifyAppWebClientProvider();
            Field webClientField = DifyAppWebClientProvider.class.getDeclaredField("webClient");
            webClientField.setAccessible(true);
            webClientField.set(provider, webClient);
            return provider;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
