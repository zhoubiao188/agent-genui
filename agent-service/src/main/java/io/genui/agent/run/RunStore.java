package io.genui.agent.run;

import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory run store for the demo. Production would keep runs in Redis or a
 * database so multiple replicas can serve reconnects and actions.
 */
@Component
public class RunStore {

    private final ConcurrentHashMap<String, AgentRun> runs = new ConcurrentHashMap<>();

    public void save(AgentRun run) {
        runs.put(run.runId(), run);
    }

    public Optional<AgentRun> find(String runId) {
        return Optional.ofNullable(runs.get(runId));
    }

    public int size() {
        return runs.size();
    }
}
