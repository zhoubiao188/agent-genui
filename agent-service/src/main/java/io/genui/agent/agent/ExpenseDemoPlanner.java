package io.genui.agent.agent;

import io.genui.agent.tool.DemoExpenseData;
import io.genui.core.agent.AgentPlanner;
import io.genui.core.agent.Plan;
import io.genui.core.agent.PlanStep;
import io.genui.core.agent.TurnContext;
import io.genui.core.protocol.UiAction;
import io.genui.core.protocol.UiComponent;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A deterministic planner for the offline demo.
 *
 * <p>It is intentionally boring: three phases, no model call, no hidden state.
 * The point of the project is the protocol and the renderers, not a clever
 * prompt. Swap this class for {@link OpenAiCompatiblePlanner} to let a model
 * produce the same plan shape.</p>
 */
public final class ExpenseDemoPlanner implements AgentPlanner {

    public static final String PHASE_START = "start";
    public static final String PHASE_DETAILS = "awaiting_details";
    public static final String PHASE_CONFIRM = "awaiting_confirm";

    @Override
    public Plan plan(TurnContext context) {
        return switch (context.phase()) {
            case PHASE_START -> startPlan();
            case PHASE_DETAILS -> detailsPlan(context);
            case PHASE_CONFIRM -> confirmPlan(context);
            default -> Plan.failed("未知阶段: " + context.phase());
        };
    }

    private Plan startPlan() {
        List<PlanStep> steps = List.of(
                new PlanStep.Message("好的，我来处理你上周去上海的出差报销。先读取一下发票草稿。\n\n"),
                new PlanStep.ToolCall("call_draft", "expense.lookupDraft", Map.of()),
                new PlanStep.Message("草稿里有 3 张发票，合计 ¥1,999.50。我按费用类别做了汇总：\n\n"),
                new PlanStep.Ui(invoiceTable()),
                new PlanStep.Ui(categoryChart()),
                new PlanStep.Message("\n报销单还缺成本中心和发票信息，填好后我来生成。"),
                new PlanStep.Ui(detailsForm()));
        return Plan.awaiting(steps, PHASE_DETAILS);
    }

    private Plan detailsPlan(TurnContext context) {
        Map<String, Object> collected = context.collected();
        String costCenter = text(collected.get("costCenter"));
        String invoiceTitle = text(collected.get("invoiceTitle"));
        String invoiceType = "special".equals(collected.get("invoiceType"))
                ? "增值税专用发票" : "增值税普通发票";

        UiComponent confirm = new UiComponent(
                "confirm_submit",
                "confirm",
                1,
                map(
                        "title", "确认提交这张报销单？",
                        "description", "提交后将进入财务审批流程，确认后不可撤回。",
                        "tone", "warning",
                        "rows", List.of(
                                map("label", "出差行程", "value", "成都 → 上海（12-02 至 12-05）"),
                                map("label", "发票张数", "value", "3 张"),
                                map("label", "报销金额", "value", "¥1,999.50"),
                                map("label", "成本中心", "value", costCenter),
                                map("label", "发票抬头", "value", invoiceTitle),
                                map("label", "发票类型", "value", invoiceType))),
                List.of(
                        new UiAction("confirm_submit", "确认提交", UiAction.Kind.CONFIRM, true),
                        new UiAction("cancel_submit", "暂不提交", UiAction.Kind.CANCEL, false)));

        return Plan.awaiting(List.of(
                new PlanStep.Message("信息已保存。请核对这张报销单，确认无误后提交。\n\n"),
                new PlanStep.Ui(confirm)), PHASE_CONFIRM);
    }

    private Plan confirmPlan(TurnContext context) {
        if ("confirm_submit".equals(context.actionId())) {
            List<PlanStep> steps = List.of(
                    new PlanStep.Message("收到，正在提交报销单...\n\n"),
                    new PlanStep.ToolCall("call_submit", "expense.submit", Map.of()),
                    new PlanStep.Ui(new UiComponent("result_notice", "notice", 1, map(
                            "level", "success",
                            "title", "报销单已提交",
                            "message", "单号 " + DemoExpenseData.REIMBURSEMENT_ID
                                    + "，金额 ¥1,999.50，已进入财务审批。"), List.of())),
                    new PlanStep.Message("提交完成。你可以在「我的报销」里查看审批进度。"));
            return Plan.completed(steps, "报销流程已完成");
        }
        if ("cancel_submit".equals(context.actionId())) {
            List<PlanStep> steps = List.of(
                    new PlanStep.Message("好的，已取消本次提交，草稿仍然保留。"),
                    new PlanStep.Ui(new UiComponent("cancel_notice", "notice", 1, map(
                            "level", "info",
                            "title", "已取消",
                            "message", "你可以稍后继续处理这张报销单。"), List.of())));
            return Plan.cancelled(steps, "已取消提交");
        }
        return Plan.failed("未知的确认动作: " + context.actionId());
    }

    private UiComponent invoiceTable() {
        return new UiComponent("invoice_table", "table", 1, map(
                "title", "发票明细",
                "columns", List.of(
                        map("key", "invoice", "label", "发票号"),
                        map("key", "item", "label", "项目"),
                        map("key", "date", "label", "日期", "align", "center"),
                        map("key", "amount", "label", "金额(元)", "align", "right")),
                "rows", DemoExpenseData.invoices()), List.of());
    }

    private UiComponent categoryChart() {
        return new UiComponent("expense_chart", "chart.bar", 1, map(
                "title", "费用分类汇总",
                "unit", "元",
                "series", DemoExpenseData.categorySeries()), List.of());
    }

    private UiComponent detailsForm() {
        List<Map<String, Object>> fields = List.of(
                map("name", "costCenter", "label", "成本中心", "type", "text",
                        "required", true, "placeholder", "例如 CC-1001", "format", "none"),
                map("name", "invoiceTitle", "label", "发票抬头", "type", "text",
                        "required", true, "defaultValue", "成都云启科技有限公司"),
                map("name", "invoiceType", "label", "发票类型", "type", "select",
                        "required", true, "defaultValue", "normal",
                        "options", List.of(
                                map("label", "增值税普通发票", "value", "normal"),
                                map("label", "增值税专用发票", "value", "special"))),
                map("name", "remark", "label", "备注", "type", "text",
                        "required", false, "placeholder", "选填，最多 500 字"));
        return new UiComponent("details_form", "form", 1, map(
                "title", "补充报销信息",
                "description", "这些字段会写入报销单，提交前请确认。",
                "submitLabel", "生成报销单",
                "fields", fields),
                List.of(new UiAction("submit_details", "生成报销单", UiAction.Kind.SUBMIT, false)));
    }

    private static String text(Object value) {
        return value == null ? "" : value.toString();
    }

    private static Map<String, Object> map(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((String) pairs[i], pairs[i + 1]);
        }
        return map;
    }
}
