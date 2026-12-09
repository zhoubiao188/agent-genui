package io.genui.agent.tool;

import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class LookupDraftTool implements AgentTool {

    @Override
    public String name() {
        return "expense.lookupDraft";
    }

    @Override
    public Map<String, Object> execute(Map<String, Object> arguments, Map<String, Object> collected) {
        Map<String, Object> output = new LinkedHashMap<>();
        output.put("summary", "读取到 3 张发票，合计 ¥1,999.50");
        output.put("invoiceCount", 3);
        output.put("total", DemoExpenseData.TOTAL);
        return output;
    }
}
