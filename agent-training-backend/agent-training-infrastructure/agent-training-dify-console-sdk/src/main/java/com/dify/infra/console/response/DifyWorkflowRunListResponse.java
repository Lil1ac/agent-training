package com.dify.infra.console.response;

import com.dify.infra.console.model.DifyWorkflowRun;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;
import lombok.Builder;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class DifyWorkflowRunListResponse {
    private List<DifyWorkflowRun> data;
    private Boolean has_more;
    private Integer limit;
    private Integer page;
}

