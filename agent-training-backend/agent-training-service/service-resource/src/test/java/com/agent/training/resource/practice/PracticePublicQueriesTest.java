package com.agent.training.resource.practice;

import com.agent.training.common.exception.BusinessException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PracticePublicQueriesTest {
    @Test
    void onlyExplicitNotFoundBecomesMissingAndPrivateQuestionNeverLeavesTheService() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var paths = new java.util.concurrent.CopyOnWriteArrayList<String>();
        server.createContext("/", request -> {
            String path = request.getRequestURI().toString();
            paths.add(path);
            int status = path.endsWith("unknown") ? 404 : path.endsWith("busy") ? 429 : 200;
            var body = """
                    {"message":{"DOI":"10.1038/abc","title":["A study"]}}
                    """.getBytes(StandardCharsets.UTF_8);
            request.sendResponseHeaders(status,body.length);
            try (var stream = request.getResponseBody()) { stream.write(body); }
        });
        server.start();
        try {
            var source = new PublicPracticeQueries(new ObjectMapper(),
                    "http://127.0.0.1:" + server.getAddress().getPort() + "/v1/forecast", 0);
            assertThat(source.lookup("paper.title","我的课程，论文 DOI 10.1038/ABC.").text()).isEqualTo("A study");
            assertInvalid(() -> source.lookup("paper.title", "10.1038/ABC. And 10.1038/DEF."), "一个 DOI");
            assertThat(source.lookup("paper.title","10.1038/unknown").text()).isEqualTo("未收录");
            for (var doi : List.of("10.1038/busy", "10.1038/mismatched")) {
                assertThatThrownBy(() -> source.lookup("paper.title",doi)).isInstanceOf(BusinessException.class);
            }
            assertInvalid(() -> source.lookup("geo.locate", "北京还是上海"), "一个城市");
            assertInvalid(() -> source.lookup("geo.weather", "杭州"), "纬度,经度");
            assertInvalid(() -> source.lookup("geo.weather", "120.6,31.3"), "纬度,经度");
            assertInvalid(() -> source.lookup("geo.weather", "89,99"), "查询区域");
            assertThat(paths).containsExactly("/works/10.1038/abc","/works/10.1038/unknown",
                    "/works/10.1038/busy","/works/10.1038/mismatched");
        } finally {
            server.stop(0);
        }
    }

    private static void assertInvalid(Runnable query, String hint) {
        assertThatThrownBy(query::run).isInstanceOfSatisfying(BusinessException.class, error -> {
            assertThat(error.getCode()).isEqualTo(400);
            assertThat(error.getMessage()).contains(hint);
        });
    }

    @Test
    void usesOneBoundedForecastForBothWeatherToolsAndDistinguishesBadSourceData() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var paths = new java.util.concurrent.CopyOnWriteArrayList<String>();
        server.createContext("/", request -> {
            paths.add(request.getRequestURI().toString());
            var tomorrow = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")).plusDays(1);
            var payload = request.getRequestURI().getPath().equals("/v1/get")
                    ? """
                      {"id":1886760,"name":"苏州","country_code":"CN","latitude":71.2,"longitude":120.4}
                      """
                    : """
                      {"daily":{"time":["%s"],"weather_code":[63]}}
                      """.formatted(tomorrow);
            byte[] body = payload.getBytes(StandardCharsets.UTF_8);
            request.sendResponseHeaders(200, body.length);
            try (var stream = request.getResponseBody()) {
                stream.write(body);
            }
        });
        server.start();
        try {
            var source = new PublicPracticeQueries(new ObjectMapper(),
                    "http://127.0.0.1:" + server.getAddress().getPort() + "/v1/forecast", 1);
            var city = source.cityWeather("苏州");
            assertThat(city.text()).isEqualTo("中雨");
            assertThat(city.provider()).contains("本机验收");
            var point = source.lookup("geo.weather", "31.200， 120.4000");
            assertThat(point.text()).isEqualTo(city.text());
            assertThat(point.subject()).isEqualTo("31.2,120.4");
            assertThat(point.targetDate()).isEqualTo(city.targetDate());
            assertInvalid(() -> source.cityWeather("未知"), "城市");
            assertThatThrownBy(() -> source.lookup("geo.locate", "苏州"))
                    .isInstanceOfSatisfying(BusinessException.class, error -> {
                        assertThat(error.getCode()).isEqualTo(503);
                        assertThat(error.getMessage()).contains("坐标", "不计分");
                    });
            assertThat(paths).hasSize(3);
            assertThat(paths.get(0)).startsWith("/v1/forecast?" + WeatherSource.position("苏州") + "&daily=weather_code");
            assertThat(paths.get(1)).startsWith("/v1/forecast?latitude=31.2&longitude=120.4&daily=weather_code");
            assertThat(paths.get(2)).startsWith("/v1/get?id=1886760");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void publicProxyConfigurationCannotChangeAnExternalServiceAddress() {
        var mapper = new ObjectMapper();
        assertThatThrownBy(() -> new PublicPracticeQueries(mapper, WeatherSource.PUBLIC, 65536))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PublicPracticeQueries(mapper, WeatherSource.PUBLIC, -1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PublicPracticeQueries(mapper, "https://example.org/v1/forecast", 8080))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void explainsUnavailableSourcesWithoutExposingTheQueryOrResponse() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var requests = new java.util.concurrent.atomic.AtomicInteger();
        server.createContext("/", request -> {
            requests.incrementAndGet();
            String path = request.getRequestURI().getPath();
            int status = path.endsWith("busy") ? 429 : path.endsWith("offline") ? 502 : 200;
            if (path.endsWith("redirect")) {
                status = 302;
                request.getResponseHeaders().set("Location", "/works/10.1038/should-not-be-called");
            }
            var payload = path.endsWith("mismatch") ? "{\"message\":{}}" : "private response";
            if (path.endsWith("oversize")) payload = "x".repeat(512 * 1024 + 1);
            byte[] body = payload.getBytes(StandardCharsets.UTF_8);
            request.sendResponseHeaders(status, body.length);
            try (var stream = request.getResponseBody()) {
                stream.write(body);
            }
        });
        server.start();
        try {
            var source = new PublicPracticeQueries(new ObjectMapper(),
                    "http://127.0.0.1:" + server.getAddress().getPort() + "/v1/forecast", 1);
            var cases = java.util.Map.of("busy", "限流", "offline", "502", "broken", "格式", "mismatch", "题名",
                    "redirect", "302", "oversize", "大小限制");
            cases.forEach((key, reason) -> assertThatThrownBy(() ->
                    source.lookup("paper.title", "私有题面 10.1038/" + key))
                    .isInstanceOfSatisfying(BusinessException.class, error -> {
                        assertThat(error.getCode()).isEqualTo(503);
                        assertThat(error.getMessage()).contains("Crossref", reason, "本次不计分")
                                .doesNotContain("私有题面", "private response", "10.1038/");
                    }));
            assertThat(requests.get()).isEqualTo(cases.size());
        } finally {
            server.stop(0);
        }
    }
}
