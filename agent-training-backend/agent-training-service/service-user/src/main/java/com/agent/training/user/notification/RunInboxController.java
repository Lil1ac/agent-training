package com.agent.training.user.notification;

import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.common.exception.BusinessException;
import com.agent.training.user.dto.ArchivedRunNotice;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class RunInboxController {
    private final RunInbox inbox;

    @GetMapping("/api/users/me/notifications/unread")
    public long unread() {
        return inbox.unread(RequestIdentity.current().self(null));
    }

    @GetMapping("/api/users/me/notifications")
    public RunInbox.InboxPage list(@RequestParam(defaultValue="1") int page) {
        return inbox.page(RequestIdentity.current().self(null), page);
    }

    @PostMapping("/api/users/me/notifications/{id}/read")
    public void read(@PathVariable UUID id) {
        inbox.read(RequestIdentity.current().self(null), id);
    }

    @PostMapping("/internal/run-notifications")
    public UUID deliver(@RequestBody ArchivedRunNotice notice) {
        if (!"agent-service-execution".equals(RequestIdentity.current().serviceName())) {
            throw new BusinessException(403, "需要执行服务身份");
        }
        inbox.receive(notice);
        return notice.traceId();
    }
}
