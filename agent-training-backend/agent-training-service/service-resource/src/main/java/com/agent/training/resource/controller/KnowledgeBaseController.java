package com.agent.training.resource.controller;

import com.agent.training.resource.knowledge.view.Dataset;
import com.agent.training.common.model.PageResult;
import com.agent.training.resource.knowledge.view.Document;
import com.fasterxml.jackson.databind.JsonNode;
import com.agent.training.resource.service.KnowledgeBaseService.Query;
import com.agent.training.common.constant.RoleConstants;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.common.utils.JwtUtils;
import com.agent.training.resource.dto.CreateStudentDatasetRequest;
import com.agent.training.resource.dto.StudentDatasetVO;
import com.agent.training.resource.entity.StudentDataset;
import com.agent.training.resource.entity.StudentDatasetDocument;
import com.agent.training.resource.service.KnowledgeBaseService;
import com.agent.training.resource.service.StudentKnowledgeDatasetService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.http.HttpHeaders;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/knowledge")
@RequiredArgsConstructor
@Slf4j
@Tag(name = "知识库管理", description = "知识库数据集、文档、段落查询")
public class KnowledgeBaseController {

    private final KnowledgeBaseService knowledgeBaseService;
    private final StudentKnowledgeDatasetService studentKnowledgeDatasetService;
    private final JwtUtils jwt;
    @GetMapping("/student/upload-formats")
    public java.util.List<String> uploadFormats(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth) {
        verifiedUser(auth, null);
        return studentKnowledgeDatasetService.uploadFormats();
    }

    @GetMapping("/student/datasets/{datasetId}/settings")
    public com.agent.training.resource.dto.KnowledgeSettingsView getSettings(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @PathVariable String datasetId, @RequestParam UUID userId) {
        return studentKnowledgeDatasetService.getSettings(verifiedUser(auth, userId), datasetId);
    }

    @PutMapping("/student/datasets/{datasetId}/settings")
    public void saveSettings(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
                            @PathVariable String datasetId, @RequestParam UUID userId,
                            @RequestBody com.agent.training.resource.dto.KnowledgeDatasetSettings settings) {
        studentKnowledgeDatasetService.saveSettings(verifiedUser(auth, userId), datasetId, settings);
    }

    @PostMapping("/student/datasets/{datasetId}/rebuild")
    public void rebuild(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
                        @PathVariable String datasetId, @RequestParam UUID userId) {
        studentKnowledgeDatasetService.rebuildDataset(verifiedUser(auth, userId), datasetId);
    }

    @PostMapping("/student/datasets/{datasetId}/retry")
    public void retryDataset(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
                             @PathVariable String datasetId, @RequestParam UUID userId) {
        studentKnowledgeDatasetService.retryDataset(verifiedUser(auth, userId), datasetId);
    }

    @PostMapping("/student/datasets/{datasetId}/documents/{documentId}/retry")
    public void retryDocument(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
                             @PathVariable String datasetId, @PathVariable String documentId, @RequestParam UUID userId) {
        studentKnowledgeDatasetService.retryDocument(verifiedUser(auth, userId), datasetId, documentId);
    }

    @Operation(summary = "获取知识库详情")
    @GetMapping("/datasets/{datasetId}")
    public Dataset getDataset(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
                              @PathVariable String datasetId) {
        verifyPreviewIdentity(auth, null, datasetId);
        return knowledgeBaseService.getDataset(datasetId);
    }

    @Operation(summary = "学生可用 Dataset 列表")
    @GetMapping("/student/datasets")
    public List<StudentDatasetVO> listStudentDatasets(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @RequestParam("userId") UUID userId,
            @RequestParam(value = "taskId", required = false) UUID taskId) {
        return studentKnowledgeDatasetService.listAvailableDatasets(verifiedUser(auth, userId), taskId);
    }

    @Operation(summary = "学生创建 Dataset")
    @PostMapping("/student/datasets")
    public StudentDataset createStudentDataset(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @RequestParam("userId") UUID userId,
            @RequestBody CreateStudentDatasetRequest request) {
        UUID owner = verifiedUser(auth, userId);
        if (request.isSharedForGrading() && !com.agent.training.common.auth.RequestIdentity.current().isTeacher()) {
            throw new BusinessException(403, "只有教师可以创建判题共享知识库");
        }
        return studentKnowledgeDatasetService.createDataset(owner, request);
    }

    @Operation(summary = "学生上传 Dataset 文档")
    @PostMapping("/student/datasets/{datasetId}/documents/upload")
    public StudentDatasetDocument uploadStudentDocument(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @PathVariable String datasetId,
            @RequestParam("userId") UUID userId,
            @RequestParam("file") MultipartFile file) {
        return studentKnowledgeDatasetService.uploadDocument(verifiedUser(auth, userId), datasetId, file);
    }

    @Operation(summary = "学生 Dataset 上传记录")
    @GetMapping("/student/datasets/{datasetId}/documents/uploads")
    public List<StudentDatasetDocument> listStudentUploadRecords(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @PathVariable String datasetId,
            @RequestParam("userId") UUID userId) {
        return studentKnowledgeDatasetService.listUploadRecords(verifiedUser(auth, userId), datasetId);
    }

    @Operation(summary = "学生删除自己的 Dataset")
    @DeleteMapping("/student/datasets/{datasetId}")
    public void deleteStudentDataset(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @PathVariable String datasetId,
            @RequestParam("userId") UUID userId) {
        studentKnowledgeDatasetService.deleteDataset(verifiedUser(auth, userId), datasetId);
    }

    @Operation(summary = "学生删除自己 Dataset 中的文档")
    @DeleteMapping("/student/datasets/{datasetId}/documents/{documentId}")
    public void deleteStudentDocument(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @PathVariable String datasetId,
            @PathVariable String documentId,
            @RequestParam("userId") UUID userId) {
        studentKnowledgeDatasetService.deleteDocument(verifiedUser(auth, userId), datasetId, documentId);
    }

    /** 知识库文档列表（只读，供实训中查看知识库内容） */
    @Operation(summary = "获取知识库文档列表")
    @GetMapping("/datasets/{datasetId}/documents")
    public PageResult<Document> listDocuments(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @PathVariable String datasetId,
            @RequestParam(value = "userId", required = false) UUID userId,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "page", required = false) Integer page,
            @RequestParam(value = "size", required = false) Integer size) {
        verifyPreviewIdentity(auth, userId, datasetId);
        return knowledgeBaseService.listDocuments(datasetId, new Query(keyword, page, size));
    }

    /** 文档段落列表（只读，供实训中查看知识库内容） */
    @Operation(summary = "获取文档段落列表")
    @GetMapping("/datasets/{datasetId}/documents/{documentId}/segments")
    public PageResult<JsonNode> listSegments(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String auth,
            @PathVariable String datasetId,
            @PathVariable String documentId,
            @RequestParam(value = "userId", required = false) UUID userId,
            @RequestParam(value = "page", required = false) Integer page,
            @RequestParam(value = "size", required = false) Integer size) {
        verifyPreviewIdentity(auth, userId, datasetId);
        return knowledgeBaseService.listSegments(datasetId, documentId, new Query(null, page, size));
    }

    private UUID verifiedUser(String authorization, UUID userId) {
        var principal = jwt.getAccessPrincipal(accessToken(authorization));
        if (principal == null) throw new BusinessException(401, "请先登录");
        if (userId != null && !userId.equals(principal.userId())) {
            throw new BusinessException(403, "用户身份与知识库请求不匹配");
        }
        return principal.userId();
    }

    private void verifyPreviewIdentity(String authorization, UUID userId, String datasetId) {
        UUID authenticatedUser = verifiedUser(authorization, userId);
        if (!RoleConstants.isAdmin(jwt.getAccessTokenRole(accessToken(authorization)))) {
            // 省略可选 userId 只能省去客户端字段，不能省去资源授权。
            studentKnowledgeDatasetService.assertReadable(authenticatedUser, datasetId);
        }
    }

    private String accessToken(String authorization) {
        return authorization != null && authorization.startsWith("Bearer ")
                ? authorization.substring("Bearer ".length()) : null;
    }
}
