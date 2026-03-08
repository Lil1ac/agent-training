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
    /** Dify 上游流已结束，但处于 PAUSED 时未向客户端 emitComplete，需在 resume 后补发 */
    private volatile boolean sourceCompleted;
    /** 仅执行下一个节点：resume 后遇到下一个 node_finished 即再次暂停 */
    private volatile boolean stepNextMode;

    public DebugSession(UUID sessionId, Set<String> breakpoints, Sinks.Many<ServerSentEvent<String>> sink) {
        this.sessionId = sessionId;
        this.breakpoints = breakpoints != null ? Set.copyOf(breakpoints) : Set.of();
        this.sink = sink;
    }

    public UUID getSessionId() {
        return sessionId;
    }

    public State getState() {
        return state;
    }

    public void setState(State state) {
        this.state = state;
    }

    public String getCurrentNodeId() {
        return currentNodeId;
    }

    public void setCurrentNodeId(String currentNodeId) {
        this.currentNodeId = currentNodeId;
    }

    public Set<String> getBreakpoints() {
        return breakpoints;
    }

    public boolean hasBreakpoint(String nodeId) {
        return nodeId != null && breakpoints.contains(nodeId);
    }

    public List<ServerSentEvent<String>> getBufferedEvents() {
        return new ArrayList<>(bufferedEvents);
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

    public boolean isSourceCompleted() {
        return sourceCompleted;
    }

    public void setSourceCompleted(boolean sourceCompleted) {
        this.sourceCompleted = sourceCompleted;
    }

    /** 若上游已结束，在 flush 后向客户端发送 complete，避免流一直不结束 */
    public void completeSinkIfSourceCompleted() {
        if (sourceCompleted) {
            sink.tryEmitComplete();
        }
    }

    public Sinks.Many<ServerSentEvent<String>> getSink() {
        return sink;
    }

    public boolean isStepNextMode() {
        return stepNextMode;
    }

    public void setStepNextMode(boolean stepNextMode) {
        this.stepNextMode = stepNextMode;
    }
}
