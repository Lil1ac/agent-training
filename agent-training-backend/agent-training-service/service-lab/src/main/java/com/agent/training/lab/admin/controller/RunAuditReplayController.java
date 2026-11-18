package com.agent.training.lab.admin.controller;

import com.agent.training.common.annotation.RequireAdmin;
import com.agent.training.lab.common.runtime.WorkflowRunStore;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
@RequireAdmin
@RequiredArgsConstructor
public class RunAuditReplayController {
    private final WorkflowRunStore store;

    @PostMapping("/api/lab/admin/run-audits/{id}/replay")
    public boolean replay(@PathVariable UUID id) {
        return store.replayAudit(id);
    }
}
