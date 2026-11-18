package com.agent.training.dify.controller;

import com.agent.training.common.model.PageResult;
import com.agent.training.dify.model.CreateApiKeyRequest;
import com.agent.training.dify.model.CreateAppRequest;
import com.agent.training.dify.model.TestConnectionRequest;
import com.agent.training.dify.service.DifyAppService;
import com.dify.infra.console.model.DifyApiKey;
import com.dify.infra.console.model.DifyApp;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@com.agent.training.common.annotation.RequireTeacher
@RestController
@RequestMapping("/api/app")
@RequiredArgsConstructor
@Slf4j
@Tag(name = "Dify应用管理", description = "Dify应用CRUD与API Key管理")
public class DifyAppManagementController {

    private final DifyAppService difyAppService;

    @Operation(summary = "获取应用列表")
    @GetMapping("/app-list")
    public List<DifyApp> getAppList() {
        log.info("获取应用列表");
        return difyAppService.getAppList();
    }

    @Operation(summary = "分页获取应用列表")
    @GetMapping("/app-list-page")
    public PageResult<DifyApp> getAppListPage(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int pageSize,
            @RequestParam(required = false) String keyword) {
        log.info("获取应用列表分页 page={}, pageSize={}, keyword={}", page, pageSize, keyword);
        return difyAppService.getAppPage(page, pageSize, keyword);
    }

    @Operation(summary = "创建应用")
    @PostMapping("/create")
    public DifyApp createApp(@RequestBody CreateAppRequest request) {
        log.info("创建应用: name={}, mode={}", request.getName(), request.getMode());
        return difyAppService.createApp(request);
    }

    @Operation(summary = "创建API Key")
    @PostMapping("/api-key")
    public DifyApiKey createApiKey(@RequestBody CreateApiKeyRequest request) {
        log.info("创建API Key: appId={}", request.getAppId());
        return difyAppService.createApiKey(request);
    }

    @Operation(summary = "删除应用")
    @DeleteMapping("/{appId}")
    public void deleteApp(@PathVariable String appId) {
        log.info("删除应用: appId={}", appId);
        difyAppService.deleteApp(appId);
    }

    @Operation(summary = "测试Dify连接")
    @PostMapping("/test-connection")
    public Map<String, Object> testConnection(@RequestBody TestConnectionRequest request) {
        log.info("测试连接: endpoint={}", request.getEndpoint());
        return difyAppService.testConnection(request);
    }
}
