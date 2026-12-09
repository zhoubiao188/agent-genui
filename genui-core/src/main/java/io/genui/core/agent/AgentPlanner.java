package io.genui.core.agent;

/**
 * Decides what the agent does next.
 *
 * <p>The implementation may be a deterministic script (offline demo and tests)
 * or an LLM-backed planner. Either way its output is untrusted: the runtime
 * validates every component against the catalog before it is emitted.</p>
 */
@FunctionalInterface
public interface AgentPlanner {

    Plan plan(TurnContext context);
}
