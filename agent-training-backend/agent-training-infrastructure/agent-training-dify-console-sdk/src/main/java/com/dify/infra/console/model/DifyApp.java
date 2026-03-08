package com.dify.infra.console.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;
import java.util.List;

@Data   
@JsonIgnoreProperties(ignoreUnknown = true)
public class DifyApp {
    private String id;
    private String name;
    private String mode;
    private String icon;
    private String icon_background;
    private List<Object> tags;
    private Integer max_active_requests;
    private Long created_at;
}

