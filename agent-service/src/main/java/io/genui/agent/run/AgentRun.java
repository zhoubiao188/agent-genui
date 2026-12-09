package io.genui.agent.run;

import io.genui.core.protocol.AgentEvent;
import io.genui.core.protocol.AgentEventType;
import io.genui.core.protocol.UiComponent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Mutable run state. Every method that touches it must be called while holding
 * the run's monitor; the service does this so events, status and the rendered
 * component set always change together.
 */
public final class AgentRun {

    static final int MAX_EVENTS = 500;

    private final String runId;
    private final String userMessage;
    private final long createdAt;
    private final List<AgentEvent> events = new ArrayList<>();
    private final Map<String, UiComponent> components = new LinkedHashMap<>();
    private final Map<String, Object> collected = new LinkedHashMap<>();
    private final Map<String, String> idempotencyKeys = new LinkedHashMap<>();
    private final List<String> completedActions = new ArrayList<>();

    private long seq;
    private RunStatus status = RunStatus.RUNNING;
    private String phase = "start";

    public AgentRun(String runId, String userMessage) {
        this.runId = runId;
        this.userMessage = userMessage;
        this.createdAt = System.currentTimeMillis();
    }

    public AgentEvent append(AgentEventType type, Map<String, Object> data) {
        if (events.size() >= MAX_EVENTS) {
            throw new IllegalStateException("run " + runId + " 事件数量超过 " + MAX_EVENTS);
        }
        AgentEvent event = AgentEvent.of(++seq, runId, type, data);
        events.add(event);
        return event;
    }

    public List<AgentEvent> eventsAfter(long lastSeq) {
        List<AgentEvent> result = new ArrayList<>();
        for (AgentEvent event : events) {
            if (event.seq() > lastSeq) {
                result.add(event);
            }
        }
        return result;
    }

    public void render(UiComponent component) {
        components.put(component.componentId(), component);
    }

    public String runId() {
        return runId;
    }

    public String userMessage() {
        return userMessage;
    }

    public long createdAt() {
        return createdAt;
    }

    public RunStatus status() {
        return status;
    }

    public void status(RunStatus status) {
        this.status = status;
    }

    public String phase() {
        return phase;
    }

    public void phase(String phase) {
        this.phase = phase;
    }

    public List<AgentEvent> events() {
        return List.copyOf(events);
    }

    public Map<String, UiComponent> components() {
        return components;
    }

    public Map<String, Object> collected() {
        return collected;
    }

    public Map<String, String> idempotencyKeys() {
        return idempotencyKeys;
    }

    public List<String> completedActions() {
        return completedActions;
    }

    public long lastSeq() {
        return seq;
    }
}
