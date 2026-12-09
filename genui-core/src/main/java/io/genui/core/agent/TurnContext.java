package io.genui.core.agent;

import java.util.Map;

/**
 * Everything a planner is allowed to see for one turn. No servlet objects, no
 * database handles, no hidden globals: this keeps planners deterministic and
 * easy to test, whether they are an LLM or a script.
 */
public record TurnContext(
        String runId,
        String userMessage,
        String phase,
        String actionId,
        Map<String, Object> actionPayload,
        Map<String, Object> collected) {

    public TurnContext {
        actionPayload = actionPayload == null ? Map.of() : Map.copyOf(actionPayload);
        collected = collected == null ? Map.of() : Map.copyOf(collected);
    }
}
