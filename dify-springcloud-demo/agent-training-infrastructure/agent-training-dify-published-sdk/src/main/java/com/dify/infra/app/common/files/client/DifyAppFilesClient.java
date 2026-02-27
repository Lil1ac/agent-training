package com.dify.infra.app.common.files.client;

import com.dify.infra.app.common.files.dto.UploadFileResponse;
import com.dify.infra.app.common.files.manager.DifyAppFilesManager;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/**
 * Dify 发布态应用文件 Client（service-api），Workflow 与 Chatflow 共用。仅暴露阻塞方法。
 * <p>
 * 上传文件并在执行 Workflow 时通过 inputs 引用（upload_file_id），或在 Chatflow 发送消息时通过 files 引用。user 需与后续 run/chat 请求一致。
 * </p>
 *
 * @see com.dify.infra.app.common.files.dto.UploadFileResponse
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
     * @param appApiKey    发布态应用 API Key
     * @param fileResource 文件资源（如 FileSystemResource、ByteArrayResource）
     * @param user         用户标识，需与后续 run Workflow 或 chat 时的 user 一致
     * @return 文件 id、name、size、extension、mime_type 等；id 用于 inputs 中的 upload_file_id 或 chat files
     */
    public UploadFileResponse uploadFileBlocking(String appApiKey, Resource fileResource, String user) {
        return filesManager.uploadFile(appApiKey, fileResource, user).block();
    }

    /**
     * 文件预览或下载（阻塞）。对应 API：GET /v1/files/{file_id}/preview。
     *
     * @param appApiKey    发布态应用 API Key
     * @param fileId       文件 ID
     * @param asAttachment 是否作为附件下载
     * @return 文件二进制内容
     */
    public byte[] previewFileBlocking(String appApiKey, String fileId, boolean asAttachment) {
        return filesManager.previewFile(appApiKey, fileId, asAttachment).block();
    }
}
