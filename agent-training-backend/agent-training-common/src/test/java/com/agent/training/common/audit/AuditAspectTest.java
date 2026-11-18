package com.agent.training.common.audit;

import com.agent.training.common.annotation.Audited;
import com.agent.training.common.auth.RequestIdentity;
import org.aspectj.lang.JoinPoint;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.UUID;

import static org.mockito.Mockito.*;

class AuditAspectTest {
    @Test
    void authenticatedIdentityIsRecordedWithoutTrustingOptionalUserHeaders() {
        var request = new MockHttpServletRequest();
        UUID user = UUID.randomUUID();
        request.setAttribute(RequestIdentity.ATTRIBUTE, new RequestIdentity(user, "teacher", null));
        var recorder = mock(AuditRecorder.class);
        var aspect = new AuditAspect();
        ReflectionTestUtils.setField(aspect, "auditRecorder", recorder);
        var audited = mock(Audited.class);
        when(audited.action()).thenReturn("update_task");
        when(audited.targetIdParam()).thenReturn("");
        when(audited.summary()).thenReturn("更新任务");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        try {
            aspect.afterReturning(mock(JoinPoint.class), audited, null);
            verify(recorder).record(user, "update_task", "", "更新任务", "127.0.0.1");
            request.removeAttribute(RequestIdentity.ATTRIBUTE);
            request.addHeader("X-User-Id", user.toString());
            aspect.afterReturning(mock(JoinPoint.class), audited, null);
            verify(recorder).record(null, "update_task", "", "更新任务", "127.0.0.1");
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
    }
}
