package com.dify.infra.app.core;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class DifyAppBaseUrlTest {

    @Test
    void normalizeToV1BaseUrl_shouldAppendV1WhenMissing() {
        Assertions.assertEquals("http://localhost:80/v1", DifyAppBaseUrl.normalizeToV1BaseUrl("http://localhost:80"));
    }

    @Test
    void normalizeToV1BaseUrl_shouldKeepV1WhenPresent() {
        Assertions.assertEquals("http://localhost/v1", DifyAppBaseUrl.normalizeToV1BaseUrl("http://localhost/v1"));
        Assertions.assertEquals("http://localhost/v1", DifyAppBaseUrl.normalizeToV1BaseUrl("http://localhost/v1/"));
    }
}

