package io.genui.core.protocol;

/**
 * The wire protocol between the agent service and a renderer.
 *
 * <p>Events are append-only and ordered per run. A renderer only has to
 * understand these nine event types; adding a component type does not change
 * the transport.</p>
 */
public enum AgentEventType {
    RUN_STARTED,
    MESSAGE_DELTA,
    TOOL_CALL,
    TOOL_RESULT,
    UI_RENDER,
    UI_UPDATE,
    UI_REMOVE,
    ACTION_ACK,
    RUN_AWAITING_ACTION,
    RUN_COMPLETED,
    ERROR
}
