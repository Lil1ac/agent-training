package com.agent.training.resource.nativeflow;

import com.agent.training.workflow.client.NodeRuntimeClient.OutputContract;
import com.agent.training.workflow.client.NodeRuntimeClient.Workload;
import com.agent.training.workflow.client.NodeRuntimeClient.Message;
import com.agent.training.workflow.client.NodeRuntimeClient.Prompt;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

class ModelEndpointTest {
    private final ObjectMapper json = new ObjectMapper();

    private ModelEndpoint campus(String chat) {
        return new ModelEndpoint("", "", "", "", 1, "campus-fixture", chat);
    }

    @Test void campusKeyAloneSelectsBothPublishedModelsAndNeverBecomesAnEditableUrl() {
        var endpoint = campus("");
        assertThat(endpoint.base).isEqualTo("https://chat.ecnu.edu.cn/open/api/v1");
        assertThat(endpoint.chatLimit()).isEqualTo(5);
        assertThat(endpoint.toString()).doesNotContain("campus-fixture");
        var first = new DirectModelClient(json, endpoint);
        var chat = first.binding("llm");
        assertThat(chat.model()).isEqualTo("ecnu-plus");
        assertThat(chat.provider()).isEqualTo("platform");
        assertThat(first.binding("text-embedding").model()).isEqualTo("ecnu-embedding-small");
        assertThat(first.binding("llm").toString()).doesNotContain("campus-fixture");
        assertThat(campus("ecnu-max").chatLimit()).isEqualTo(3);
        var second = new DirectModelClient(json, campus("ecnu-max"));
        assertThat(second.binding("llm").model()).isEqualTo("ecnu-max");
        assertThat(second.binding("llm")).isNotEqualTo(chat);
        assertThat(second.binding("text-embedding")).isEqualTo(first.binding("text-embedding"));
        assertThatThrownBy(() -> first.complete(new Prompt(UUID.randomUUID(), chat,
                List.of(new Message("user", "示例")), Map.of("temperature", 1.1), Workload.INTERACTIVE, OutputContract.TEXT)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("温度");
    }

    @Test void campusOnlySendsTheSupportedSamplingOptionsAndThePlatformOutputLimit() {
        var custom = new ModelEndpoint("http://127.0.0.1:8000/v1", "other", "", "", 1, "", "");
        for (String model : List.of("ecnu-plus", "ecnu-max")) {
            var endpoint = campus(model);
            endpoint.validate(Map.of("temperature", 0, "top_p", 1, "max_tokens", 4096));
            for (String key : List.of("top_k", "seed", "frequency_penalty", "presence_penalty", "repetition_penalty")) {
                assertThatThrownBy(() -> endpoint.validate(Map.of(key, 1)))
                        .isInstanceOf(IllegalArgumentException.class).hasMessageContaining(key);
                custom.validate(Map.of(key, 1));
            }
        }
    }

    @Test void campusCredentialsCannotBeMixedWithAnAlternativeDestinationOrToken() {
        for (int i = 0; i < 4; i++) {
            String[] options = {"", "", "", ""};
            options[i] = i == 0 ? "http://127.0.0.1:8000/v1" : "other";
            assertThatThrownBy(() -> new ModelEndpoint(options[0], options[1], options[2], options[3],
                    1, "campus-fixture", "ecnu-plus")).isInstanceOf(IllegalArgumentException.class)
                    .hasMessageNotContaining("campus-fixture");
        }
        assertThatThrownBy(() -> campus("ecnu-decision")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ModelEndpoint("", "", "", "", 1, "a\nb", ""))
                .isInstanceOf(IllegalArgumentException.class);
        var empty = new ModelEndpoint("", "", "", "", 1, "", "ecnu-plus");
        assertThat(new DirectModelClient(json, empty).binding("llm")).isNull();
    }

    @Test void campusResponsesKeepDefiniteRejectionsSeparateFromUncertainRequests() {
        var direct = new DirectModelClient(json, campus(""));
        var wire = (WebClient) ReflectionTestUtils.getField(direct, "client");
        var codes = new java.util.ArrayDeque<>(List.of(401, 403, 422, 429, 503, 200));
        // 只替换最底层 HTTP 交换，保留 URI 组装、认证头和响应解码。测试绝不向校方发送请求。
        var mocked = wire.mutate().exchangeFunction(request -> {
            assertThat(request.url().toString()).isEqualTo("https://chat.ecnu.edu.cn/open/api/v1/chat/completions");
            assertThat(request.headers().getFirst("Authorization")).isEqualTo("Bearer campus-fixture");
            int status = codes.remove();
            String body = status == 200
                    ? "{\"choices\":[{\"message\":{\"content\":\"木星\",\"reasoning_content\":\"private\"}}]}"
                    : "{\"detail\":\"private\"}";
            return Mono.just(ClientResponse.create(HttpStatus.valueOf(status))
                    .header("Content-Type", "application/json").body(body).build());
        }).build();
        ReflectionTestUtils.setField(direct, "client", mocked);
        var prompt = new Prompt(UUID.randomUUID(), direct.binding("llm"),
                List.of(new Message("user", "主题")), Map.of(), Workload.INTERACTIVE, OutputContract.TEXT);
        for (int i = 0; i < 3; i++) {
            assertThatThrownBy(() -> direct.complete(prompt)).isInstanceOf(IllegalArgumentException.class)
                    .hasMessageNotContaining("private").hasNoCause();
        }
        assertThatThrownBy(() -> direct.complete(prompt)).isInstanceOf(DirectModelClient.Busy.class).hasNoCause();
        assertThatThrownBy(() -> direct.complete(prompt)).isInstanceOf(DirectModelClient.Uncertain.class).hasNoCause();
        assertThat(direct.complete(prompt).text()).isEqualTo("木星");
        assertThat(codes).isEmpty();
    }

    @Test void campusBatchesRespectTheWireLimitAndRetainTheOriginalOrder() {
        var endpoint = campus("");
        var rows = List.of("甲".repeat(4000), "乙".repeat(4000), "X".repeat(192), "丙", "丁".repeat(4000));
        assertThat(endpoint.batches(rows)).containsExactly(rows.subList(0, 3), rows.subList(3, 5));
        assertThat(endpoint.acceptsDimension(1024)).isTrue();
        assertThat(endpoint.acceptsDimension(4)).isFalse();
        var custom = new ModelEndpoint("http://127.0.0.1:8000/v1", "chat", "token", "vec", 1, "", "");
        assertThat(custom.batches(rows)).containsExactly(rows);
        assertThat(custom.acceptsDimension(4)).isTrue();
    }

    @Test void internalContractOnlyConstrainsStructuredCampusCalls() {
        var custom = new ModelEndpoint("http://127.0.0.1:9000/v1", "other", "", "", 1, "", "");
        var judgments = OutputContract.judgments(List.of("qa", "source-2"));
        assertThat(custom.format(judgments)).isEmpty();
        for (var keys : List.of(List.<String>of(), List.of("whole", "whole"), List.of("bad/name"),
                java.util.stream.IntStream.range(0, 13).mapToObj(Integer::toString).toList())) {
            assertThatThrownBy(() -> OutputContract.judgments(keys)).isInstanceOf(IllegalArgumentException.class);
        }
        for (String name : List.of("ecnu-plus", "ecnu-max")) {
            var endpoint = campus(name);
            assertThat(endpoint.format(OutputContract.TEXT)).isEmpty();
            assertThat(endpoint.format(OutputContract.OBJECT)).containsExactlyEntriesOf(Map.of("type", "json_object"));
            var format = json.valueToTree(endpoint.format(judgments));
            var numbered = new OutputContract(OutputContract.Kind.JUDGMENTS, List.of("x"), List.of("E001", "E002"));
            var refs = json.valueToTree(endpoint.format(numbered))
                    .at("/json_schema/schema/properties/judgments/items/properties/evidence/enum");
            assertThat(refs).isEqualTo(json.valueToTree(List.of("E001", "E002", "")));
            var list = format.at("/json_schema/schema/properties/judgments");
            assertThat(list.path("minItems").asInt()).isEqualTo(2);
            assertThat(list.path("maxItems").asInt()).isEqualTo(2);
            assertThat(list.at("/items/properties/code/enum")).isEqualTo(json.valueToTree(judgments.codes()));
            assertThat(format.path("type").asText()).isEqualTo("json_schema");
            var entry = format.at("/json_schema/schema/properties/judgments/items");
            assertThat(entry.get("additionalProperties").booleanValue()).isFalse();
            assertThat(entry.path("required")).isEqualTo(json.valueToTree(List.of("code", "status", "message", "evidence")));
            assertThat(entry.at("/properties/status/enum"))
                    .isEqualTo(json.valueToTree(List.of("PASSED", "FAILED", "ERROR")));
        }
    }

    @Test void practiceContractsAreClosedAndDoNotAcceptCustomSchemas() {
        var campus = campus("ecnu-plus");
        var contract = OutputContract.practice("branch");
        var schema = json.valueToTree(campus.format(contract)).at("/json_schema/schema");
        var proposal = schema.at("/anyOf/0/properties");
        assertThat(proposal.at("/workflow/properties/kind/enum/0").asText()).isEqualTo("branch");
        assertThat(proposal.at("/cases/items/properties/public/type").asText()).isEqualTo("boolean");
        assertThat(proposal.at("/workflow/additionalProperties").asBoolean(true)).isFalse();
        assertThat(schema.at("/anyOf/1/properties/unsupported/enum/0").asBoolean()).isTrue();
        var history = json.valueToTree(campus.format(OutputContract.practice("dialogue")))
                .at("/json_schema/schema/anyOf/0/properties/cases/items/properties/dialogue/items/properties");
        assertThat(history.has("question")).isTrue();
        assertThat(history.has("expected")).isFalse();
        var repair = json.valueToTree(campus.format(OutputContract.practice("repair_prompt")))
                .at("/json_schema/schema");
        assertThat(repair.at("/properties/workflow/properties/instruction/type").asText()).isEqualTo("string");
        assertThat(repair.at("/required")).isEqualTo(json.valueToTree(List.of("analysis")));
        assertThat(repair.at("/properties/cases").isMissingNode()).isTrue();
        var order = json.valueToTree(campus.format(OutputContract.practice("environment_order")))
                .at("/json_schema/schema/anyOf/0/properties/cases/items/properties/scenario/properties");
        assertThat(order.has("format")).isFalse();
        var row = order.at("/rows/items/properties");
        assertThat(row.has("place")).isFalse();
        assertThat(row.at("/value/enum")).isEqualTo(json.valueToTree(List.of("待发货", "已发货", "已取消")));
        assertThatThrownBy(() -> OutputContract.practice("http")).isInstanceOf(IllegalArgumentException.class);
        var custom = new ModelEndpoint("http://127.0.0.1:9000/v1", "other", "", "", 1, "", "");
        assertThat(custom.format(contract)).isEmpty();
    }
}
