package io.genui.agent.tool;

import java.util.Map;

public record ToolResult(
        String callId,
        String name,
        boolean ok,
        String summary,
        long durationMs,
        Map<String, Object> output) {
}
