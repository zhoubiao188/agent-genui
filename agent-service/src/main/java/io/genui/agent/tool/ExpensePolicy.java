package io.genui.agent.tool;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * A tiny, deterministic expense policy. In a real system this would be a
 * database lookup; the shape is what matters here.
 */
public final class ExpensePolicy {

    public record Rule(
            String category,
            String label,
            double limit,
            boolean receiptRequired,
            boolean approvalRequired,
            String note) {
    }

    private static final Map<String, Rule> RULES = rules();

    private ExpensePolicy() {
    }

    public static Rule forCategory(String rawCategory) {
        String category = rawCategory == null ? "" : rawCategory.trim().toLowerCase(Locale.ROOT);
        return RULES.getOrDefault(category, RULES.get("other"));
    }

    public static Rule forText(String text) {
        String value = text == null ? "" : text;
        if (containsAny(value, "差旅", "住宿", "酒店", "机票", "火车", "打车", "交通")) {
            return RULES.get("travel");
        }
        if (containsAny(value, "餐", "饭", "咖啡", "下午茶")) {
            return RULES.get("meal");
        }
        if (containsAny(value, "办公", "文具", "耗材", "设备")) {
            return RULES.get("office");
        }
        if (containsAny(value, "招待", "客户", "宴请")) {
            return RULES.get("entertainment");
        }
        return RULES.get("other");
    }

    private static boolean containsAny(String text, String... keywords) {
        for (String keyword : keywords) {
            if (text.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    private static Map<String, Rule> rules() {
        Map<String, Rule> map = new LinkedHashMap<>();
        map.put("travel", new Rule("travel", "差旅", 2000.00, true, true,
                "差旅单笔上限 ¥2,000，需提供发票；超过上限需部门负责人审批。"));
        map.put("meal", new Rule("meal", "餐饮", 200.00, true, false,
                "工作餐单笔上限 ¥200，需提供发票。"));
        map.put("office", new Rule("office", "办公", 1000.00, false, false,
                "办公用品单笔上限 ¥1,000。"));
        map.put("entertainment", new Rule("entertainment", "业务招待", 800.00, true, true,
                "业务招待单笔上限 ¥800，必须提前审批。"));
        map.put("other", new Rule("other", "其他", 500.00, true, false,
                "其他费用单笔上限 ¥500，需提供说明。"));
        return Map.copyOf(map);
    }

    public static Map<String, Object> toMap(Rule rule) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("category", rule.category());
        result.put("label", rule.label());
        result.put("limit", rule.limit());
        result.put("receiptRequired", rule.receiptRequired());
        result.put("approvalRequired", rule.approvalRequired());
        result.put("note", rule.note());
        return result;
    }
}
