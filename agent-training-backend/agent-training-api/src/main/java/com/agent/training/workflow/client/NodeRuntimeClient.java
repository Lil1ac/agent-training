package com.agent.training.workflow.client;

import com.agent.training.common.config.FeignInnerConfig;
import com.agent.training.model.dto.PlatformModelBinding;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 资源服务只接收经过验证的主体和结构化输入。供应商密钥与网络配置不会进入 Lab。 */
@FeignClient(name = "agent-service-resource", contextId = "nodeRuntimeClient",
        path = "/internal/workflow/nodes", configuration = FeignInnerConfig.class)
public interface NodeRuntimeClient {
    /** 仅由受信的服务调用点指定，不从画布、用户请求头或模型参数透传。 */
    enum Workload { INTERACTIVE, GRADING, INDEX }
    /** 约束解码由服务端调用类型决定，接收后仍需校验领域语义与证据。 */
    record OutputContract(Kind kind, List<String> codes, List<String> evidenceIds, String practiceProfile) {
        public enum Kind { TEXT, OBJECT, JUDGMENTS, PRACTICE }
        public OutputContract(Kind kind, List<String> codes, List<String> evidenceIds) {
            this(kind, codes, evidenceIds, null);
        }

        // 内部服务只传固定的协议名。禁止从工作流、模型响应或教师输入透传自定义解码规则。
        public static OutputContract practice(String profile) {
            return new OutputContract(Kind.PRACTICE, List.of(), List.of(), profile);
        }
        public static final OutputContract TEXT = new OutputContract(Kind.TEXT, List.of(), List.of());
        public static final OutputContract OBJECT = new OutputContract(Kind.OBJECT, List.of(), List.of());

        public static OutputContract judgments(List<String> codes) {
            return new OutputContract(Kind.JUDGMENTS, codes, List.of());
        }

        public OutputContract {
            if (kind == Kind.PRACTICE ? practiceProfile == null || !java.util.Set.of("llm", "json", "semantic",
                    "words", "iteration", "loop", "branch", "branch_lines", "template", "knowledge", "citation", "extract",
                    "dialogue", "team", "environment", "live", "pipeline", "repair_prompt", "environment_room",
                    "environment_order", "environment_stock", "environment_lookup", "environment_travel").contains(practiceProfile)
                    : practiceProfile != null) throw new IllegalArgumentException("未知的出题协议");
            if (kind == null || codes == null || evidenceIds == null
                    || (kind == Kind.JUDGMENTS ? codes.isEmpty() : !codes.isEmpty() || !evidenceIds.isEmpty())
                    || evidenceIds.size() > 512 || evidenceIds.stream().anyMatch(id -> id == null || !id.matches("E[0-9]{3}"))
                    || evidenceIds.stream().distinct().count() != evidenceIds.size()
                    || codes.size() > 12 || codes.stream().anyMatch(c -> c == null || !c.matches("[A-Za-z0-9_-]{1,64}"))
                    || codes.stream().distinct().count() != codes.size()) {
                throw new IllegalArgumentException("模型输出协议和评分项不匹配");
            }
            codes = List.copyOf(codes);
            evidenceIds = List.copyOf(evidenceIds);
        }
    }
    record Message(String role, String content) {}
    record Prompt(UUID actor, PlatformModelBinding model, List<Message> messages, Map<String, Number> parameters,
                  Workload workload, OutputContract contract) {}
    record Query(UUID actor, UUID dataset, String method, String question, int limit,
                 PlatformModelBinding reranker, String expectedRevision, Workload workload) {}
    record Upload(UUID actor, UUID task, String fileName, byte[] bytes) {
        @Override public String toString() { return "Upload[task=" + task + "]"; }
    }
    record Attachment(UUID actor, UUID task, UUID id) {}
    record Document(UUID actor, UUID dataset, UUID document, String revision) {}
    record Passage(UUID datasetId, UUID documentId, UUID segmentId, String text) {}
    record Completion(String text, Long inputTokens, Long outputTokens) {}
    enum State { OK, BUSY, REJECTED, UNKNOWN }
    record Response<T>(State state, T value) {}

    @PostMapping("/complete")
    Response<Completion> complete(@RequestBody Prompt request);

    @PostMapping("/attachment/upload")
    Response<UUID> upload(@RequestBody Upload request);

    @PostMapping("/attachment/read")
    Response<String> attachment(@RequestBody Attachment request);

    @PostMapping("/document")
    Response<String> document(@RequestBody Document request);

    @PostMapping("/search")
    Response<List<Passage>> search(@RequestBody Query request);
}
