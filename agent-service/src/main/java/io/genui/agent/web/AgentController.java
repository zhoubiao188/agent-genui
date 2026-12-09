package io.genui.agent.web;

import io.genui.agent.run.ActionAccepted;
import io.genui.agent.run.ActionRequest;
import io.genui.agent.run.AgentRunService;
import io.genui.agent.run.RunSnapshot;
import io.genui.core.contract.UiComponentCatalog;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/agent")
public class AgentController {

    private final AgentRunService service;
    private final UiComponentCatalog catalog;

    public AgentController(AgentRunService service, UiComponentCatalog catalog) {
        this.service = service;
        this.catalog = catalog;
    }

    @PostMapping("/runs")
    public ResponseEntity<CreateRunResponse> create(@RequestBody CreateRunRequest request) {
        String runId = service.start(request == null ? null : request.message());
        String streamUrl = "/api/agent/runs/" + runId + "/events";
        return ResponseEntity.created(URI.create(streamUrl))
                .body(new CreateRunResponse(runId, streamUrl));
    }

    @GetMapping(value = "/runs/{runId}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter events(
            @PathVariable String runId,
            @RequestHeader(value = "Last-Event-ID", required = false) String lastEventId) {
        SseEmitter emitter = new SseEmitter(0L);
        service.stream(runId, lastEventId, emitter);
        return emitter;
    }

    @PostMapping("/runs/{runId}/actions")
    public ActionAccepted action(
            @PathVariable String runId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestBody(required = false) ActionRequest request) {
        return service.submitAction(runId, idempotencyKey, request);
    }

    @GetMapping("/runs/{runId}")
    public RunSnapshot snapshot(@PathVariable String runId) {
        return service.snapshot(runId);
    }

    @GetMapping("/components")
    public Map<String, Object> components() {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("types", catalog.supportedTypes());
        response.put("maxComponentsPerRun", UiComponentCatalog.MAX_COMPONENTS_PER_RUN);
        response.put("maxActionsPerComponent", UiComponentCatalog.MAX_ACTIONS_PER_COMPONENT);
        return response;
    }

    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "UP");
    }

    public record CreateRunRequest(String message) {
    }

    public record CreateRunResponse(String runId, String streamUrl) {
    }
}
