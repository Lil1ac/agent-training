package com.dify.infra.console.api;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.http.MediaType;
import feign.Response;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;

import java.util.Map;

@FeignClient(name = "dify-auth-api", url = "${dify.api.base-url}")
public interface DifyAuthFeign {
    
    // DIFY内部API - 用户登录
    @PostMapping(value = "/console/api/login", 
                 consumes = MediaType.APPLICATION_JSON_VALUE,
                 produces = MediaType.APPLICATION_JSON_VALUE)
    Response login(@RequestBody Map<String, Object> loginParams);
    
    // DIFY内部API - 获取当前登录状态
    @GetMapping(value = "/console/api/login/status", 
                 produces = MediaType.APPLICATION_JSON_VALUE)
    Map<String, Object> checkLoginStatus(@RequestHeader(value = "Cookie", required = false) String cookie);
}
