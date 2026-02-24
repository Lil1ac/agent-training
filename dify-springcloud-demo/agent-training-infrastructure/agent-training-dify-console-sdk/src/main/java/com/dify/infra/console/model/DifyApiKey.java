package com.dify.infra.console.model;

import lombok.Data;

@Data
public class DifyApiKey {
    private String id;
    private String type;
    private String token;
    private Long created_at;
}

