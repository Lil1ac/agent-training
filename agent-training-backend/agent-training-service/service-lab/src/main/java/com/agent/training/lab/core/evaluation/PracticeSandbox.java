package com.agent.training.lab.core.evaluation;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.lab.common.runtime.student.GradingUsage;
import com.agent.training.lab.common.runtime.student.StudentWorkflowEngine;
import com.agent.training.lab.core.validation.WorkflowResourceAuthorization;
import com.agent.training.task.client.TaskClient;
import com.agent.training.task.dto.PracticeProblem;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;

/** 独立实验只执行学生发来的可见图与输入，不读取判题用例、不生成提交，也不写入正在作答的进度。 */
@Service
@RequiredArgsConstructor
public class PracticeSandbox {
    private final TaskClient tasks;
    private final StudentWorkflowEngine engine;
    private final WorkflowResourceAuthorization authorization;
    private final Semaphore slots = new Semaphore(4);
    private final Set<UUID> busy = ConcurrentHashMap.newKeySet();

    public record Experiment(UUID versionId, Map<String,Object> graph, Map<String,Object> inputs) {}
    public record Result(boolean succeeded, JsonNode outputs, GradingUsage.Snapshot usage) {}

    public Result run(UUID user, UUID taskId, Experiment request) {
        if (request==null || request.graph()==null || request.versionId()==null || request.inputs()==null)
            throw new BusinessException(400,"请提供实验画布和输入");
        var task = tasks.getTaskById(taskId);
        if (task==null || !taskId.equals(task.getId()) || task.getPractice()==null || !"PUBLISHED".equals(task.getPublishStatus())
                || !request.versionId().equals(task.getPublishedVersionId()))
            throw new BusinessException(409,"当前题目版本已失效，请返回题面");
        if (!busy.add(user)) throw new BusinessException(429,"上一次实验仍在执行");
        try {
            if (!slots.tryAcquire()) throw new BusinessException(429,"当前实验数量较多，请稍后再试");
            try {
                authorization.authorize(user,request.graph());
                var frozen=engine.prepareAdmission(user,taskId,request.graph(),new HashMap<>(request.inputs()),false);
                if(frozen.plan().allSteps().size()>20) throw new BusinessException(400,"独立实验最多运行 20 个节点");
                var limits=new PracticeProblem.Settings("LAB","","",java.util.List.of(),null,64,12,24,65000);
                var usage=new GradingUsage(frozen.plan(),limits,true);
                var run=engine.execute(user,frozen,UUID.randomUUID().toString(),Duration.ofSeconds(65),usage);
                engine.verify(user,frozen);
                var output=run.output(frozen.plan().endId());
                return new Result(output!=null,output,usage.snapshot());
            } catch(IllegalArgumentException invalid) {
                throw new BusinessException(400,invalid.getMessage());
            } finally {
                slots.release();
            }
        } finally {
            busy.remove(user);
        }
    }
}
