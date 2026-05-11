package com.agent.training.user.converter;

import com.agent.training.user.dto.AuditLogDTO;
import com.agent.training.user.dto.UserDTO;
import com.agent.training.user.entity.AuditLog;
import com.agent.training.user.entity.User;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class UserConverterTest {

    private final UserConverter converter = new UserConverter();

    @Test
    void convertsUserToDtoWithoutPassword() {
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setUsername("teacher");
        user.setPassword("secret");
        user.setEmail("teacher@example.com");
        user.setAvatar("avatar.png");
        user.setRole("ADMIN");
        user.setExternalId("external-1");
        user.setExternalType("shui_shan");

        UserDTO dto = converter.toDTO(user);

        assertThat(dto.getId()).isEqualTo(user.getId());
        assertThat(dto.getUsername()).isEqualTo("teacher");
        assertThat(dto.getPassword()).isNull();
        assertThat(dto.getExternalId()).isEqualTo("external-1");
        assertThat(dto.getExternalType()).isEqualTo("shui_shan");
    }

    @Test
    void convertsDtoToEntityForRegistration() {
        UserDTO dto = new UserDTO();
        dto.setUsername("student");
        dto.setPassword("plain");
        dto.setEmail("student@example.com");
        dto.setRole("USER");

        User user = converter.toEntity(dto);

        assertThat(user.getUsername()).isEqualTo("student");
        assertThat(user.getPassword()).isEqualTo("plain");
        assertThat(user.getEmail()).isEqualTo("student@example.com");
        assertThat(user.getRole()).isEqualTo("USER");
    }

    @Test
    void convertsAuditLogToDto() {
        OffsetDateTime createdAt = OffsetDateTime.parse("2026-05-11T12:00:00+08:00");
        AuditLog log = new AuditLog();
        log.setId(7L);
        log.setOperatorId(UUID.randomUUID());
        log.setAction("publish_task");
        log.setTargetId("task-1");
        log.setSummary("发布任务");
        log.setIp("127.0.0.1");
        log.setCreatedAt(createdAt);

        AuditLogDTO dto = converter.toDTO(log);

        assertThat(dto.getId()).isEqualTo(7L);
        assertThat(dto.getOperatorId()).isEqualTo(log.getOperatorId());
        assertThat(dto.getAction()).isEqualTo("publish_task");
        assertThat(dto.getTargetId()).isEqualTo("task-1");
        assertThat(dto.getSummary()).isEqualTo("发布任务");
        assertThat(dto.getIp()).isEqualTo("127.0.0.1");
        assertThat(dto.getCreatedAt()).isEqualTo(createdAt);
    }
}
