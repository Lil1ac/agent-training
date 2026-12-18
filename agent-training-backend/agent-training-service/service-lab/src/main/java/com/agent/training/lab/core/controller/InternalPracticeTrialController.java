package com.agent.training.lab.core.controller;

import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.lab.core.evaluation.PracticeTrialService;
import com.agent.training.task.client.PracticeTrialClient;
import com.agent.training.task.dto.PracticeTrial;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/practice-authoring")
@RequiredArgsConstructor
public class InternalPracticeTrialController implements PracticeTrialClient {
    private final PracticeTrialService service;

    @Override
    @PostMapping("/trial")
    public PracticeTrial.Answer trial(@RequestBody PracticeTrial.Request request) {
        if (!"agent-service-task".equals(RequestIdentity.current().serviceName())) {
            throw new BusinessException(403, "仅任务服务可以发起后台试评");
        }
        return service.run(request);
    }
}
