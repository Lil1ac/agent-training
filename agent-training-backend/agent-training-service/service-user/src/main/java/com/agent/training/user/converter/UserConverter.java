package com.agent.training.user.converter;

import com.agent.training.user.dto.AuditLogDTO;
import com.agent.training.user.dto.UserDTO;
import com.agent.training.user.entity.AuditLog;
import com.agent.training.user.entity.User;
import org.springframework.stereotype.Component;

@Component
public class UserConverter {

    public UserDTO toDTO(User user) {
        if (user == null) {
            return null;
        }
        UserDTO dto = new UserDTO();
        dto.setId(user.getId());
        dto.setUsername(user.getUsername());
        dto.setEmail(user.getEmail());
        dto.setAvatar(user.getAvatar());
        dto.setRole(user.getRole());
        dto.setCreatedAt(user.getCreatedAt());
        dto.setUpdatedAt(user.getUpdatedAt());
        dto.setExternalId(user.getExternalId());
        dto.setExternalType(user.getExternalType());
        return dto;
    }

    public User toEntity(UserDTO dto) {
        if (dto == null) {
            return null;
        }
        User user = new User();
        user.setId(dto.getId());
        user.setUsername(dto.getUsername());
        user.setPassword(dto.getPassword());
        user.setEmail(dto.getEmail());
        user.setAvatar(dto.getAvatar());
        user.setRole(dto.getRole());
        user.setCreatedAt(dto.getCreatedAt());
        user.setUpdatedAt(dto.getUpdatedAt());
        user.setExternalId(dto.getExternalId());
        user.setExternalType(dto.getExternalType());
        return user;
    }

    public AuditLogDTO toDTO(AuditLog log) {
        if (log == null) {
            return null;
        }
        AuditLogDTO dto = new AuditLogDTO();
        dto.setId(log.getId());
        dto.setOperatorId(log.getOperatorId());
        dto.setAction(log.getAction());
        dto.setTargetId(log.getTargetId());
        dto.setSummary(log.getSummary());
        dto.setIp(log.getIp());
        dto.setCreatedAt(log.getCreatedAt());
        return dto;
    }
}
