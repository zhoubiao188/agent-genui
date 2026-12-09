package io.genui.agent.run;

import io.genui.core.protocol.UiComponent;

import java.util.List;

public record RunSnapshot(
        String runId,
        String userMessage,
        String status,
        String phase,
        long createdAt,
        int eventCount,
        List<UiComponent> components,
        List<String> completedActions) {
}
