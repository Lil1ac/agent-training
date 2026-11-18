package com.agent.training.dify.model;

import com.agent.training.common.annotation.RequireAdmin;
import com.agent.training.common.constant.RoleConstants;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.utils.JwtUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping({"/api/models/catalog", "/api/lab/model-catalog"})
@RequiredArgsConstructor
public class WorkflowModelCatalogController {
    private final WorkflowModelCatalog catalog;
    private final JwtUtils jwtUtils;

    @GetMapping("/{type}")
    public WorkflowModelCatalog.Catalog get(@PathVariable("type") String type) {
        return catalog.get(type);
    }

    @RequireAdmin
    @PutMapping("/{type}/default")
    public void setDefault(@PathVariable("type") String type,
                           @RequestBody WorkflowModelCatalog.Selection selection,
                           @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        // 资源服务也校验访问令牌，直接访问服务端口时不能仅凭角色请求头写入。
        String role = authorization != null && authorization.startsWith("Bearer ")
                ? jwtUtils.getAccessTokenRole(authorization.substring("Bearer ".length()))
                : null;
        if (!RoleConstants.isAdmin(role)) {
            throw new BusinessException(403, "需要管理员权限");
        }
        catalog.setDefault(type, selection);
    }
}
