package io.genui.agent.run;

import java.util.Map;

public record ActionRequest(String componentId, String actionId, Map<String, Object> payload) {

    public ActionRequest {
        payload = payload == null ? Map.of() : Map.copyOf(payload);
    }
}
