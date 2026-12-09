package io.genui.agent.run;

import io.genui.core.protocol.AgentEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Tracks open SSE emitters per run.
 *
 * <p>Events are appended to the run log first and then broadcast. A client that
 * reconnects with {@code Last-Event-ID} replays the log, so a dropped
 * connection never loses a turn.</p>
 */
@Component
public class RunStreamRegistry {

    private static final Logger log = LoggerFactory.getLogger(RunStreamRegistry.class);

    private final Map<String, List<SseEmitter>> emitters = new ConcurrentHashMap<>();

    public void register(String runId, SseEmitter emitter) {
        emitters.computeIfAbsent(runId, key -> new CopyOnWriteArrayList<>()).add(emitter);
        emitter.onCompletion(() -> remove(runId, emitter));
        emitter.onTimeout(() -> {
            remove(runId, emitter);
            try {
                emitter.complete();
            } catch (Exception ignored) {
                // already closed
            }
        });
        emitter.onError(error -> remove(runId, emitter));
    }

    public void sendTo(SseEmitter emitter, AgentEvent event) throws IOException {
        emitter.send(SseEmitter.event()
                .id(Long.toString(event.seq()))
                .data(event, MediaType.APPLICATION_JSON));
    }

    public void send(AgentEvent event) {
        List<SseEmitter> listeners = emitters.get(event.runId());
        if (listeners == null) {
            return;
        }
        for (SseEmitter emitter : listeners) {
            try {
                sendTo(emitter, event);
            } catch (Exception error) {
                remove(event.runId(), emitter);
                try {
                    emitter.completeWithError(error);
                } catch (Exception ignored) {
                    // already closed
                }
            }
        }
    }

    public void complete(String runId) {
        List<SseEmitter> listeners = emitters.remove(runId);
        if (listeners == null) {
            return;
        }
        for (SseEmitter emitter : listeners) {
            try {
                emitter.complete();
            } catch (Exception ignored) {
                // already closed
            }
        }
    }

    @Scheduled(fixedRate = 15_000)
    public void heartbeat() {
        emitters.forEach((runId, listeners) -> {
            for (SseEmitter emitter : listeners) {
                try {
                    emitter.send(SseEmitter.event().comment("keepalive"));
                } catch (Exception error) {
                    log.debug("removing dead emitter for run {}: {}", runId, error.getMessage());
                    remove(runId, emitter);
                }
            }
        });
    }

    private void remove(String runId, SseEmitter emitter) {
        List<SseEmitter> listeners = emitters.get(runId);
        if (listeners != null) {
            listeners.remove(emitter);
            if (listeners.isEmpty()) {
                emitters.remove(runId, listeners);
            }
        }
    }
}
