package io.genui.agent.tool;

import java.util.Map;

/**
 * A named, typed capability the agent may call. Tools are deliberately small:
 * they receive validated arguments plus the run's collected form values, and
 * return a summary that is safe to show in the trace.
 */
public interface AgentTool {

    String name();

    Map<String, Object> execute(Map<String, Object> arguments, Map<String, Object> collected);
}
