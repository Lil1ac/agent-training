package com.dify.infra.app.chat.message.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * 聊天消息中的文件项（发送消息时 inputs 或 files 使用）。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class ChatInputFile {

    /** 类型：document / image / audio / video / custom。 */
    private String type;

    @JsonProperty("transfer_method")
    private String transferMethod;

    /** 文件地址（transfer_method=remote_url 时）。 */
    private String url;

    @JsonProperty("upload_file_id")
    private String uploadFileId;
}
