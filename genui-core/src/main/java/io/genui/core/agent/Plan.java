package io.genui.core.agent;

import java.util.List;

/**
 * The output of one agent turn.
 *
 * <p>{@code awaitingAction} is the only way a run pauses. When it is true,
 * {@code nextPhase} tells the planner where to resume after an action.</p>
 */
public record Plan(
        List<PlanStep> steps,
        boolean awaitingAction,
        String nextPhase,
        PlanStatus status,
        String finalMessage) {

    public Plan {
        steps = steps == null ? List.of() : List.copyOf(steps);
        status = status == null ? PlanStatus.RUNNING : status;
    }

    public static Plan awaiting(List<PlanStep> steps, String nextPhase) {
        return new Plan(steps, true, nextPhase, PlanStatus.RUNNING, null);
    }

    public static Plan completed(List<PlanStep> steps, String finalMessage) {
        return new Plan(steps, false, null, PlanStatus.COMPLETED, finalMessage);
    }

    public static Plan cancelled(List<PlanStep> steps, String finalMessage) {
        return new Plan(steps, false, null, PlanStatus.CANCELLED, finalMessage);
    }

    public static Plan failed(String message) {
        return new Plan(List.of(), false, null, PlanStatus.FAILED, message);
    }
}
