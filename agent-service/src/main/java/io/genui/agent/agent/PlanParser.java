package io.genui.agent.agent;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.genui.core.agent.Plan;
import io.genui.core.agent.PlanStatus;
import io.genui.core.agent.PlanStep;
import io.genui.core.contract.UiContractException;
import io.genui.core.protocol.UiComponent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Parses an LLM-produced plan. Parsing is strict on purpose: a model output is
 * untrusted input, and a malformed step should fail the turn instead of being
 * silently dropped. Component-level contracts are checked by the runtime
 * afterwards.
 */
public final class PlanParser {

    private static final int MAX_STEPS = 40;
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {
    };

    private final ObjectMapper mapper;

    public PlanParser(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    public Plan parse(String raw) {
        String json = stripFence(raw);
        JsonNode root;
        try {
            root = mapper.readTree(json);
        } catch (JsonProcessingException e) {
            throw new UiContractException("INVALID_PLAN_JSON", "规划结果不是合法 JSON: " + e.getOriginalMessage());
        }
        if (root == null || !root.isObject()) {
            throw new UiContractException("INVALID_PLAN", "规划结果必须是 JSON 对象");
        }
        JsonNode stepsNode = root.get("steps");
        if (stepsNode == null || !stepsNode.isArray()) {
            throw new UiContractException("INVALID_PLAN", "steps 必须是数组");
        }
        if (stepsNode.size() > MAX_STEPS) {
            throw new UiContractException("INVALID_PLAN", "steps 数量不能超过 " + MAX_STEPS);
        }
        List<PlanStep> steps = new ArrayList<>();
        for (int i = 0; i < stepsNode.size(); i++) {
            steps.add(parseStep(stepsNode.get(i), i));
        }
        boolean awaitingAction = root.path("awaitingAction").asBoolean(false);
        String nextPhase = root.path("nextPhase").isNull() ? null : root.path("nextPhase").asText(null);
        PlanStatus status;
        try {
            status = PlanStatus.valueOf(root.path("status").asText("RUNNING"));
        } catch (IllegalArgumentException e) {
            throw new UiContractException("INVALID_PLAN", "未知的 status: " + root.path("status").asText());
        }
        String finalMessage = root.path("finalMessage").isNull() ? null : root.path("finalMessage").asText(null);
        if (finalMessage != null && finalMessage.length() > 1000) {
            throw new UiContractException("INVALID_PLAN", "finalMessage 不能超过 1000 字");
        }
        return new Plan(steps, awaitingAction, nextPhase, status, finalMessage);
    }

    private PlanStep parseStep(JsonNode node, int index) {
        if (node == null || !node.isObject()) {
            throw new UiContractException("INVALID_PLAN_STEP", "steps[" + index + "] 必须是对象");
        }
        String type = node.path("type").asText("");
        return switch (type) {
            case "message" -> {
                String text = node.path("text").asText(null);
                if (text == null) {
                    throw new UiContractException("INVALID_PLAN_STEP", "steps[" + index + "].text 不能为空");
                }
                yield new PlanStep.Message(text);
            }
            case "ui" -> {
                JsonNode componentNode = node.get("component");
                if (componentNode == null || !componentNode.isObject()) {
                    throw new UiContractException("INVALID_PLAN_STEP", "steps[" + index + "].component 必须是对象");
                }
                UiComponent component;
                try {
                    component = mapper.treeToValue(componentNode, UiComponent.class);
                } catch (JsonProcessingException e) {
                    throw new UiContractException(
                            "INVALID_PLAN_STEP", "steps[" + index + "].component 结构不合法: " + e.getOriginalMessage());
                }
                yield new PlanStep.Ui(component);
            }
            case "tool" -> {
                String callId = node.path("callId").asText(null);
                String name = node.path("name").asText(null);
                if (callId == null || name == null) {
                    throw new UiContractException("INVALID_PLAN_STEP", "steps[" + index + "] 的 tool 步骤缺少 callId/name");
                }
                JsonNode argumentsNode = node.get("arguments");
                Map<String, Object> arguments = new LinkedHashMap<>();
                if (argumentsNode != null && !argumentsNode.isNull()) {
                    if (!argumentsNode.isObject()) {
                        throw new UiContractException("INVALID_PLAN_STEP", "steps[" + index + "].arguments 必须是对象");
                    }
                    arguments = mapper.convertValue(argumentsNode, MAP_TYPE);
                }
                yield new PlanStep.ToolCall(callId, name, arguments);
            }
            default -> throw new UiContractException("INVALID_PLAN_STEP", "未知的步骤类型: " + type);
        };
    }

    private static String stripFence(String raw) {
        if (raw == null) {
            throw new UiContractException("INVALID_PLAN_JSON", "规划结果为空");
        }
        String text = raw.trim();
        if (!text.startsWith("```")) {
            return text;
        }
        int firstLine = text.indexOf('\n');
        if (firstLine < 0) {
            return text;
        }
        String body = text.substring(firstLine + 1);
        int closing = body.lastIndexOf("```");
        return closing >= 0 ? body.substring(0, closing).trim() : body.trim();
    }
}
