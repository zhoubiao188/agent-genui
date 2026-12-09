package io.genui.agent.tool;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Fixed fixtures for the offline demo. In a real system these come from the
 * expense service; keeping them in one place lets the scripted planner and the
 * tools agree on the same numbers.
 */
public final class DemoExpenseData {

    public static final double TOTAL = 1999.50;
    public static final String REIMBURSEMENT_ID = "BX20261209-0001";

    private DemoExpenseData() {
    }

    public static List<Map<String, Object>> invoices() {
        return List.of(
                map("invoice", "INV-202612-001", "item", "高铁票（成都东 → 上海虹桥）",
                        "date", "2026-12-02", "amount", 553.00),
                map("invoice", "INV-202612-002", "item", "酒店住宿（上海外滩 2 晚）",
                        "date", "2026-12-02", "amount", 1160.00),
                map("invoice", "INV-202612-003", "item", "客户接待餐费",
                        "date", "2026-12-03", "amount", 286.50));
    }

    public static List<Map<String, Object>> categorySeries() {
        return List.of(
                map("label", "交通", "value", 553.00),
                map("label", "住宿", "value", 1160.00),
                map("label", "餐饮", "value", 286.50));
    }

    private static Map<String, Object> map(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((String) pairs[i], pairs[i + 1]);
        }
        return map;
    }
}
