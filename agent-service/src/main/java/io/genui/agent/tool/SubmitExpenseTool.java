package io.genui.agent.tool;

import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class SubmitExpenseTool implements AgentTool {

    @Override
    public String name() {
        return "expense.submit";
    }

    @Override
    public Map<String, Object> execute(Map<String, Object> arguments, Map<String, Object> collected) {
        Object costCenter = collected.get("costCenter");
        Object invoiceTitle = collected.get("invoiceTitle");
        if (!(costCenter instanceof String cc) || cc.isBlank()) {
            throw new IllegalArgumentException("缺少成本中心");
        }
        if (!(invoiceTitle instanceof String title) || title.isBlank()) {
            throw new IllegalArgumentException("缺少发票抬头");
        }
        Map<String, Object> output = new LinkedHashMap<>();
        output.put("summary", "报销单 " + DemoExpenseData.REIMBURSEMENT_ID + " 已提交，金额 ¥1,999.50");
        output.put("reimbursementId", DemoExpenseData.REIMBURSEMENT_ID);
        output.put("total", DemoExpenseData.TOTAL);
        output.put("costCenter", costCenter);
        return output;
    }
}
