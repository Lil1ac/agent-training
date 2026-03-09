package com.agent.training.lab.standard.debug;

import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Sinks;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 单次调试运行会话：持有 Sink（用于向客户端推送 SSE）、状态、断点与缓冲事件。
 * 所有状态读写通过 synchronized 保证线程安全（Dify 回调线程 vs resume/stepNext 的 Servlet 线程）。
 */
public class DebugSession {

    public enum State {
        RUNNING,
        PAUSED,
        COMPLETED,
        FAILED
    }

    private final UUID sessionId;
    private final Set<String> breakpoints;
    private volatile State state = State.RUNNING;
    private volatile String currentNodeId;
    private final List<ServerSentEvent<String>> bufferedEvents = new CopyOnWriteArrayList<>();
    private final Sinks.Many<ServerSentEvent<String>> sink;
    private volatile boolean sourceCompleted;
    private volatile boolean stepNextMode;
    private volatile String skipBreakpointForNodeId;

    public DebugSession(UUID sessionId, Set<String> breakpoints, Sinks.Many<ServerSentEvent<String>> sink) {
        this.sessionId = sessionId;
        this.breakpoints = breakpoints != null ? Set.copyOf(breakpoints) : Set.of();
        this.sink = sink;
    }

    public UUID getSessionId() { return sessionId; }
    public State getState() { return state; }
    public void setState(State state) { this.state = state; }
    public String getCurrentNodeId() { return currentNodeId; }
    public void setCurrentNodeId(String currentNodeId) { this.currentNodeId = currentNodeId; }
    public Set<String> getBreakpoints() { return breakpoints; }

    public boolean hasBreakpoint(String nodeId) {
        return nodeId != null && breakpoints.contains(nodeId);
    }

    public void bufferEvent(ServerSentEvent<String> event) {
        bufferedEvents.add(event);
    }

    public void flushBufferToSink() {
        for (ServerSentEvent<String> e : bufferedEvents) {
            sink.tryEmitNext(e);
        }
        bufferedEvents.clear();
    }

    public List<ServerSentEvent<String>> drainBuffer() {
        List<ServerSentEvent<String>> drained = new ArrayList<>(bufferedEvents);
        bufferedEvents.clear();
        return drained;
    }

    public boolean isSourceCompleted() { return sourceCompleted; }
    public void setSourceCompleted(boolean sourceCompleted) { this.sourceCompleted = sourceCompleted; }

    public void completeSinkIfSourceCompleted() {
        if (sourceCompleted) {
            sink.tryEmitComplete();
        }
    }

    public Sinks.Many<ServerSentEvent<String>> getSink() { return sink; }
    public boolean isStepNextMode() { return stepNextMode; }
    public void setStepNextMode(boolean stepNextMode) { this.stepNextMode = stepNextMode; }
    public String getSkipBreakpointForNodeId() { return skipBreakpointForNodeId; }
    public void setSkipBreakpointForNodeId(String nodeId) { this.skipBreakpointForNodeId = nodeId; }
}
