package io.genui.core.agent;

import io.genui.core.protocol.UiComponent;

import java.util.Map;

/**
 * One ordered step in a plan. The runtime turns these into protocol events;
 * the planner never writes to the transport directly.
 */
public sealed interface PlanStep permits PlanStep.Message, PlanStep.Ui, PlanStep.ToolCall {

    record Message(String text) implements PlanStep {
        public Message {
            text = text == null ? "" : text;
        }
    }

    record Ui(UiComponent component) implements PlanStep {
    }

    record ToolCall(String callId, String name, Map<String, Object> arguments) implements PlanStep {
        public ToolCall {
            arguments = arguments == null ? Map.of() : Map.copyOf(arguments);
        }
    }
}
