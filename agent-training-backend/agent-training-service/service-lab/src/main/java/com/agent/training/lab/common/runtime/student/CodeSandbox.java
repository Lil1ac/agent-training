package com.agent.training.lab.common.runtime.student;

import com.agent.training.common.workflow.plan.SandboxCode;
import com.agent.training.lab.common.runtime.dag.WorkflowDag;
import com.agent.training.runner.RunnerClient;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

import static com.agent.training.lab.common.runtime.dag.WorkflowDag.*;

/** 用部署版本绑定运行单。认证凭据不参与图、事件和幂等摘要。 */
@Component
public final class CodeSandbox {
    private final RunnerClient runner;
    private final String binding;

    public CodeSandbox(@Value("${workflow.sandbox.url:}") String url,
                       @Value("${workflow.sandbox.token:}") String token,
                       @Value("${workflow.sandbox.revision:1}") String revision) {
        runner = new RunnerClient(url, token);
        binding = WorkflowDag.fingerprint("sandbox/1", url, revision);
    }

    public List<String> languages() {
        return runner.configured() ? SandboxCode.LANGUAGES : List.of();
    }

    String resolve(SandboxCode code) {
        if (!languages().contains(code.language())) {
            throw new IllegalArgumentException("平台未配置代码执行服务，请联系管理员或改用数值表达式");
        }
        return WorkflowDag.fingerprint(binding, code.language());
    }

    JsonNode execute(ObjectMapper json, SandboxCode code, String revision, Map<String, JsonNode> upstream) {
        if (!resolve(code).equals(revision)) throw new NodeFailure(Status.FAILED, Problem.SCRIPT_DISABLED);
        byte[] raw;
        try {
            raw = json.writeValueAsBytes(json.createObjectNode().put("code", code.code())
                    .set("inputs", code.inputs(upstream)));
        } catch (JsonProcessingException | IllegalArgumentException invalid) {
            throw new NodeFailure(Status.FAILED, Problem.SCRIPT_INPUT);
        }
        try {
            return code.validate(runner.script(code.language(), raw));
        } catch (IllegalArgumentException invalid) {
            throw new NodeFailure(Status.FAILED, Problem.SCRIPT_OUTPUT);
        } catch (RunnerClient.Failure failure) {
            int line = failure.line() <= code.code().lines().count() ? failure.line() : 0;
            throw switch (failure.problem()) {
                case CAPACITY -> new NodeFailure(Status.BUSY);
                case UNKNOWN -> new NodeFailure(Status.UNKNOWN);
                case DISABLED -> new NodeFailure(Status.UNSUPPORTED, Problem.SCRIPT_DISABLED);
                case INPUT_LIMIT -> new NodeFailure(Status.FAILED, Problem.SCRIPT_INPUT);
                case DEADLINE -> new NodeFailure(Status.FAILED, Problem.SCRIPT_DEADLINE);
                case OUTPUT_LIMIT -> new NodeFailure(Status.FAILED, Problem.SCRIPT_LIMIT);
                case OUTPUT -> new NodeFailure(Status.FAILED, Problem.SCRIPT_OUTPUT);
                case SYNTAX -> new NodeFailure(Status.FAILED, Problem.SCRIPT_SYNTAX, line);
                case ENTRY -> new NodeFailure(Status.FAILED, Problem.SCRIPT_ENTRY);
                case SCRIPT, DOCUMENT -> new NodeFailure(Status.FAILED, Problem.SCRIPT_FAILED, line);
            };
        }
    }
}
