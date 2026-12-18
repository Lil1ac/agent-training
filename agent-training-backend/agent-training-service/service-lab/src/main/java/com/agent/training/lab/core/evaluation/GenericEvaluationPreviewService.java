package com.agent.training.lab.core.evaluation;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.task.client.TaskClient;
import com.agent.training.task.dto.GenericGradingPreview;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class GenericEvaluationPreviewService {
    private final TaskClient tasks;
    private final GenericEvaluationRunner runner;

    public MeetingNotesEvaluation.Case preview(UUID taskId, UUID teacher, GenericGradingPreview.Request request) {
        var draft = tasks.prepareGenericGradingPreview(taskId, request);
        try {
            // 使用教师身份授权资源，以临时任务作用域回放。此路径没有评测单、交卷或运行记录写入。
            var result = runner.preview(draft.graph(), draft.config(), teacher, UUID.randomUUID());
            if (draft.receipt() != null) {
                tasks.completePracticeTrial(taskId, new GenericGradingPreview.Completion(draft.receipt(),
                        result.status() == MeetingNotesEvaluation.Status.PASSED));
            }
            return result;
        } catch (MeetingNotesEvaluationRunner.CapacityUnavailable busy) {
            throw new BusinessException(429, "运行服务正在处理其他请求，请稍后试判");
        }
    }
}
