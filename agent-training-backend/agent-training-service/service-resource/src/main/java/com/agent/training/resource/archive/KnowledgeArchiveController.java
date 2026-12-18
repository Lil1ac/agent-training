package com.agent.training.resource.archive;

import com.agent.training.common.annotation.RequireAdmin;
import com.agent.training.common.constant.RoleConstants;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.model.PageResult;
import com.agent.training.common.utils.JwtUtils;
import com.agent.training.resource.service.StudentKnowledgeDatasetService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

@RestController
@RequestMapping("/api/knowledge/archive")
@RequiredArgsConstructor
public class KnowledgeArchiveController {
    private final KnowledgeDocumentArchive archive;
    private final StudentKnowledgeDatasetService studentDatasets;
    private final JwtUtils jwt;

    @GetMapping
    @RequireAdmin
    public PageResult<KnowledgeDocumentArchive.DocumentItem> list(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        requireAdmin(auth);
        return archive.list(keyword, Math.max(1, page), Math.min(Math.max(1, size), 100));
    }

    @GetMapping("/datasets/{datasetId}/documents/{documentId}/original")
    public ResponseEntity<ByteArrayResource> original(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @PathVariable String datasetId, @PathVariable String documentId) {
        String token = accessToken(auth);
        String role = jwt.getAccessTokenRole(token);
        if (!RoleConstants.isAdmin(role)) {
            if (!RoleConstants.isTeacher(role) && !RoleConstants.ROLE_STUDENT.equalsIgnoreCase(role)) {
                return ResponseEntity.status(403).build();
            }
            try {
                studentDatasets.assertReadable(jwt.getUserIdFromToken(token), datasetId);
            } catch (BusinessException | IllegalArgumentException ex) {
                return ResponseEntity.status(403).build();
            }
        }
        return archive.original(datasetId, documentId)
                .map(file -> ResponseEntity.ok()
                        .cacheControl(CacheControl.noStore())
                        .header("X-Content-Type-Options", "nosniff")
                        .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                                .filename(file.fileName().replaceAll("[\\p{Cntrl}]", "_"), StandardCharsets.UTF_8)
                                .build().toString())
                        .contentType(MediaType.APPLICATION_OCTET_STREAM)
                        .contentLength(file.contents().length)
                        .body(new ByteArrayResource(file.contents())))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    private void requireAdmin(String auth) {
        if (!RoleConstants.isAdmin(jwt.getAccessTokenRole(accessToken(auth)))) {
            throw new BusinessException(403, "需要管理员权限");
        }
    }

    private String accessToken(String auth) {
        return auth != null && auth.startsWith("Bearer ") ? auth.substring("Bearer ".length()) : null;
    }
}
