package com.agent.training.dify.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

/** 平台导入任务只需要应用标识、名称和模式，不向跨服务契约泄漏 SDK 实现类型。 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class DifyAppSummary {
    private String id;
    private String name;
    private String mode;
}
