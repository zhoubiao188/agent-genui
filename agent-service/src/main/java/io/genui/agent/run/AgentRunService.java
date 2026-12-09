package io.genui.agent.run;

import io.genui.agent.tool.ToolRegistry;
import io.genui.agent.tool.ToolResult;
import io.genui.core.agent.AgentPlanner;
import io.genui.core.agent.Plan;
import io.genui.core.agent.PlanStatus;
import io.genui.core.agent.PlanStep;
import io.genui.core.agent.TurnContext;
import io.genui.core.contract.UiActionValidator;
import io.genui.core.contract.UiComponentCatalog;
import io.genui.core.contract.UiContractException;
import io.genui.core.protocol.AgentEvent;
import io.genui.core.protocol.AgentEventType;
import io.genui.core.protocol.UiComponent;
import io.genui.agent.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.regex.Pattern;

/**
 * The run runtime: starts a run, appends ordered events, validates every plan
 * before it is emitted, and resumes a paused run only through an action that
 * was declared on a component the user was actually shown.
 */
@Service
public class AgentRunService {

    private static final Logger log = LoggerFactory.getLogger(AgentRunService.class);

    private static final Pattern IDEMPOTENCY_KEY = Pattern.compile("^[A-Za-z0-9_-]{8,100}$");
    private static final int MAX_MESSAGE_LENGTH = 500;
    private static final int MAX_PLAN_STEPS = 40;
    private static final int MAX_MESSAGE_CHARS = 8_000;
    private static final int MAX_TOOL_ARGUMENTS = 20;
    private static final int MAX_ERROR_LENGTH = 500;

    private final RunStore runStore;
    private final UiComponentCatalog catalog;
    private final UiActionValidator actionValidator;
    private final AgentPlanner planner;
    private final ToolRegistry tools;
    private final Executor executor;
    private final RunStreamRegistry streams;

    public AgentRunService(
            RunStore runStore,
            UiComponentCatalog catalog,
            UiActionValidator actionValidator,
            AgentPlanner planner,
            ToolRegistry tools,
            @Qualifier("agentExecutor") Executor executor,
            RunStreamRegistry streams) {
        this.runStore = runStore;
        this.catalog = catalog;
        this.actionValidator = actionValidator;
        this.planner = planner;
        this.tools = tools;
        this.executor = executor;
        this.streams = streams;
    }

    public String start(String message) {
        if (message == null || message.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_MESSAGE", "message 不能为空");
        }
        String trimmed = message.trim();
        if (trimmed.length() > MAX_MESSAGE_LENGTH) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_MESSAGE",
                    "message 不能超过 " + MAX_MESSAGE_LENGTH + " 字");
        }
        String runId = "run_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        AgentRun run = new AgentRun(runId, trimmed);
        runStore.save(run);
        executor.execute(() -> executeTurn(run, run.phase(), null, Map.of(), true));
        return runId;
    }

    /**
     * Replays events after {@code lastEventId} and keeps the stream open while
     * the run is active. Terminal runs are replayed and closed immediately.
     */
    public void stream(String runId, String lastEventId, SseEmitter emitter) {
        AgentRun run = requireRun(runId);
        long lastSeq = parseLastEventId(lastEventId);
        synchronized (run) {
            for (AgentEvent event : run.eventsAfter(lastSeq)) {
                try {
                    streams.sendTo(emitter, event);
                } catch (Exception error) {
                    emitter.completeWithError(error);
                    return;
                }
            }
            if (run.status().terminal()) {
                emitter.complete();
                return;
            }
            streams.register(runId, emitter);
        }
    }

    public ActionAccepted submitAction(String runId, String idempotencyKey, ActionRequest request) {
        if (request == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_ACTION", "请求体不能为空");
        }
        if (idempotencyKey == null || !IDEMPOTENCY_KEY.matcher(idempotencyKey).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_IDEMPOTENCY_KEY",
                    "Idempotency-Key 必须由 8~100 位字母、数字、下划线或短横线组成");
        }
        AgentRun run = requireRun(runId);
        synchronized (run) {
            String existingAck = run.idempotencyKeys().get(idempotencyKey);
            if (existingAck != null) {
                return new ActionAccepted(runId, existingAck, true, run.status().name());
            }
            if (run.status() != RunStatus.AWAITING_ACTION) {
                throw new ApiException(HttpStatus.CONFLICT, "RUN_NOT_AWAITING_ACTION",
                        "运行当前状态为 " + run.status() + "，不接受新的动作");
            }
            UiComponent component = run.components().get(request.componentId());
            if (component == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "COMPONENT_NOT_FOUND",
                        "组件不在本次运行中: " + request.componentId());
            }
            String actionKey = request.componentId() + ":" + request.actionId();
            if (run.completedActions().contains(actionKey)) {
                throw new ApiException(HttpStatus.CONFLICT, "ACTION_ALREADY_USED",
                        "该动作已经处理过，请勿重复提交");
            }
            Map<String, Object> payload = actionValidator.validate(
                    component, request.actionId(), request.payload());
            if ("form".equals(component.type())) {
                run.collected().putAll(payload);
            }
            run.completedActions().add(actionKey);
            AgentEvent ack = run.append(AgentEventType.ACTION_ACK, Map.of(
                    "componentId", request.componentId(),
                    "actionId", request.actionId(),
                    "idempotencyKey", idempotencyKey));
            run.idempotencyKeys().put(idempotencyKey, ack.eventId());
            streams.send(ack);
            String phase = run.phase();
            run.status(RunStatus.RUNNING);
            executor.execute(() -> executeTurn(run, phase, request.actionId(), payload, false));
            return new ActionAccepted(runId, ack.eventId(), false, RunStatus.RUNNING.name());
        }
    }

    public RunSnapshot snapshot(String runId) {
        AgentRun run = requireRun(runId);
        synchronized (run) {
            return new RunSnapshot(
                    run.runId(),
                    run.userMessage(),
                    run.status().name(),
                    run.phase(),
                    run.createdAt(),
                    run.events().size(),
                    List.copyOf(run.components().values()),
                    List.copyOf(run.completedActions()));
        }
    }

    private void executeTurn(
            AgentRun run,
            String phase,
            String actionId,
            Map<String, Object> payload,
            boolean firstTurn) {
        synchronized (run) {
            if (run.status().terminal()) {
                return;
            }
            try {
                run.status(RunStatus.RUNNING);
                if (firstTurn) {
                    emit(run, AgentEventType.RUN_STARTED, Map.of(
                            "message", run.userMessage(),
                            "phase", phase));
                }
                TurnContext context = new TurnContext(
                        run.runId(), run.userMessage(), phase, actionId, payload, run.collected());
                Plan plan = planner.plan(context);
                List<UiComponent> newComponents = validatePlan(run, plan);

                for (PlanStep step : plan.steps()) {
                    if (step instanceof PlanStep.Message message) {
                        emit(run, AgentEventType.MESSAGE_DELTA, Map.of("delta", message.text()));
                    } else if (step instanceof PlanStep.Ui ui) {
                        run.render(ui.component());
                        emit(run, AgentEventType.UI_RENDER, Map.of("component", ui.component()));
                    } else if (step instanceof PlanStep.ToolCall call) {
                        emit(run, AgentEventType.TOOL_CALL, Map.of(
                                "callId", call.callId(),
                                "name", call.name(),
                                "arguments", call.arguments()));
                        ToolResult result = tools.execute(
                                call.callId(), call.name(), call.arguments(), run.collected());
                        Map<String, Object> resultData = new LinkedHashMap<>();
                        resultData.put("callId", result.callId());
                        resultData.put("name", result.name());
                        resultData.put("ok", result.ok());
                        resultData.put("summary", result.summary());
                        resultData.put("durationMs", result.durationMs());
                        emit(run, AgentEventType.TOOL_RESULT, resultData);
                        if (!result.ok()) {
                            throw new UiContractException("TOOL_FAILED", result.summary());
                        }
                    }
                }

                if (plan.awaitingAction()) {
                    run.phase(plan.nextPhase());
                    run.status(RunStatus.AWAITING_ACTION);
                    emit(run, AgentEventType.RUN_AWAITING_ACTION, Map.of(
                            "phase", plan.nextPhase(),
                            "componentIds", newComponents.stream()
                                    .filter(component -> !component.actions().isEmpty())
                                    .map(UiComponent::componentId)
                                    .toList()));
                    return;
                }

                if (plan.status() == PlanStatus.FAILED) {
                    fail(run, "PLAN_FAILED", messageOrDefault(plan.finalMessage(), "Agent 计划失败"));
                    return;
                }
                RunStatus terminal = switch (plan.status()) {
                    case COMPLETED -> RunStatus.COMPLETED;
                    case CANCELLED -> RunStatus.CANCELLED;
                    default -> null;
                };
                if (terminal == null) {
                    throw new UiContractException("INVALID_PLAN",
                            "未等待动作的计划必须给出 COMPLETED 或 CANCELLED 状态");
                }
                run.status(terminal);
                emit(run, AgentEventType.RUN_COMPLETED, Map.of(
                        "status", terminal.name(),
                        "message", messageOrDefault(plan.finalMessage(), "")));
                streams.complete(run.runId());
            } catch (UiContractException error) {
                fail(run, error.code(), error.getMessage());
            } catch (Exception error) {
                log.error("agent run {} failed", run.runId(), error);
                fail(run, "AGENT_ERROR", "Agent 执行失败");
            }
        }
    }

    private List<UiComponent> validatePlan(AgentRun run, Plan plan) {
        if (plan == null) {
            throw new UiContractException("INVALID_PLAN", "planner 返回 null");
        }
        if (plan.steps().size() > MAX_PLAN_STEPS) {
            throw new UiContractException("INVALID_PLAN", "steps 数量不能超过 " + MAX_PLAN_STEPS);
        }
        if (plan.awaitingAction() && plan.status() != PlanStatus.RUNNING) {
            throw new UiContractException("INVALID_PLAN", "等待动作的计划状态必须是 RUNNING");
        }
        if (plan.awaitingAction() && (plan.nextPhase() == null || plan.nextPhase().isBlank())) {
            throw new UiContractException("INVALID_PLAN", "等待动作时必须提供 nextPhase");
        }
        int messageChars = 0;
        List<UiComponent> newComponents = new ArrayList<>();
        Set<String> ids = new HashSet<>(run.components().keySet());
        for (PlanStep step : plan.steps()) {
            if (step == null) {
                throw new UiContractException("INVALID_PLAN", "steps 不能包含 null");
            }
            if (step instanceof PlanStep.Message message) {
                messageChars += message.text().length();
            } else if (step instanceof PlanStep.Ui ui) {
                catalog.validate(ui.component());
                if (!ids.add(ui.component().componentId())) {
                    throw new UiContractException("DUPLICATE_COMPONENT_ID",
                            "组件 ID 重复: " + ui.component().componentId());
                }
                newComponents.add(ui.component());
                if (run.components().size() + newComponents.size()
                        > UiComponentCatalog.MAX_COMPONENTS_PER_RUN) {
                    throw new UiContractException("TOO_MANY_COMPONENTS",
                            "单次运行最多渲染 " + UiComponentCatalog.MAX_COMPONENTS_PER_RUN + " 个组件");
                }
            } else if (step instanceof PlanStep.ToolCall call) {
                if (!tools.has(call.name())) {
                    throw new UiContractException("UNKNOWN_TOOL", "未注册的工具: " + call.name());
                }
                if (call.arguments().size() > MAX_TOOL_ARGUMENTS) {
                    throw new UiContractException("INVALID_TOOL_ARGUMENTS", "工具参数数量过多");
                }
            }
        }
        if (messageChars > MAX_MESSAGE_CHARS) {
            throw new UiContractException("INVALID_PLAN", "单次输出文本不能超过 " + MAX_MESSAGE_CHARS + " 字");
        }
        if (plan.awaitingAction()
                && newComponents.stream().noneMatch(component -> !component.actions().isEmpty())) {
            throw new UiContractException("INVALID_PLAN", "等待动作时必须渲染至少一个带动作的组件");
        }
        return newComponents;
    }

    private void fail(AgentRun run, String code, String message) {
        String safe = messageOrDefault(message, "Agent 执行失败");
        if (safe.length() > MAX_ERROR_LENGTH) {
            safe = safe.substring(0, MAX_ERROR_LENGTH);
        }
        run.status(RunStatus.FAILED);
        try {
            emit(run, AgentEventType.ERROR, Map.of("code", code, "message", safe));
            emit(run, AgentEventType.RUN_COMPLETED, Map.of("status", "FAILED", "message", safe));
        } catch (Exception error) {
            log.warn("could not append failure events for run {}: {}", run.runId(), error.getMessage());
        }
        streams.complete(run.runId());
    }

    private AgentEvent emit(AgentRun run, AgentEventType type, Map<String, Object> data) {
        AgentEvent event = run.append(type, data);
        streams.send(event);
        return event;
    }

    private AgentRun requireRun(String runId) {
        return runStore.find(runId).orElseThrow(() -> new ApiException(
                HttpStatus.NOT_FOUND, "RUN_NOT_FOUND", "运行不存在: " + runId));
    }

    private static long parseLastEventId(String raw) {
        if (raw == null || raw.isBlank()) {
            return 0;
        }
        String value = raw.trim();
        int colon = value.lastIndexOf(':');
        if (colon >= 0) {
            value = value.substring(colon + 1);
        }
        try {
            return Math.max(0, Long.parseLong(value));
        } catch (NumberFormatException error) {
            return 0;
        }
    }

    private static String messageOrDefault(String value, String fallback) {
        return value == null || value.isBlank() ? Objects.toString(fallback, "") : value;
    }
}
