package com.agent.training.lab.core.evaluation;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.task.dto.PracticeTrial;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PracticeTrialService {
    private final GenericEvaluationRunner runner;
    private final PracticeProbes probes;
    private final ObjectMapper json;

    /** 仅接受 Task 已冻结的题库草稿，不建立学生进度、提交单或可订阅的执行轨迹。 */
    public PracticeTrial.Answer run(PracticeTrial.Request request) {
        var config = request.config();
        if (request.teacherId() == null || request.graph() == null || config == null || config.practice() == null
                || !config.enabled() || config.cases().size() > 12 || request.index() < 0 || request.index() >= config.cases().size())
            throw new BusinessException(400, "试评请求无效");
        var test = config.cases().get(request.index());
        var work = runner.prepare(request.graph(), config, test, request.teacherId(), UUID.randomUUID(),
                KnowledgeQaEngine.CaseAttempt.preview());
        var result = work.needsJudge() ? runner.grade(work, config, test, request.teacherId()) : work.answer();
        return new PracticeTrial.Answer(json.valueToTree(result),
                probes.test(config, request.index(), request.teacherId(), json.valueToTree(request.graph())));
    }
}
