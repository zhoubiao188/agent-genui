package io.genui.agent.run;

import io.genui.agent.agent.ExpenseDemoPlanner;
import io.genui.agent.tool.AgentTool;
import io.genui.agent.tool.LookupDraftTool;
import io.genui.agent.tool.SubmitExpenseTool;
import io.genui.agent.tool.ToolRegistry;
import io.genui.agent.web.ApiException;
import io.genui.core.agent.AgentPlanner;
import io.genui.core.agent.Plan;
import io.genui.core.agent.PlanStep;
import io.genui.core.contract.UiActionValidator;
import io.genui.core.contract.UiComponentCatalog;
import io.genui.core.contract.UiContractException;
import io.genui.core.protocol.AgentEvent;
import io.genui.core.protocol.AgentEventType;
import io.genui.core.protocol.UiAction;
import io.genui.core.protocol.UiComponent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

class AgentRunServiceTest {

    private RunStore store;
    private AgentRunService service;

    @BeforeEach
    void setUp() {
        store = new RunStore();
        service = serviceWith(new ExpenseDemoPlanner());
    }

    @Test
    void pausesAtTheFormAndRendersThreeComponents() {
        String runId = service.start("帮我处理上周上海的出差报销");

        AgentRun run = run(runId);
        assertThat(run.status()).isEqualTo(RunStatus.AWAITING_ACTION);
        assertThat(run.phase()).isEqualTo(ExpenseDemoPlanner.PHASE_DETAILS);
        assertThat(run.components().keySet())
                .containsExactly("invoice_table", "expense_chart", "details_form");
        assertThat(eventTypes(run)).containsSubsequence(
                AgentEventType.RUN_STARTED.name(),
                AgentEventType.TOOL_CALL.name(),
                AgentEventType.TOOL_RESULT.name(),
                AgentEventType.UI_RENDER.name(),
                AgentEventType.UI_RENDER.name(),
                AgentEventType.UI_RENDER.name(),
                AgentEventType.RUN_AWAITING_ACTION.name());
        assertThat(eventTypes(run)).doesNotContain(AgentEventType.RUN_COMPLETED.name());
    }

    @Test
    void continuesAfterAValidatedFormSubmit() {
        String runId = service.start("帮我处理上周上海的出差报销");

        submitDetails(runId, "idem-00000001");

        AgentRun run = run(runId);
        assertThat(run.status()).isEqualTo(RunStatus.AWAITING_ACTION);
        assertThat(run.phase()).isEqualTo(ExpenseDemoPlanner.PHASE_CONFIRM);
        assertThat(run.components()).containsKey("confirm_submit");
        assertThat(eventTypes(run)).contains(
                AgentEventType.ACTION_ACK.name(),
                AgentEventType.RUN_AWAITING_ACTION.name());
    }

    @Test
    void completesAfterConfirmation() {
        String runId = service.start("帮我处理上周上海的出差报销");
        submitDetails(runId, "idem-00000001");

        service.submitAction(runId, "idem-00000002",
                new ActionRequest("confirm_submit", "confirm_submit", Map.of()));

        AgentRun run = run(runId);
        assertThat(run.status()).isEqualTo(RunStatus.COMPLETED);
        assertThat(run.components()).containsKey("result_notice");
        assertThat(eventTypes(run)).contains(
                AgentEventType.TOOL_CALL.name(),
                AgentEventType.RUN_COMPLETED.name());
    }

    @Test
    void cancelsWithoutCallingTheSubmitTool() {
        String runId = service.start("帮我处理上周上海的出差报销");
        submitDetails(runId, "idem-00000001");

        service.submitAction(runId, "idem-00000002",
                new ActionRequest("confirm_submit", "cancel_submit", Map.of()));

        AgentRun run = run(runId);
        assertThat(run.status()).isEqualTo(RunStatus.CANCELLED);
        assertThat(run.components()).containsKey("cancel_notice");
        assertThat(run.status()).isNotEqualTo(RunStatus.COMPLETED);
    }

    @Test
    void repeatedIdempotencyKeyReturnsTheOriginalAckWithoutReplayingTheTurn() {
        String runId = service.start("帮我处理上周上海的出差报销");
        submitDetails(runId, "idem-00000001");
        int eventsBefore = run(runId).events().size();

        ActionAccepted duplicate = service.submitAction(runId, "idem-00000001",
                new ActionRequest("details_form", "submit_details", validDetails()));

        assertThat(duplicate.duplicate()).isTrue();
        assertThat(run(runId).events().size()).isEqualTo(eventsBefore);
    }

    @Test
    void rejectsTheSameActionWithADifferentKey() {
        String runId = service.start("帮我处理上周上海的出差报销");
        submitDetails(runId, "idem-00000001");

        ApiException error = catchThrowableOfType(() -> service.submitAction(runId, "idem-00000003",
                new ActionRequest("details_form", "submit_details", validDetails())), ApiException.class);

        assertThat(error.code()).isEqualTo("ACTION_ALREADY_USED");
    }

    @Test
    void rejectsInvalidPayloadAndKeepsTheRunPaused() {
        String runId = service.start("帮我处理上周上海的出差报销");

        UiContractException error = catchThrowableOfType(() -> service.submitAction(runId, "idem-00000001",
                new ActionRequest("details_form", "submit_details",
                        Map.of("invoiceTitle", "成都云启科技有限公司", "invoiceType", "special"))),
                UiContractException.class);

        assertThat(error.getMessage()).contains("costCenter");
        assertThat(run(runId).status()).isEqualTo(RunStatus.AWAITING_ACTION);
        assertThat(eventTypes(run(runId))).doesNotContain(AgentEventType.ACTION_ACK.name());
    }

    @Test
    void rejectsAnActionForAComponentThatWasNeverRendered() {
        String runId = service.start("帮我处理上周上海的出差报销");

        ApiException error = catchThrowableOfType(() -> service.submitAction(runId, "idem-00000001",
                new ActionRequest("admin_form", "submit_details", validDetails())), ApiException.class);

        assertThat(error.code()).isEqualTo("COMPONENT_NOT_FOUND");
    }

    @Test
    void requiresAStrongIdempotencyKey() {
        String runId = service.start("帮我处理上周上海的出差报销");

        ApiException error = catchThrowableOfType(() -> service.submitAction(runId, "short",
                new ActionRequest("details_form", "submit_details", validDetails())), ApiException.class);

        assertThat(error.code()).isEqualTo("INVALID_IDEMPOTENCY_KEY");
    }

    @Test
    void rejectsActionsOnATerminalRun() {
        String runId = service.start("帮我处理上周上海的出差报销");
        submitDetails(runId, "idem-00000001");
        service.submitAction(runId, "idem-00000002",
                new ActionRequest("confirm_submit", "confirm_submit", Map.of()));

        ApiException error = catchThrowableOfType(() -> service.submitAction(runId, "idem-00000003",
                new ActionRequest("confirm_submit", "cancel_submit", Map.of())), ApiException.class);

        assertThat(error.code()).isEqualTo("RUN_NOT_AWAITING_ACTION");
    }

    @Test
    void failsTheRunWhenAPlannerProducesAnUnknownComponent() {
        AgentRunService failing = serviceWith(context -> Plan.awaiting(List.of(
                new PlanStep.Ui(new UiComponent("evil", "iframe", 1, Map.of("src", "https://evil.example"), List.of())),
                new PlanStep.Ui(validForm())), "next"));

        String runId = failing.start("test");

        AgentRun run = run(runId);
        assertThat(run.status()).isEqualTo(RunStatus.FAILED);
        assertThat(eventTypes(run)).contains(AgentEventType.ERROR.name());
        assertThat(eventTypes(run)).doesNotContain(AgentEventType.UI_RENDER.name());
        Map<String, Object> error = lastEventOfType(run, AgentEventType.ERROR).data();
        assertThat(error.get("code")).isEqualTo("UNKNOWN_COMPONENT");
    }

    @Test
    void failsTheRunWhenAPlannerCallsAnUnknownTool() {
        AgentRunService failing = serviceWith(context -> Plan.awaiting(List.of(
                new PlanStep.ToolCall("call_1", "shell.exec", Map.of("cmd", "rm -rf /")),
                new PlanStep.Ui(validForm())), "next"));

        String runId = failing.start("test");

        AgentRun run = run(runId);
        assertThat(run.status()).isEqualTo(RunStatus.FAILED);
        assertThat(eventTypes(run)).doesNotContain(AgentEventType.TOOL_CALL.name());
        assertThat(lastEventOfType(run, AgentEventType.ERROR).data().get("code")).isEqualTo("UNKNOWN_TOOL");
    }

    @Test
    void failsTheRunWhenAwaitingWithoutAnActionableComponent() {
        AgentRunService failing = serviceWith(context ->
                Plan.awaiting(List.of(new PlanStep.Message("请稍等")), "next"));

        String runId = failing.start("test");

        AgentRun run = run(runId);
        assertThat(run.status()).isEqualTo(RunStatus.FAILED);
        assertThat(lastEventOfType(run, AgentEventType.ERROR).data().get("code")).isEqualTo("INVALID_PLAN");
    }

    @Test
    void unknownRunIsNotFound() {
        ApiException error = catchThrowableOfType(
                () -> service.snapshot("run_missing"), ApiException.class);

        assertThat(error.code()).isEqualTo("RUN_NOT_FOUND");
    }

    private AgentRunService serviceWith(AgentPlanner planner) {
        UiComponentCatalog catalog = UiComponentCatalog.standard();
        List<AgentTool> tools = List.of(new LookupDraftTool(), new SubmitExpenseTool());
        return new AgentRunService(
                store,
                catalog,
                new UiActionValidator(),
                planner,
                new ToolRegistry(tools),
                Runnable::run,
                new RunStreamRegistry());
    }

    private void submitDetails(String runId, String key) {
        service.submitAction(runId, key,
                new ActionRequest("details_form", "submit_details", validDetails()));
    }

    private static Map<String, Object> validDetails() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("costCenter", "CC-1001");
        payload.put("invoiceTitle", "成都云启科技有限公司");
        payload.put("invoiceType", "special");
        payload.put("remark", "客户接待");
        return payload;
    }

    private static UiComponent validForm() {
        Map<String, Object> field = new LinkedHashMap<>();
        field.put("name", "costCenter");
        field.put("label", "成本中心");
        field.put("type", "text");
        field.put("required", true);
        return new UiComponent("details_form", "form", 1,
                Map.of("title", "补充信息", "fields", List.of(field)),
                List.of(new UiAction("submit_details", "提交", UiAction.Kind.SUBMIT, false)));
    }

    private AgentRun run(String runId) {
        return store.find(runId).orElseThrow();
    }

    private static List<String> eventTypes(AgentRun run) {
        return run.events().stream().map(AgentEvent::type).toList();
    }

    private static AgentEvent lastEventOfType(AgentRun run, AgentEventType type) {
        return run.events().stream()
                .filter(event -> event.type().equals(type.name()))
                .reduce((first, second) -> second)
                .orElseThrow();
    }
}
