package io.genui.core.contract;

import io.genui.core.protocol.UiAction;
import io.genui.core.protocol.UiComponent;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Validates the payload a user sends back from a generated component.
 *
 * <p>The client is not trusted: it may replay old components, invent fields,
 * post a form action twice, or send a confirm for a component that never
 * declared one. The only source of truth is the component that was actually
 * rendered in this run.</p>
 */
public final class UiActionValidator {

    private static final int MAX_PAYLOAD_KEYS = 20;
    private static final int MAX_TEXT_LENGTH = 500;

    public Map<String, Object> validate(UiComponent component, String actionId, Map<String, Object> payload) {
        if (component == null) {
            throw new UiContractException("COMPONENT_NOT_FOUND", "组件不存在");
        }
        if (actionId == null || actionId.isBlank()) {
            throw new UiContractException("ACTION_NOT_FOUND", "actionId 不能为空");
        }
        UiAction action = component.actions().stream()
                .filter(candidate -> actionId.equals(candidate.actionId()))
                .findFirst()
                .orElseThrow(() -> new UiContractException(
                        "ACTION_NOT_FOUND", "组件 " + component.componentId() + " 没有声明动作 " + actionId));
        Map<String, Object> values = payload == null ? Map.of() : payload;
        if (values.size() > MAX_PAYLOAD_KEYS) {
            throw new UiContractException("INVALID_ACTION_PAYLOAD", "payload 字段数量不能超过 " + MAX_PAYLOAD_KEYS);
        }
        return switch (action.kind()) {
            case SUBMIT -> validateFormSubmit(component, values);
            case CONFIRM, CANCEL -> validateNote(values);
        };
    }

    private Map<String, Object> validateFormSubmit(UiComponent component, Map<String, Object> payload) {
        if (!"form".equals(component.type())) {
            throw new UiContractException("INVALID_ACTION", "只有 form 组件支持 submit 动作");
        }
        Object rawFields = component.props().get("fields");
        if (!(rawFields instanceof List<?> fields)) {
            throw new UiContractException("INVALID_COMPONENT", "form 缺少 fields");
        }
        Map<String, Map<?, ?>> declared = new LinkedHashMap<>();
        for (Object item : fields) {
            if (item instanceof Map<?, ?> field && field.get("name") instanceof String name) {
                declared.put(name, field);
            }
        }
        Set<String> unknown = new HashSet<>(payload.keySet());
        unknown.removeAll(declared.keySet());
        if (!unknown.isEmpty()) {
            throw new UiContractException("INVALID_ACTION_PAYLOAD", "payload 包含未声明的字段: " + unknown);
        }
        Map<String, Object> normalized = new LinkedHashMap<>();
        for (Map.Entry<String, Map<?, ?>> entry : declared.entrySet()) {
            String name = entry.getKey();
            Map<?, ?> field = entry.getValue();
            Object value = payload.get(name);
            boolean required = Boolean.TRUE.equals(field.get("required"));
            String type = field.get("type") instanceof String s ? s : "text";
            if (value == null || (value instanceof String s && s.isBlank())) {
                if (required) {
                    throw new UiContractException("INVALID_ACTION_PAYLOAD", "payload." + name + ": 必填");
                }
                continue;
            }
            Object checked = switch (type) {
                case "number" -> validateNumber(name, field, value);
                case "date" -> validateDate(name, value);
                case "select" -> validateSelect(name, field, value);
                default -> validateText(name, field, value);
            };
            normalized.put(name, checked);
        }
        return normalized;
    }

    private Object validateNumber(String name, Map<?, ?> field, Object value) {
        if (!(value instanceof Number number)) {
            throw new UiContractException("INVALID_ACTION_PAYLOAD", "payload." + name + ": 必须是数字");
        }
        double d = number.doubleValue();
        if (Double.isNaN(d) || Double.isInfinite(d)) {
            throw new UiContractException("INVALID_ACTION_PAYLOAD", "payload." + name + ": 必须是有限数字");
        }
        if (field.get("min") instanceof Number min && d < min.doubleValue()) {
            throw new UiContractException("INVALID_ACTION_PAYLOAD", "payload." + name + ": 不能小于 " + min);
        }
        if (field.get("max") instanceof Number max && d > max.doubleValue()) {
            throw new UiContractException("INVALID_ACTION_PAYLOAD", "payload." + name + ": 不能大于 " + max);
        }
        return number;
    }

    private Object validateDate(String name, Object value) {
        if (!(value instanceof String text)) {
            throw new UiContractException("INVALID_ACTION_PAYLOAD", "payload." + name + ": 必须是 yyyy-MM-dd 字符串");
        }
        try {
            LocalDate.parse(text);
        } catch (DateTimeParseException e) {
            throw new UiContractException("INVALID_ACTION_PAYLOAD", "payload." + name + ": 不是合法日期");
        }
        return text;
    }

    private Object validateSelect(String name, Map<?, ?> field, Object value) {
        if (!(value instanceof String text)) {
            throw new UiContractException("INVALID_ACTION_PAYLOAD", "payload." + name + ": 必须是字符串");
        }
        Object options = field.get("options");
        boolean found = options instanceof List<?> list && list.stream()
                .anyMatch(option -> option instanceof Map<?, ?> map && text.equals(map.get("value")));
        if (!found) {
            throw new UiContractException("INVALID_ACTION_PAYLOAD", "payload." + name + ": 不在可选项范围内");
        }
        return text;
    }

    private Object validateText(String name, Map<?, ?> field, Object value) {
        if (!(value instanceof String text)) {
            throw new UiContractException("INVALID_ACTION_PAYLOAD", "payload." + name + ": 必须是字符串");
        }
        if (text.length() > MAX_TEXT_LENGTH) {
            throw new UiContractException("INVALID_ACTION_PAYLOAD", "payload." + name + ": 长度不能超过 " + MAX_TEXT_LENGTH);
        }
        String format = field.get("format") instanceof String s ? s : "none";
        if ("email".equals(format) && !text.matches("^[^@\\s]{1,64}@[^@\\s]{1,255}\\.[A-Za-z]{2,10}$")) {
            throw new UiContractException("INVALID_ACTION_PAYLOAD", "payload." + name + ": 邮箱格式不正确");
        }
        if ("phone".equals(format) && !text.matches("^1[3-9]\\d{9}$")) {
            throw new UiContractException("INVALID_ACTION_PAYLOAD", "payload." + name + ": 手机号格式不正确");
        }
        return text;
    }

    private Map<String, Object> validateNote(Map<String, Object> payload) {
        for (String key : payload.keySet()) {
            if (!"note".equals(key)) {
                throw new UiContractException("INVALID_ACTION_PAYLOAD", "payload." + key + ": confirm/cancel 动作只允许 note 字段");
            }
        }
        Object note = payload.get("note");
        if (note != null) {
            if (!(note instanceof String text)) {
                throw new UiContractException("INVALID_ACTION_PAYLOAD", "payload.note: 必须是字符串");
            }
            if (text.length() > 300) {
                throw new UiContractException("INVALID_ACTION_PAYLOAD", "payload.note: 长度不能超过 300");
            }
        }
        return note == null ? Map.of() : Map.of("note", note);
    }

    static String normalise(String value) {
        return value.toLowerCase(Locale.ROOT);
    }
}
