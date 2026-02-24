package com.dify.infra.console.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;
import java.util.Map;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class DifyWorkflowRun {
    private String id;
    private String workflow_id;
    private String status;
    private Map<String, Object> outputs;
    private String error;
    private Double elapsed_time;
    private Integer total_tokens;
    private Integer total_steps;
    private Integer exceptions_count;
    private Long created_at;
    private Long finished_at;
    private Map<String, Object> created_by;
}

