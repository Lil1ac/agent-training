package com.dify.infra.app.workflow.run.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * Workflow 输入中的文件变量项（service-api）。
 * <p>
 * 用于 run 请求的 inputs 里：某变量为文件列表时，值为 List&lt;WorkflowInputFile&gt;。
 * 先通过 {@link com.dify.infra.app.workflow.files.client.DifyAppFilesClient#uploadFileBlocking} 上传得到 id，再设 transfer_method=local_file、upload_file_id=id。
 * </p>
 */
@Data
public class WorkflowInputFile {

    /** 类型：document / image / audio / video / custom。 */
    private String type;

    /** 传递方式：remote_url（用 url）或 local_file（用 upload_file_id，即上传返回的 id）。 */
    @JsonProperty("transfer_method")
    private String transferMethod;

    /** 文件地址（仅当 transfer_method=remote_url 时使用）。 */
    private String url;

    /** 上传文件 ID（仅当 transfer_method=local_file 时使用，来自 DifyAppFilesClient 上传结果）。 */
    @JsonProperty("upload_file_id")
    private String uploadFileId;
}
