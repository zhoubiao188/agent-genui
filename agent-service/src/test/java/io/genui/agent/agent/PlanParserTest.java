package io.genui.agent.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.genui.core.agent.Plan;
import io.genui.core.agent.PlanStatus;
import io.genui.core.agent.PlanStep;
import io.genui.core.contract.UiContractException;
import io.genui.core.protocol.UiAction;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

class PlanParserTest {

    private final PlanParser parser = new PlanParser(new ObjectMapper());

    private static final String VALID = """
            {
              "steps": [
                {"type": "message", "text": "正在读取发票..."},
                {"type": "tool", "callId": "call_1", "name": "expense.lookupDraft", "arguments": {}},
                {"type": "ui", "component": {
                  "componentId": "details_form", "type": "form", "version": 1,
                  "props": {"title": "补充信息", "fields": [
                    {"name": "costCenter", "label": "成本中心", "type": "text", "required": true}
                  ]},
                  "actions": [
                    {"actionId": "submit_details", "label": "提交", "kind": "submit", "dangerous": false}
                  ]
                }}
              ],
              "awaitingAction": true,
              "nextPhase": "awaiting_details",
              "status": "RUNNING",
              "finalMessage": null
            }
            """;

    @Test
    void parsesAValidPlan() {
        Plan plan = parser.parse(VALID);

        assertThat(plan.steps()).hasSize(3);
        assertThat(plan.steps().get(0)).isInstanceOf(PlanStep.Message.class);
        assertThat(plan.steps().get(1)).isInstanceOf(PlanStep.ToolCall.class);
        assertThat(plan.steps().get(2)).isInstanceOf(PlanStep.Ui.class);
        assertThat(plan.awaitingAction()).isTrue();
        assertThat(plan.nextPhase()).isEqualTo("awaiting_details");
        assertThat(plan.status()).isEqualTo(PlanStatus.RUNNING);

        PlanStep.Ui ui = (PlanStep.Ui) plan.steps().get(2);
        assertThat(ui.component().actions()).hasSize(1);
        assertThat(ui.component().actions().get(0).kind()).isEqualTo(UiAction.Kind.SUBMIT);
    }

    @Test
    void stripsMarkdownFences() {
        Plan plan = parser.parse("```json\n" + VALID + "\n```");

        assertThat(plan.steps()).hasSize(3);
    }

    @Test
    void rejectsUnknownStepType() {
        String json = """
                {"steps":[{"type":"html","html":"<script>alert(1)</script>"}]}
                """;

        UiContractException error = catchThrowableOfType(() -> parser.parse(json), UiContractException.class);

        assertThat(error.code()).isEqualTo("INVALID_PLAN_STEP");
        assertThat(error.getMessage()).contains("html");
    }

    @Test
    void rejectsMissingSteps() {
        UiContractException error = catchThrowableOfType(
                () -> parser.parse("{\"awaitingAction\":true}"), UiContractException.class);

        assertThat(error.code()).isEqualTo("INVALID_PLAN");
        assertThat(error.getMessage()).contains("steps");
    }

    @Test
    void rejectsMalformedJson() {
        UiContractException error = catchThrowableOfType(
                () -> parser.parse("not json"), UiContractException.class);

        assertThat(error.code()).isEqualTo("INVALID_PLAN_JSON");
    }

    @Test
    void rejectsUnknownStatus() {
        String json = """
                {"steps":[],"status":"DONE"}
                """;

        UiContractException error = catchThrowableOfType(() -> parser.parse(json), UiContractException.class);

        assertThat(error.code()).isEqualTo("INVALID_PLAN");
        assertThat(error.getMessage()).contains("DONE");
    }

    @Test
    void rejectsANonObjectComponent() {
        String json = """
                {"steps":[{"type":"ui","component":"<div>"}]}
                """;

        UiContractException error = catchThrowableOfType(() -> parser.parse(json), UiContractException.class);

        assertThat(error.code()).isEqualTo("INVALID_PLAN_STEP");
    }

    @Test
    void parsesToolArguments() {
        String json = """
                {"steps":[{"type":"tool","callId":"c1","name":"expense.lookupDraft",
                "arguments":{"tenant":42,"dryRun":true}}]}
                """;

        Plan plan = parser.parse(json);
        PlanStep.ToolCall call = (PlanStep.ToolCall) plan.steps().get(0);

        assertThat(call.arguments()).containsEntry("tenant", 42).containsEntry("dryRun", true);
    }
}
