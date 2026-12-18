package com.agent.training.lab.core.controller;

import com.agent.training.common.annotation.RequireTeacher;
import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.common.model.ApiResponse;
import com.agent.training.lab.core.trial.KnowledgeTrial;
import com.agent.training.lab.core.trial.KnowledgeTrialService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RequireTeacher
@RestController
@RequestMapping("/api/lab/knowledge-qa/trials")
public class KnowledgeTrialController {
    private final KnowledgeTrialService trials;
    private final boolean enabled;

    public KnowledgeTrialController(KnowledgeTrialService trials,
                                    @Value("${workflow.knowledge-trials.enabled:false}") boolean enabled) {
        this.trials = trials;
        this.enabled = enabled;
    }

    @GetMapping("/enabled")
    public ResponseEntity<ApiResponse<Boolean>> enabled() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.success(enabled));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<KnowledgeTrial.Result>> run(@RequestBody KnowledgeTrial.Request request) {
        if (!enabled) return ResponseEntity.notFound().build();
        var result = trials.run(RequestIdentity.current().self(null), request);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.success(result));
    }

    @PostMapping("/result")
    public ResponseEntity<ApiResponse<KnowledgeTrial.Result>> lookup(@RequestBody KnowledgeTrial.Request request) {
        if (!enabled) return ResponseEntity.notFound().build();
        var result = trials.lookup(RequestIdentity.current().self(null), request);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.success(result));
    }

    @PostMapping("/resume")
    public ResponseEntity<ApiResponse<KnowledgeTrial.Result>> resume(@RequestBody KnowledgeTrial.Request request) {
        if (!enabled) return ResponseEntity.notFound().build();
        var result = trials.resume(RequestIdentity.current().self(null), null, request);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.success(result));
    }
}
