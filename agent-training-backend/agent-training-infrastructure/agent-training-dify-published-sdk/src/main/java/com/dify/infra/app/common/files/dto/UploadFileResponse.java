package com.dify.infra.app.common.files.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * 上传文件响应（service-api）。
 * <p>
 * 对应 API：POST /v1/files/upload。返回的 id 用于 run 请求 inputs 中的文件变量（transfer_method=local_file, upload_file_id=id），
 * 或 Chatflow 发送消息时的 files 项。
 * </p>
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class UploadFileResponse {

    /** 文件 ID，run 时 inputs 里文件变量填此值（transfer_method=local_file, upload_file_id=id）。 */
    private String id;

    private String name;

    private Long size;

    private String extension;

    @JsonProperty("mime_type")
    private String mimeType;

    @JsonProperty("created_by")
    private String createdBy;

    @JsonProperty("created_at")
    private Long createdAt;
}
