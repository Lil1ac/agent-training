package com.agent.training.user.dto;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

@Data
public class UserListResponse implements Serializable {
    private List<UserDTO> list;
    private long total;

    public UserListResponse(List<UserDTO> list, long total) {
        this.list = list;
        this.total = total;
    }
}
