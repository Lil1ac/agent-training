package com.agent.training.resource.controller;

import com.agent.training.resource.dto.KnowledgeAccessRequest;
import com.agent.training.resource.service.StudentKnowledgeDatasetService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/** 内部入口统一验证服务令牌；学生无法通过这个入口指定其他用户来授权。 */
@RestController
@RequestMapping("/internal")
@RequiredArgsConstructor
public class InternalResourceController {
    private final StudentKnowledgeDatasetService datasets;

    @PostMapping("/knowledge/authorize")
    public Boolean authorize(@RequestBody @Valid KnowledgeAccessRequest request) {
        datasets.assertReadableBatch(request.userId(), request.datasetIds());
        return true;
    }
}
