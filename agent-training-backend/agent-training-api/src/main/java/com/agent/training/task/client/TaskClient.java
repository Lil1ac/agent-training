package com.agent.training.task.client;

import com.agent.training.common.config.FeignInnerConfig;
import com.agent.training.task.dto.TaskDTO;
import com.agent.training.task.dto.TaskListDTO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@FeignClient(name = "agent-service-task", contextId = "taskClient", path = "/api/task", configuration = FeignInnerConfig.class)
public interface TaskClient {

    @GetMapping("/list")
    List<TaskListDTO> getTaskList();

    @GetMapping("/{id}")
    TaskDTO getTaskById(@PathVariable("id") UUID id);

    @PostMapping("/batch")
    List<TaskDTO> getTasksByIds(@RequestBody List<UUID> ids);

    @PostMapping("/create")
    TaskDTO createTask(@RequestBody TaskDTO task);

    @PutMapping("/{id}")
    TaskDTO updateTask(@PathVariable("id") UUID id, @RequestBody TaskDTO task);

    @DeleteMapping("/{id}")
    Boolean deleteTask(@PathVariable("id") UUID id);
}
