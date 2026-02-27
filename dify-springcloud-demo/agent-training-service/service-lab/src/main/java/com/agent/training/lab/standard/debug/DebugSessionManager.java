package com.agent.training.lab.standard.debug;

import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Sinks;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 调试会话管理：内存存储 sessionId -> DebugSession，供 runDebugStream 与 resume 使用。
 */
@Component
@Slf4j
public class DebugSessionManager {

    private final Map<UUID, DebugSession> sessions = new ConcurrentHashMap<>();

    public DebugSession createSession(UUID sessionId, Set<String> breakpoints,
            Sinks.Many<ServerSentEvent<String>> sink) {
        DebugSession session = new DebugSession(sessionId, breakpoints, sink);
        sessions.put(sessionId, session);
        log.debug("Created debug session {}", sessionId);
        return session;
    }

    public DebugSession getSession(UUID sessionId) {
        return sessions.get(sessionId);
    }

    public void removeSession(UUID sessionId) {
        DebugSession removed = sessions.remove(sessionId);
        if (removed != null) {
            log.debug("Removed debug session {}", sessionId);
        }
    }
}
