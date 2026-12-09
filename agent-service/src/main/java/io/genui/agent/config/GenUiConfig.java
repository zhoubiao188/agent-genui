package io.genui.agent.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.genui.agent.agent.ExpenseDemoPlanner;
import io.genui.agent.agent.OpenAiCompatiblePlanner;
import io.genui.agent.tool.AgentTool;
import io.genui.agent.tool.ToolRegistry;
import io.genui.core.agent.AgentPlanner;
import io.genui.core.contract.UiActionValidator;
import io.genui.core.contract.UiComponentCatalog;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

@Configuration
public class GenUiConfig {

    @Bean
    public UiComponentCatalog uiComponentCatalog() {
        return UiComponentCatalog.standard();
    }

    @Bean
    public UiActionValidator uiActionValidator() {
        return new UiActionValidator();
    }

    @Bean
    public ToolRegistry toolRegistry(List<AgentTool> tools) {
        return new ToolRegistry(tools);
    }

    @Bean(destroyMethod = "shutdown")
    public ExecutorService agentExecutor() {
        AtomicInteger counter = new AtomicInteger();
        return Executors.newFixedThreadPool(4, runnable -> {
            Thread thread = new Thread(runnable, "genui-agent-" + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
    }

    @Bean
    @ConditionalOnProperty(name = "genui.planner", havingValue = "scripted", matchIfMissing = true)
    public AgentPlanner scriptedPlanner() {
        return new ExpenseDemoPlanner();
    }

    @Bean
    @ConditionalOnProperty(name = "genui.planner", havingValue = "openai")
    public AgentPlanner openAiPlanner(
            @Value("${genui.llm.base-url:https://api.deepseek.com/v1}") String baseUrl,
            @Value("${genui.llm.api-key:}") String apiKey,
            @Value("${genui.llm.model:deepseek-chat}") String model,
            @Value("${genui.llm.timeout-seconds:40}") int timeoutSeconds,
            ObjectMapper objectMapper) {
        return new OpenAiCompatiblePlanner(baseUrl, apiKey, model, timeoutSeconds, objectMapper);
    }
}
