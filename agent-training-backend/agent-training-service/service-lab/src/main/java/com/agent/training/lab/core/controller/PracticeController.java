package com.agent.training.lab.core.controller;

import com.agent.training.common.annotation.RequireTeacher;
import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.common.model.PageResult;
import com.agent.training.lab.core.evaluation.PracticeService;
import com.agent.training.lab.core.evaluation.PracticeStore;
import com.agent.training.lab.core.evaluation.PracticeWorkspace;
import com.agent.training.lab.core.evaluation.PracticeSandbox;
import com.agent.training.task.client.TaskClient;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/lab/practice")
@RequiredArgsConstructor
public class PracticeController {
    private final PracticeService service;
    private final PracticeStore store;
    private final TaskClient tasks;
    private final PracticeWorkspace workspace;
    private final PracticeSandbox sandbox;

    @PostMapping("/{taskId}/sandbox")
    public PracticeSandbox.Result sandbox(@PathVariable UUID taskId, @RequestBody PracticeSandbox.Experiment experiment) {
        return sandbox.run(self(),taskId,experiment);
    }

    @GetMapping("/{taskId}/drafts/{source}")
    public PracticeWorkspace.Edit draft(@PathVariable UUID taskId, @PathVariable String source,
                                        @RequestParam UUID versionId) {
        return workspace.read(self(), taskId, versionId, source);
    }

    @PutMapping("/{taskId}/drafts/{source}")
    public PracticeWorkspace.Revision save(@PathVariable UUID taskId, @PathVariable String source,
                                           @RequestBody PracticeWorkspace.Edit edit) {
        return workspace.save(self(), taskId, source, edit);
    }

    @GetMapping("/favorites")
    public List<PracticeWorkspace.Star> favorites() {
        return workspace.favorites(self());
    }

    @PutMapping("/favorites/{taskId}")
    public PracticeWorkspace.Star toggle(@PathVariable UUID taskId, @RequestBody PracticeWorkspace.Toggle change) {
        return workspace.star(self(), taskId, change);
    }

    @ModelAttribute
    public void privateData(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
    }

    @PostMapping("/{taskId}/submit")
    public UUID submit(@PathVariable UUID taskId, @RequestBody PracticeService.Answer answer) {
        return service.submit(self(), taskId, answer);
    }

    @PostMapping("/{taskId}/samples/{index}")
    public PracticeService.Outcome sample(@PathVariable UUID taskId, @PathVariable int index,
                                           @RequestBody PracticeService.Answer answer) {
        return service.sample(self(), taskId, index, answer);
    }

    @GetMapping("/history")
    public PageResult<PracticeStore.Attempt> history(@RequestParam(required = false) UUID taskId,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int pageSize) {
        return store.history(self(), taskId, page, pageSize);
    }

    @GetMapping("/history/{id}")
    public PracticeService.Report report(@PathVariable UUID id) {
        return service.report(self(), id);
    }

    @GetMapping("/progress")
    public List<PracticeStore.Progress> progress() {
        return store.progress(self());
    }

    @GetMapping("/standings")
    public PageResult<PracticeStore.Standing> standings(@RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "30") int pageSize) {
        return store.standings(self(), tasks.getPracticeVersions(), page, pageSize);
    }

    /** 与已有教师交卷管理使用相同授权，只按题目读取，个人查询始终由 self 限定。 */
    @RequireTeacher
    @GetMapping("/teacher/{taskId}")
    public PageResult<PracticeStore.Attempt> teacher(@PathVariable UUID taskId,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "50") int pageSize) {
        return store.history(null, taskId, page, pageSize);
    }

    @RequireTeacher
    @GetMapping("/teacher/{taskId}/cases")
    public List<PracticeStore.CaseStats> cases(@PathVariable UUID taskId) {
        return store.caseStats(taskId);
    }

    private static UUID self() {
        return RequestIdentity.current().self(null);
    }
}
