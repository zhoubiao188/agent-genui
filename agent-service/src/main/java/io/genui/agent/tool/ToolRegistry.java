package io.genui.agent.tool;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * An allowlist plus a hard timeout around every tool call. A tool that hangs
 * cannot hold the agent turn hostage; a tool name the planner invented cannot
 * execute anything.
 */
public final class ToolRegistry {

    private static final int TIMEOUT_SECONDS = 3;

    private final Map<String, AgentTool> tools;
    private final ExecutorService executor;

    public ToolRegistry(List<AgentTool> tools) {
        Map<String, AgentTool> byName = new LinkedHashMap<>();
        for (AgentTool tool : tools) {
            byName.put(tool.name(), tool);
        }
        this.tools = Map.copyOf(byName);
        this.executor = Executors.newCachedThreadPool(runnable -> {
            Thread thread = new Thread(runnable, "genui-tool");
            thread.setDaemon(true);
            return thread;
        });
    }

    public boolean has(String name) {
        return tools.containsKey(name);
    }

    public SetView names() {
        return new SetView(tools.keySet());
    }

    public ToolResult execute(String callId, String name, Map<String, Object> arguments, Map<String, Object> collected) {
        long start = System.nanoTime();
        AgentTool tool = tools.get(name);
        if (tool == null) {
            return new ToolResult(callId, name, false, "未注册的工具: " + name, elapsed(start), Map.of());
        }
        Future<Map<String, Object>> future = executor.submit(() -> tool.execute(
                arguments == null ? Map.of() : arguments,
                collected == null ? Map.of() : collected));
        try {
            Map<String, Object> output = future.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            String summary = output.get("summary") instanceof String s ? s : "工具执行完成";
            return new ToolResult(callId, name, true, summary, elapsed(start), output);
        } catch (TimeoutException e) {
            future.cancel(true);
            return new ToolResult(callId, name, false, "工具执行超时（>" + TIMEOUT_SECONDS + "s）", elapsed(start), Map.of());
        } catch (ExecutionException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            return new ToolResult(callId, name, false, "工具执行失败: " + safeMessage(cause), elapsed(start), Map.of());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new ToolResult(callId, name, false, "工具执行被中断", elapsed(start), Map.of());
        }
    }

    private static long elapsed(long startNanos) {
        return Math.max(0, (System.nanoTime() - startNanos) / 1_000_000);
    }

    private static String safeMessage(Throwable error) {
        String message = error.getMessage();
        if (message == null || message.isBlank()) {
            return error.getClass().getSimpleName();
        }
        return message.length() > 200 ? message.substring(0, 200) : message;
    }

    /**
     * Read-only view used by the plan validator before anything is emitted.
     */
    public record SetView(java.util.Set<String> names) {
        public boolean contains(String name) {
            return names.contains(name);
        }
    }
}
