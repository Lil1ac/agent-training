package com.agent.training.lab.standard.dto;

import lombok.Data;

@Data
public class UploadFileResponseDTO {
    private String id;

    public UploadFileResponseDTO(String id) {
        this.id = id;
    }
}
