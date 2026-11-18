package com.agent.training.dify.controller;

import com.agent.training.dify.dto.KnowledgeAccessRequest;
import com.agent.training.dify.service.DifyAppService;
import com.agent.training.dify.service.StudentKnowledgeDatasetService;
import com.dify.infra.console.model.DifyApp;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** 内部入口统一验证服务令牌；学生无法通过这个入口指定其他用户来授权。 */
@RestController
@RequestMapping("/internal")
@RequiredArgsConstructor
public class InternalResourceController {
    private final DifyAppService apps;
    private final StudentKnowledgeDatasetService datasets;

    @GetMapping("/apps/app-list")
    public List<DifyApp> getAppList() {
        return apps.getAppList();
    }

    @PostMapping("/knowledge/authorize")
    public Boolean authorize(@RequestBody @Valid KnowledgeAccessRequest request) {
        datasets.assertReadableBatch(request.userId(), request.datasetIds());
        return true;
    }
}
