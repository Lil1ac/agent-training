package com.dify.infra.app.workflow.files.manager;

import com.dify.infra.app.core.DifyAppWebClientProvider;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.web.reactive.function.client.WebClient;

import java.lang.reflect.Field;

public class DifyAppFilesManagerTest {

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
    void uploadFile_shouldPostMultipartToV1FilesUpload() throws Exception {
        mockWebServer.enqueue(new MockResponse()
                .setResponseCode(201)
                .addHeader("Content-Type", "application/json")
                .setBody("""
                        {
                          "id": "f_1",
                          "name": "a.txt",
                          "size": 3,
                          "extension": "txt",
                          "mime_type": "text/plain",
                          "created_by": "u_1",
                          "created_at": 1705407629
                        }
                        """));

        DifyAppFilesManager manager = new DifyAppFilesManager(createProvider());
        ByteArrayResource file = new ByteArrayResource("abc".getBytes()) {
            @Override
            public String getFilename() {
                return "a.txt";
            }
        };

        var response = manager.uploadFile("app-xxx", file, "user-1").block();
        Assertions.assertNotNull(response);
        Assertions.assertEquals("f_1", response.getId());

        var recorded = mockWebServer.takeRequest();
        Assertions.assertEquals("/v1/files/upload", recorded.getPath());
        Assertions.assertEquals("Bearer app-xxx", recorded.getHeader("Authorization"));
        Assertions.assertTrue(recorded.getHeader("Content-Type").startsWith("multipart/form-data;"));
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
