package io.genui.agent.run;

public record ActionAccepted(String runId, String eventId, boolean duplicate, String status) {
}
