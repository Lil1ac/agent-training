package com.agent.training.dify.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateAppRequest {
    private String appName;
    private String name;
    private String appMode;
    private String mode;
    private String description;
}
