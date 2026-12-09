package io.genui.core.protocol;

import java.util.Map;

/**
 * One immutable event in a run's append-only log.
 *
 * <p>{@code seq} is monotonic per run and doubles as the SSE {@code id};
 * reconnecting clients send it back as {@code Last-Event-ID} to replay
 * exactly the events they missed.</p>
 */
public record AgentEvent(
        String eventId,
        long seq,
        String runId,
        String type,
        long ts,
        Map<String, Object> data) {

    public static AgentEvent of(long seq, String runId, AgentEventType type, Map<String, Object> data) {
        return new AgentEvent(
                runId + ":" + seq,
                seq,
                runId,
                type.name(),
                System.currentTimeMillis(),
                data == null ? Map.of() : Map.copyOf(data));
    }
}
