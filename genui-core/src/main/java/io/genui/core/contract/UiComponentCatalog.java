package io.genui.core.contract;

import io.genui.core.protocol.UiAction;
import io.genui.core.protocol.UiComponent;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The allowlist for generated UI.
 *
 * <p>Every component that reaches the browser must pass through this catalog.
 * It answers three questions: is the type known, do the props match the
 * component contract, and are the actions legal for this component? Components
 * are pure data, so rejecting an invalid one is a validation error, never a
 * partially rendered page.</p>
 */
public final class UiComponentCatalog {

    public static final int MAX_COMPONENTS_PER_RUN = 24;
    public static final int MAX_ACTIONS_PER_COMPONENT = 4;

    private static final Pattern COMPONENT_ID = Pattern.compile("^[A-Za-z][A-Za-z0-9_-]{0,63}$");
    private static final Pattern ACTION_ID = Pattern.compile("^[A-Za-z][A-Za-z0-9_]{0,39}$");
    private static final Pattern COLUMN_KEY = Pattern.compile("^[A-Za-z][A-Za-z0-9_]{0,39}$");

    private final Map<String, ComponentSpec> specs;

    private UiComponentCatalog(Map<String, ComponentSpec> specs) {
        this.specs = Map.copyOf(specs);
    }

    public static UiComponentCatalog standard() {
        Map<String, ComponentSpec> specs = new LinkedHashMap<>();
        specs.put("form", formSpec());
        specs.put("table", tableSpec());
        specs.put("chart.bar", chartSpec());
        specs.put("confirm", confirmSpec());
        specs.put("notice", noticeSpec());
        return new UiComponentCatalog(specs);
    }

    public Set<String> supportedTypes() {
        return specs.keySet();
    }

    public ComponentSpec spec(String type) {
        return specs.get(type);
    }

    public void validate(UiComponent component) {
        if (component == null) {
            throw new UiContractException("INVALID_COMPONENT", "component 不能为空");
        }
        List<String> errors = new ArrayList<>();
        if (component.componentId() == null || !COMPONENT_ID.matcher(component.componentId()).matches()) {
            errors.add("componentId: 必须匹配 " + COMPONENT_ID.pattern());
        }
        ComponentSpec spec = specs.get(component.type());
        if (spec == null) {
            throw new UiContractException("UNKNOWN_COMPONENT", "未注册的组件类型: " + component.type());
        }
        if (component.version() != spec.version()) {
            errors.add("version: 期望 " + spec.version() + "，实际 " + component.version());
        }
        if (component.actions().size() > MAX_ACTIONS_PER_COMPONENT) {
            errors.add("actions: 最多 " + MAX_ACTIONS_PER_COMPONENT + " 个");
        }
        spec.props().validate("props", component.props(), errors);
        validateActions(component, spec, errors);
        if (spec.extra() != null) {
            spec.extra().validate(component, errors);
        }
        if (!errors.isEmpty()) {
            throw new UiContractException(
                    "INVALID_COMPONENT",
                    "组件 " + component.type() + " 不符合契约: " + String.join("; ", errors));
        }
    }

    private void validateActions(UiComponent component, ComponentSpec spec, List<String> errors) {
        Set<String> ids = new HashSet<>();
        Map<UiAction.Kind, Integer> counts = new EnumMap<>(UiAction.Kind.class);
        for (UiAction action : component.actions()) {
            if (action == null) {
                errors.add("actions: 不能包含 null");
                continue;
            }
            if (action.actionId() == null || !ACTION_ID.matcher(action.actionId()).matches()) {
                errors.add("actions: actionId 必须匹配 " + ACTION_ID.pattern());
            } else if (!ids.add(action.actionId())) {
                errors.add("actions: actionId 重复: " + action.actionId());
            }
            if (action.label() == null || action.label().isBlank() || action.label().length() > 30) {
                errors.add("actions." + action.actionId() + ".label: 长度必须在 1~30 之间");
            }
            if (action.kind() == null) {
                errors.add("actions." + action.actionId() + ".kind: 必填");
                continue;
            }
            counts.merge(action.kind(), 1, Integer::sum);
            boolean declared = spec.actions().stream().anyMatch(rule -> rule.kind() == action.kind());
            if (!declared) {
                errors.add("actions: 组件 " + component.type() + " 不允许 " + action.kind() + " 动作");
            }
        }
        for (ComponentSpec.ActionRule rule : spec.actions()) {
            int count = counts.getOrDefault(rule.kind(), 0);
            if (count < rule.min() || count > rule.max()) {
                errors.add("actions: " + rule.kind() + " 动作数量必须在 " + rule.min() + "~" + rule.max() + " 之间");
            }
        }
    }

    private static ComponentSpec formSpec() {
        Schemas.Schema field = Schemas.object(false, Schemas.fields(
                "name", Schemas.str(true, 1, 40),
                "label", Schemas.str(true, 1, 40),
                "type", Schemas.enumStr(true, "text", "number", "date", "select"),
                "required", Schemas.bool(false),
                "placeholder", Schemas.str(false, 0, 60),
                "defaultValue", Schemas.scalar(false, 100),
                "options", Schemas.array(false, 1, 20, Schemas.object(true, Schemas.fields(
                        "label", Schemas.str(true, 1, 40),
                        "value", Schemas.str(true, 1, 80)))),
                "min", Schemas.num(false, null, null),
                "max", Schemas.num(false, null, null),
                "format", Schemas.enumStr(false, "none", "email", "phone")));

        Schemas.ObjectSchema props = Schemas.object(true, Schemas.fields(
                "title", Schemas.str(true, 1, 80),
                "description", Schemas.str(false, 0, 300),
                "submitLabel", Schemas.str(false, 1, 20),
                "fields", Schemas.array(true, 1, 12, field)));

        return new ComponentSpec("form", 1, props,
                List.of(new ComponentSpec.ActionRule(UiAction.Kind.SUBMIT, 1, 1)),
                UiComponentCatalog::validateFormExtra);
    }

    private static ComponentSpec tableSpec() {
        Schemas.ObjectSchema props = Schemas.object(true, Schemas.fields(
                "title", Schemas.str(false, 0, 80),
                "emptyText", Schemas.str(false, 0, 80),
                "columns", Schemas.array(true, 1, 8, Schemas.object(true, Schemas.fields(
                        "key", Schemas.str(true, 1, 40),
                        "label", Schemas.str(true, 1, 40),
                        "align", Schemas.enumStr(false, "left", "right", "center")))),
                "rows", Schemas.array(true, 0, 50, Schemas.mapOf(false, 20, Schemas.scalar(false, 100)))));

        return new ComponentSpec("table", 1, props, List.of(), UiComponentCatalog::validateTableExtra);
    }

    private static ComponentSpec chartSpec() {
        Schemas.ObjectSchema props = Schemas.object(true, Schemas.fields(
                "title", Schemas.str(true, 1, 80),
                "unit", Schemas.str(false, 0, 10),
                "series", Schemas.array(true, 1, 12, Schemas.object(true, Schemas.fields(
                        "label", Schemas.str(true, 1, 20),
                        "value", Schemas.num(true, 0.0, 1_000_000_000.0))))));

        return new ComponentSpec("chart.bar", 1, props, List.of(), UiComponentCatalog::validateChartExtra);
    }

    private static ComponentSpec confirmSpec() {
        Schemas.ObjectSchema props = Schemas.object(true, Schemas.fields(
                "title", Schemas.str(true, 1, 80),
                "description", Schemas.str(false, 0, 300),
                "tone", Schemas.enumStr(false, "default", "warning", "danger"),
                "rows", Schemas.array(false, 0, 10, Schemas.object(true, Schemas.fields(
                        "label", Schemas.str(true, 1, 40),
                        "value", Schemas.str(true, 1, 80))))));

        return new ComponentSpec("confirm", 1, props,
                List.of(
                        new ComponentSpec.ActionRule(UiAction.Kind.CONFIRM, 1, 1),
                        new ComponentSpec.ActionRule(UiAction.Kind.CANCEL, 1, 1)),
                UiComponentCatalog::validateConfirmExtra);
    }

    private static ComponentSpec noticeSpec() {
        Schemas.ObjectSchema props = Schemas.object(true, Schemas.fields(
                "level", Schemas.enumStr(true, "info", "success", "warning", "error"),
                "title", Schemas.str(false, 0, 60),
                "message", Schemas.str(true, 1, 300)));

        return new ComponentSpec("notice", 1, props, List.of(), null);
    }

    private static void validateFormExtra(UiComponent component, List<String> errors) {
        Object rawFields = component.props().get("fields");
        if (!(rawFields instanceof List<?> fields)) {
            return;
        }
        Set<String> names = new HashSet<>();
        for (int i = 0; i < fields.size(); i++) {
            if (!(fields.get(i) instanceof Map<?, ?> field)) {
                continue;
            }
            String name = field.get("name") instanceof String s ? s : null;
            if (name != null && !names.add(name)) {
                errors.add("props.fields[" + i + "].name: 字段名重复: " + name);
            }
            String type = field.get("type") instanceof String s ? s : null;
            Object options = field.get("options");
            if ("select".equals(type)) {
                if (!(options instanceof List<?> list) || list.isEmpty()) {
                    errors.add("props.fields[" + i + "].options: select 类型必须提供非空 options");
                }
            } else if (options != null) {
                errors.add("props.fields[" + i + "].options: 只有 select 类型可以配置 options");
            }
            if (!"number".equals(type) && (field.get("min") != null || field.get("max") != null)) {
                errors.add("props.fields[" + i + "]: 只有 number 类型可以配置 min/max");
            }
            if ((field.get("format") != null) && !"text".equals(type) && !"none".equals(field.get("format"))) {
                errors.add("props.fields[" + i + "].format: 只有 text 类型可以配置 format");
            }
            if ("number".equals(type)
                    && field.get("min") instanceof Number min
                    && field.get("max") instanceof Number max
                    && min.doubleValue() > max.doubleValue()) {
                errors.add("props.fields[" + i + "]: min 不能大于 max");
            }
            Object defaultValue = field.get("defaultValue");
            if (defaultValue != null) {
                if ("number".equals(type) && !(defaultValue instanceof Number)) {
                    errors.add("props.fields[" + i + "].defaultValue: number 字段的默认值必须是数字");
                }
                if ("select".equals(type)) {
                    if (!(defaultValue instanceof String dv)) {
                        errors.add("props.fields[" + i + "].defaultValue: select 字段的默认值必须是字符串");
                    } else if (options instanceof List<?> list
                            && list.stream().noneMatch(o -> o instanceof Map<?, ?> m && dv.equals(m.get("value")))) {
                        errors.add("props.fields[" + i + "].defaultValue: 必须存在于 options 中");
                    }
                }
                if (("text".equals(type) || "date".equals(type)) && !(defaultValue instanceof String)) {
                    errors.add("props.fields[" + i + "].defaultValue: " + type + " 字段的默认值必须是字符串");
                }
                if ("date".equals(type) && defaultValue instanceof String dv && !dv.isBlank()) {
                    try {
                        LocalDate.parse(dv);
                    } catch (DateTimeParseException e) {
                        errors.add("props.fields[" + i + "].defaultValue: 不是合法日期，格式应为 yyyy-MM-dd");
                    }
                }
            }
            if ("select".equals(type) && options instanceof List<?> list) {
                Set<String> values = new HashSet<>();
                for (Object option : list) {
                    if (option instanceof Map<?, ?> map && map.get("value") instanceof String value
                            && !values.add(value)) {
                        errors.add("props.fields[" + i + "].options: value 重复: " + value);
                    }
                }
            }
        }
        for (UiAction action : component.actions()) {
            if (action != null && action.kind() == UiAction.Kind.SUBMIT && action.dangerous()) {
                errors.add("actions: form 的 submit 动作不应标记为 dangerous");
            }
        }
    }

    private static void validateTableExtra(UiComponent component, List<String> errors) {
        Object rawColumns = component.props().get("columns");
        if (!(rawColumns instanceof List<?> columns)) {
            return;
        }
        Set<String> columnKeys = new HashSet<>();
        for (int i = 0; i < columns.size(); i++) {
            if (!(columns.get(i) instanceof Map<?, ?> column)) {
                continue;
            }
            String key = column.get("key") instanceof String s ? s : null;
            if (key != null && !COLUMN_KEY.matcher(key).matches()) {
                errors.add("props.columns[" + i + "].key: 必须匹配 " + COLUMN_KEY.pattern());
            }
            if (key != null && !columnKeys.add(key)) {
                errors.add("props.columns[" + i + "].key: 列名重复: " + key);
            }
        }
        Object rawRows = component.props().get("rows");
        if (rawRows instanceof List<?> rows) {
            for (int i = 0; i < rows.size(); i++) {
                if (!(rows.get(i) instanceof Map<?, ?> row)) {
                    continue;
                }
                for (Object key : row.keySet()) {
                    if (!(key instanceof String name) || !columnKeys.contains(name)) {
                        errors.add("props.rows[" + i + "]." + key + ": 未声明的列");
                    }
                }
            }
        }
    }

    private static void validateChartExtra(UiComponent component, List<String> errors) {
        Object rawSeries = component.props().get("series");
        if (!(rawSeries instanceof List<?> series)) {
            return;
        }
        Set<String> labels = new HashSet<>();
        for (int i = 0; i < series.size(); i++) {
            if (series.get(i) instanceof Map<?, ?> point
                    && point.get("label") instanceof String label
                    && !labels.add(label)) {
                errors.add("props.series[" + i + "].label: 重复的标签: " + label);
            }
        }
    }

    private static void validateConfirmExtra(UiComponent component, List<String> errors) {
        for (UiAction action : component.actions()) {
            if (action == null || action.kind() == null) {
                continue;
            }
            if (action.kind() == UiAction.Kind.CONFIRM && !action.dangerous()) {
                errors.add("actions." + action.actionId() + ": 变更业务状态的 confirm 动作必须标记 dangerous=true");
            }
            if (action.kind() == UiAction.Kind.CANCEL && action.dangerous()) {
                errors.add("actions." + action.actionId() + ": cancel 动作不应标记 dangerous");
            }
        }
    }
}
