package com.dify.infra.app.workflow.files.client;

import com.dify.infra.app.workflow.files.dto.UploadFileResponse;
import com.dify.infra.app.workflow.files.manager.DifyAppFilesManager;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/**
 * Dify 发布态应用文件 Client（service-api）。
 * <p>
 * 上传文件并在执行 Workflow 时通过 inputs 引用（upload_file_id）。user 需与后续 run 请求一致。
 * </p>
 *
 * @see com.dify.infra.app.workflow.files.dto.UploadFileResponse
 * @see com.dify.infra.app.workflow.run.dto.WorkflowInputFile
 */
@Component
public class DifyAppFilesClient {

    private final DifyAppFilesManager filesManager;

    public DifyAppFilesClient(DifyAppFilesManager filesManager) {
        this.filesManager = filesManager;
    }

    /**
     * 上传文件（阻塞）。
     * 对应 API：POST /v1/files/upload，multipart/form-data（file + user）。
     *
     * @param appApiKey   发布态应用 API Key
     * @param fileResource 文件资源（如 FileSystemResource、ByteArrayResource）
     * @param user         用户标识，需与后续 run Workflow 时的 user 一致
     * @return 文件 id、name、size、extension、mime_type 等；id 用于 inputs 中的 upload_file_id
     */
    public UploadFileResponse uploadFileBlocking(String appApiKey, Resource fileResource, String user) {
        return filesManager.uploadFile(appApiKey, fileResource, user).block();
    }
}
