package com.agent.training.lab.core.controller;

import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.common.model.ApiResponse;
import com.agent.training.lab.core.trial.KnowledgeTrial;
import com.agent.training.lab.core.trial.KnowledgeTrialService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** 自由实验专用入口。学生不能提交教师用例、任意节点产物或运行身份。 */
@RestController
@RequestMapping("/api/lab/experiment/knowledge-qa/trials")
public class ExperimentTrialController {
    private final KnowledgeTrialService trials;
    private final boolean enabled;

    public ExperimentTrialController(KnowledgeTrialService trials,
                                     @Value("${workflow.knowledge-trials.enabled:false}") boolean enabled,
                                     @Value("${workflow.knowledge-trials.experiment-enabled:false}") boolean experiment) {
        this.trials = trials;
        this.enabled = enabled && experiment;
    }

    @GetMapping("/enabled")
    public ResponseEntity<ApiResponse<Boolean>> enabled() {
        RequestIdentity.current().self(null);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.success(enabled));
    }

    @PostMapping("/{taskId}/{versionId}")
    public ResponseEntity<ApiResponse<KnowledgeTrial.Result>> run(@PathVariable UUID taskId, @PathVariable UUID versionId,
                                                                 @RequestBody KnowledgeTrial.Request request) {
        if (!enabled) return ResponseEntity.notFound().build();
        var experiment = new KnowledgeTrial.Experiment(taskId, versionId);
        var result = trials.run(RequestIdentity.current().self(null), experiment, request);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.success(result));
    }

    @PostMapping("/{taskId}/{versionId}/result")
    public ResponseEntity<ApiResponse<KnowledgeTrial.Result>> lookup(@PathVariable UUID taskId, @PathVariable UUID versionId,
                                                                    @RequestBody KnowledgeTrial.Request request) {
        if (!enabled) return ResponseEntity.notFound().build();
        var experiment = new KnowledgeTrial.Experiment(taskId, versionId);
        var result = trials.lookup(RequestIdentity.current().self(null), experiment, request);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.success(result));
    }

    @PostMapping("/{taskId}/{versionId}/resume")
    public ResponseEntity<ApiResponse<KnowledgeTrial.Result>> resume(@PathVariable UUID taskId, @PathVariable UUID versionId,
                                                                    @RequestBody KnowledgeTrial.Request request) {
        if (!enabled) return ResponseEntity.notFound().build();
        var experiment = new KnowledgeTrial.Experiment(taskId, versionId);
        var result = trials.resume(RequestIdentity.current().self(null), experiment, request);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.success(result));
    }
}
