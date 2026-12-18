package com.agent.training.lab.common.runtime.student;

import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.lab.core.validation.LabTaskAuthorization;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** 普通实训专用。恢复时只读本人当前进度，下一轮仍需走发布版本、资源和父消息校验。 */
@RestController
@RequiredArgsConstructor
public class StudentConversationController {
    private final LabTaskAuthorization authorization;
    private final StudentRunStore runs;

    @GetMapping("/api/lab/{mode:standard|experiment}/conversations/{conversationId}")
    public Conversation.Snapshot resume(@PathVariable("mode") String mode,
                                        @PathVariable("conversationId") UUID conversationId,
                                        @RequestParam("taskId") UUID taskId, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        UUID user = RequestIdentity.current().self(null);
        authorization.authorize(taskId);
        return runs.conversation(user, taskId, mode, conversationId);
    }
}
