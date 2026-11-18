package com.agent.training.common.config;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.model.ApiResponse;
import com.agent.training.common.utils.JwtUtils;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import feign.RequestInterceptor;
import feign.Util;
import feign.codec.Decoder;
import feign.codec.ErrorDecoder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.beans.factory.annotation.Value;

import java.lang.reflect.ParameterizedType;
import java.nio.charset.StandardCharsets;

@Slf4j
@RequiredArgsConstructor
public class FeignInnerConfig {

    private final ObjectMapper objectMapper;

    /** 内部写入的重投由业务幂等流程控制，禁止继承外部 SDK 的自动重试。 */
    @Bean
    public feign.Retryer internalRetryer() {
        return feign.Retryer.NEVER_RETRY;
    }

    @Bean
    public RequestInterceptor requestInterceptor(JwtUtils jwt, @Value("${spring.application.name}") String serviceName) {
        return requestTemplate -> {
            // 普通标记不作为认证依据；后台补偿线程也能独立取得服务身份。
            requestTemplate.header("Authorization", "Bearer " + jwt.generateServiceToken(serviceName));
        };
    }

    @Bean
    public Decoder feignDecoder() {
        return (response, type) -> {
            // 1. 如果返回值显式声明为 ApiResponse，则不进行解包，直接按照标准 JSON 解析
            if (type instanceof Class && ApiResponse.class.isAssignableFrom((Class<?>) type)) {
                String bodyStr = Util.toString(response.body().asReader(StandardCharsets.UTF_8));
                return objectMapper.readValue(bodyStr, objectMapper.constructType(type));
            }
            if (type instanceof ParameterizedType && ((ParameterizedType) type).getRawType().equals(ApiResponse.class)) {
                String bodyStr = Util.toString(response.body().asReader(StandardCharsets.UTF_8));
                return objectMapper.readValue(bodyStr, objectMapper.constructType(type));
            }

            // 2. 读取响应体
            if (response.body() == null) {
                return null;
            }
            String bodyStr = Util.toString(response.body().asReader(StandardCharsets.UTF_8));
            
            // 3. 解析为 JsonNode 检查结构
            JsonNode root;
            try {
                root = objectMapper.readTree(bodyStr);
            } catch (Exception e) {
                // 不是 JSON 或解析失败，尝试直接转换（兼容非 ApiResponse 接口）
                return objectMapper.readValue(bodyStr, objectMapper.constructType(type));
            }

            // 4. 检查是否为 ApiResponse 结构
            if (root.has("code") && root.has("data")) {
                int code = root.get("code").asInt();
                if (code != 200) {
                    String msg = root.has("message") ? root.get("message").asText() : "远程调用错误";
                    // 如果 code 不是 200，抛出业务异常
                    throw new BusinessException(code, msg);
                }
                
                // 5. 解包 data
                JsonNode data = root.get("data");
                if (data == null || data.isNull()) {
                    return null;
                }
                return objectMapper.convertValue(data, objectMapper.constructType(type));
            }

            // 6. 兜底：不是 ApiResponse 结构，直接反序列化为目标类型
            return objectMapper.readValue(bodyStr, objectMapper.constructType(type));
        };
    }

    @Bean
    public ErrorDecoder feignErrorDecoder() {
        return (methodKey, response) -> {
            try {
                if (response.body() != null) {
                    String bodyStr = Util.toString(response.body().asReader(StandardCharsets.UTF_8));
                    JsonNode root = objectMapper.readTree(bodyStr);
                    if (root.has("code") && root.has("message")) {
                         return new BusinessException(root.get("code").asInt(), root.get("message").asText());
                    }
                }
            } catch (Exception e) {
                log.error("解析错误响应失败", e);
            }
            return new RuntimeException("Feign 内部错误: " + response.status());
        };
    }
}
