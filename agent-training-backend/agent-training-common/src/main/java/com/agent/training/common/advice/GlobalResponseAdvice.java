package com.agent.training.common.advice;

import com.agent.training.common.annotation.NoWrap;
import com.agent.training.common.model.ApiResponse;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.lang.NonNull;
import org.springframework.lang.Nullable;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

/**
 * 全局响应自动包装处理
 * 拦截所有 @RestController 的返回值，自动包装为 ApiResponse.success(data)
 */
@RestControllerAdvice
@RequiredArgsConstructor
public class GlobalResponseAdvice implements ResponseBodyAdvice<Object> {

    private final ObjectMapper objectMapper;

    @Override
    public boolean supports(@NonNull MethodParameter returnType, @NonNull Class<? extends HttpMessageConverter<?>> converterType) {
        // 如果方法或类上标记了 @NoWrap，则跳过包装
        if (returnType.hasMethodAnnotation(NoWrap.class) || 
            (returnType.getDeclaringClass().isAnnotationPresent(NoWrap.class))) {
            return false;
        }
        
        // 如果返回值已经是 ApiResponse 类型，则跳过包装
        if (returnType.getParameterType().equals(ApiResponse.class)) {
            return false;
        }
        // ResponseEntity（如文件下载）不包装，避免 ClassCastException
        if (returnType.getParameterType().equals(ResponseEntity.class)) {
            return false;
        }
        
        // Swagger/OpenAPI 相关接口跳过
        String className = returnType.getDeclaringClass().getName();
        return !className.contains("springdoc") && !className.contains("swagger");
    }

    @Override
    public Object beforeBodyWrite(@Nullable Object body, @NonNull MethodParameter returnType, @NonNull MediaType selectedContentType,
                                  Class<? extends HttpMessageConverter<?>> selectedConverterType,
                                  ServerHttpRequest request, ServerHttpResponse response) {
        
        // 如果返回值是 String 类型，需要手动序列化，否则会报错
        if (body instanceof String) {
            try {
                return objectMapper.writeValueAsString(ApiResponse.success(body));
            } catch (JsonProcessingException e) {
                throw new RuntimeException("Serialization failed", e);
            }
        }
        
        // 如果已经是 ApiResponse (虽然 supports 过滤了一部分，但 body 可能是 runtime 类型)
        if (body instanceof ApiResponse) {
            return body;
        }

        return ApiResponse.success(body);
    }
}
