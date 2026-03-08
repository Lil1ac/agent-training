package com.dify.infra.console.response;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class DifyWorkflowSyncResponse {
    private String result;
    private String hash;
    private Long updated_at;
}

