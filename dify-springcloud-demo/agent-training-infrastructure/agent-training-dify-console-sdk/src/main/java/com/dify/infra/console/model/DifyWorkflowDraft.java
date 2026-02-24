package com.dify.infra.console.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;
import java.util.Map;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class DifyWorkflowDraft {
    private String id;
    private Map<String, Object> graph;
    private Map<String, Object> features;
    private Long created_at;
    private Long updated_at;
    private Object created_by;
    private Object updated_by;
    private String hash;
}

