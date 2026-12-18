package com.agent.training.resource.nativeflow;

import com.agent.training.common.exception.BusinessException;
import com.agent.training.workflow.client.NodeRuntimeClient;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.function.Supplier;

@RestController
@RequiredArgsConstructor
@RequestMapping("/internal/workflow/nodes")
public class NativeNodeController implements NodeRuntimeClient {
    private final DirectModelClient models;
    private final NativeSearch retrieval;
    private final WorkflowAttachments attachments;

    @Override
    @PostMapping("/complete")
    public Response<Completion> complete(@RequestBody Prompt request) {
        return invoke(() -> models.complete(request));
    }

    @Override
    @PostMapping("/attachment/upload")
    public Response<java.util.UUID> upload(@RequestBody Upload request) {
        return invoke(() -> attachments.upload(request));
    }

    @Override
    @PostMapping("/attachment/read")
    public Response<String> attachment(@RequestBody Attachment request) {
        return invoke(() -> attachments.resolve(request.actor(), request.task(), request.id()));
    }

    @Override
    @PostMapping("/document")
    public Response<String> document(@RequestBody Document request) {
        return invoke(() -> retrieval.document(request));
    }

    @Override
    @PostMapping("/search")
    public Response<List<Passage>> search(@RequestBody Query query) {
        return invoke(() -> retrieval.search(query));
    }

    private <T> Response<T> invoke(Supplier<T> request) {
        // 服务令牌只证明来源，节点调用权另外限定在负责教学运行的 Lab。
        if (!"agent-service-lab".equals(com.agent.training.common.auth.RequestIdentity.current().serviceName())) {
            throw new BusinessException(403, "仅允许 Lab 调用节点能力");
        }
        try {
            return new Response<>(State.OK, request.get());
        } catch (DirectModelClient.Busy busy) {
            return new Response<>(State.BUSY, null);
        } catch (BusinessException | IllegalArgumentException rejected) {
            return new Response<>(State.REJECTED, null);
        } catch (RuntimeException unknown) {
            // 连接中断可能发生在上游已执行之后。禁止传播供应商报文或把未确认状态标为可安全重放。
            return new Response<>(State.UNKNOWN, null);
        }
    }
}
