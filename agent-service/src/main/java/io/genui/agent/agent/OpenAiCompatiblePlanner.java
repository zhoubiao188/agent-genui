package io.genui.agent.agent;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.genui.core.agent.AgentPlanner;
import io.genui.core.agent.Plan;
import io.genui.core.agent.TurnContext;
import io.genui.core.contract.UiContractException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Optional LLM-backed planner using any OpenAI-compatible Chat Completions API.
 *
 * <p>The model proposes a plan as JSON; the parser, the component catalog and
 * the action validator decide whether that plan is allowed to reach a user.
 * Invalid output is retried once with the validation error appended, then the
 * run fails with an explicit error instead of rendering something unexpected.</p>
 */
public final class OpenAiCompatiblePlanner implements AgentPlanner {

    private static final Logger log = LoggerFactory.getLogger(OpenAiCompatiblePlanner.class);

    private static final String SYSTEM_PROMPT = """
            你是一个企业报销 Agent。你只输出一个 JSON 对象，不要输出 Markdown、代码围栏或任何解释。

            可用工具（只能使用这些名字）：
            1. expense.lookupDraft，参数 {}
            2. expense.submit，参数 {}

            组件契约（props 不允许出现契约之外的字段）：
            - form：
              {"componentId":"details_form","type":"form","version":1,
               "props":{"title":"补充报销信息","fields":[
                 {"name":"costCenter","label":"成本中心","type":"text","required":true,"format":"none"}
               ],"submitLabel":"生成报销单"},
               "actions":[{"actionId":"submit_details","label":"生成报销单","kind":"submit","dangerous":false}]}
              字段 type 只能是 text|number|date|select；select 必须提供
              options:[{"label":"...","value":"..."}]；最多 12 个字段。
            - table：
              {"componentId":"invoice_table","type":"table","version":1,
               "props":{"title":"发票明细","columns":[{"key":"invoice","label":"发票号"}],
               "rows":[{"invoice":"INV-1"}]},"actions":[]}
              rows 中每个 key 必须来自 columns；单元格只能是字符串/数字/布尔。
            - chart.bar：
              {"componentId":"expense_chart","type":"chart.bar","version":1,
               "props":{"title":"费用分类汇总","unit":"元",
               "series":[{"label":"住宿","value":1160}]},"actions":[]}
            - confirm：
              {"componentId":"confirm_submit","type":"confirm","version":1,
               "props":{"title":"确认提交？","description":"...","tone":"warning",
               "rows":[{"label":"金额","value":"¥1,999.50"}]},
               "actions":[{"actionId":"confirm_submit","label":"确认提交","kind":"confirm","dangerous":true},
                          {"actionId":"cancel_submit","label":"暂不提交","kind":"cancel","dangerous":false}]}
              confirm 组件必须恰好有一个 confirm 动作（dangerous=true）和一个 cancel 动作（dangerous=false）。
            - notice：
              {"componentId":"result_notice","type":"notice","version":1,
               "props":{"level":"success","title":"报销单已提交","message":"..."},"actions":[]}
              level 只能是 success|info|warning|error。

            每个组件必须有唯一的 componentId，version 固定为 1。

            流程：
            - phase 为 "start"：先调用 expense.lookupDraft，再输出 table + chart.bar + form；
              awaitingAction=true，nextPhase="awaiting_details"。
            - phase 为 "awaiting_details" 且 actionId 为 "submit_details"：
              根据 actionPayload 和 collected 输出 confirm；awaitingAction=true，nextPhase="awaiting_confirm"。
            - phase 为 "awaiting_confirm" 且 actionId 为 "confirm_submit"：
              调用 expense.submit，输出 success notice 和一段 message；awaitingAction=false，status="COMPLETED"。
            - phase 为 "awaiting_confirm" 且 actionId 为 "cancel_submit"：
              输出 info notice；awaitingAction=false，status="CANCELLED"。

            输出结构：
            {"steps":[
              {"type":"message","text":"..."},
              {"type":"tool","callId":"call_1","name":"expense.lookupDraft","arguments":{}},
              {"type":"ui","component":{...}}
             ],"awaitingAction":true,"nextPhase":"awaiting_details","status":"RUNNING","finalMessage":null}

            注意：expense.submit 只有在用户点击确认后（actionId=confirm_submit）才能调用。
            """;

    private final String baseUrl;
    private final String apiKey;
    private final String model;
    private final int timeoutSeconds;
    private final ObjectMapper mapper;
    private final PlanParser parser;
    private final HttpClient httpClient;

    public OpenAiCompatiblePlanner(
            String baseUrl,
            String apiKey,
            String model,
            int timeoutSeconds,
            ObjectMapper mapper) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.apiKey = apiKey;
        this.model = model;
        this.timeoutSeconds = timeoutSeconds;
        this.mapper = mapper;
        this.parser = new PlanParser(mapper);
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    @Override
    public Plan plan(TurnContext context) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new UiContractException("LLM_NOT_CONFIGURED", "未配置 genui.llm.api-key，无法使用 openai planner");
        }
        List<Map<String, String>> messages = new ArrayList<>();
        messages.add(Map.of("role", "system", "content", SYSTEM_PROMPT));
        messages.add(Map.of("role", "user", "content", contextJson(context)));

        String first = call(messages);
        try {
            return parser.parse(first);
        } catch (UiContractException error) {
            log.warn("LLM plan rejected, retrying once: {}", error.getMessage());
            messages.add(Map.of("role", "assistant", "content", first));
            messages.add(Map.of("role", "user", "content",
                    "上一次输出不符合契约：" + error.getMessage() + "。请修正后只输出 JSON。"));
            return parser.parse(call(messages));
        }
    }

    private String contextJson(TurnContext context) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("userMessage", context.userMessage());
        payload.put("phase", context.phase());
        payload.put("actionId", context.actionId() == null ? "" : context.actionId());
        payload.put("actionPayload", context.actionPayload());
        payload.put("collected", context.collected());
        try {
            return mapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new UiContractException("LLM_CONTEXT_ERROR", "无法序列化上下文: " + e.getMessage());
        }
    }

    private String call(List<Map<String, String>> messages) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("temperature", 0.2);
        body.put("response_format", Map.of("type", "json_object"));
        body.put("messages", messages);
        String requestBody;
        try {
            requestBody = mapper.writeValueAsString(body);
        } catch (JsonProcessingException e) {
            throw new UiContractException("LLM_REQUEST_ERROR", "无法序列化请求: " + e.getMessage());
        }
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/chat/completions"))
                .timeout(Duration.ofSeconds(timeoutSeconds))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                .build();
        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new UiContractException("LLM_HTTP_ERROR", "LLM 返回 HTTP " + response.statusCode());
            }
            JsonNode root = mapper.readTree(response.body());
            String content = root.path("choices").path(0).path("message").path("content").asText("");
            if (content.isBlank()) {
                throw new UiContractException("LLM_EMPTY_RESPONSE", "LLM 返回空内容");
            }
            return content;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new UiContractException("LLM_CALL_FAILED", "调用 LLM 被中断");
        } catch (IOException e) {
            throw new UiContractException("LLM_CALL_FAILED", "调用 LLM 失败: " + e.getMessage());
        }
    }
}
