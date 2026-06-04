package com.agent.training.dify.dto;

import lombok.Data;

/**
 * 学生上传文档时可选的 Dify 高级处理配置。
 * 未传递的字段由服务端使用稳定默认值补齐。
 */
@Data
public class StudentDocumentUploadOptions {

    private String indexingTechnique;
    private String docForm;
    private String docLanguage;
    private String processRuleMode;

    private Boolean removeExtraSpaces;
    private Boolean removeUrlsEmails;
    private Boolean removeStopwords;

    private String separator;
    private Integer maxTokens;
    private Integer chunkOverlap;

    private String parentMode;
    private String subchunkSeparator;
    private Integer subchunkMaxTokens;
    private Integer subchunkOverlap;
}
