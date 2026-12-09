package io.genui.core.contract;

import io.genui.core.protocol.UiAction;
import io.genui.core.protocol.UiComponent;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

class UiComponentCatalogTest {

    private final UiComponentCatalog catalog = UiComponentCatalog.standard();

    @Test
    void acceptsAValidForm() {
        UiComponent form = form(
                List.of(
                        field("costCenter", "text", true),
                        field("amount", "number", false),
                        field("travelDate", "date", false),
                        selectField("invoiceType", true)),
                List.of(submit("save")));

        catalog.validate(form);

        assertThat(catalog.supportedTypes())
                .containsExactlyInAnyOrder("form", "table", "chart.bar", "confirm", "notice");
    }

    @Test
    void rejectsUnknownComponentType() {
        UiComponent component = new UiComponent("c1", "iframe", 1, Map.of("src", "https://evil.example"), List.of());

        UiContractException error = catchThrowableOfType(() -> catalog.validate(component), UiContractException.class);

        assertThat(error.code()).isEqualTo("UNKNOWN_COMPONENT");
        assertThat(error.getMessage()).contains("iframe");
    }

    @Test
    void rejectsUnsupportedVersion() {
        UiComponent form = new UiComponent("f1", "form", 2,
                Map.of("title", "x", "fields", List.of(field("a", "text", false))),
                List.of(submit("save")));

        UiContractException error = catchThrowableOfType(() -> catalog.validate(form), UiContractException.class);

        assertThat(error.getMessage()).contains("version");
    }

    @Test
    void rejectsExtraProps() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("title", "报销");
        props.put("fields", List.of(field("a", "text", false)));
        props.put("html", "<img src=x onerror=alert(1)>");
        UiComponent form = new UiComponent("f1", "form", 1, props, List.of(submit("save")));

        UiContractException error = catchThrowableOfType(() -> catalog.validate(form), UiContractException.class);

        assertThat(error.getMessage()).contains("不允许的字段").contains("html");
    }

    @Test
    void rejectsSelectWithoutOptions() {
        UiComponent form = form(List.of(field("type", "select", true)), List.of(submit("save")));

        UiContractException error = catchThrowableOfType(() -> catalog.validate(form), UiContractException.class);

        assertThat(error.getMessage()).contains("options");
    }

    @Test
    void rejectsInvertedNumberRange() {
        Map<String, Object> field = field("amount", "number", false);
        field.put("min", 100);
        field.put("max", 10);
        UiComponent form = form(List.of(field), List.of(submit("save")));

        UiContractException error = catchThrowableOfType(() -> catalog.validate(form), UiContractException.class);

        assertThat(error.getMessage()).contains("min 不能大于 max");
    }

    @Test
    void rejectsDuplicateFieldNames() {
        UiComponent form = form(
                List.of(field("costCenter", "text", true), field("costCenter", "text", false)),
                List.of(submit("save")));

        UiContractException error = catchThrowableOfType(() -> catalog.validate(form), UiContractException.class);

        assertThat(error.getMessage()).contains("字段名重复");
    }

    @Test
    void rejectsDangerousSubmitOnForm() {
        UiComponent form = form(
                List.of(field("a", "text", false)),
                List.of(new UiAction("save", "提交", UiAction.Kind.SUBMIT, true)));

        UiContractException error = catchThrowableOfType(() -> catalog.validate(form), UiContractException.class);

        assertThat(error.getMessage()).contains("dangerous");
    }

    @Test
    void acceptsAValidConfirmCard() {
        UiComponent confirm = confirm();

        catalog.validate(confirm);
    }

    @Test
    void requiresDangerousFlagOnConfirm() {
        UiComponent confirm = new UiComponent("confirm1", "confirm", 1,
                Map.of("title", "确认提交？"),
                List.of(
                        new UiAction("ok", "确认", UiAction.Kind.CONFIRM, false),
                        new UiAction("cancel", "取消", UiAction.Kind.CANCEL, false)));

        UiContractException error = catchThrowableOfType(() -> catalog.validate(confirm), UiContractException.class);

        assertThat(error.getMessage()).contains("dangerous=true");
    }

    @Test
    void rejectsDuplicateColumnKeys() {
        UiComponent table = new UiComponent("t1", "table", 1, map(
                "columns", List.of(
                        map("key", "invoice", "label", "发票号"),
                        map("key", "invoice", "label", "另一个发票号")),
                "rows", List.of()), List.of());

        UiContractException error = catchThrowableOfType(() -> catalog.validate(table), UiContractException.class);

        assertThat(error.getMessage()).contains("列名重复");
    }

    @Test
    void rejectsRowKeyThatIsNotAColumn() {
        UiComponent table = new UiComponent("t1", "table", 1, map(
                "columns", List.of(map("key", "invoice", "label", "发票号")),
                "rows", List.of(map("invoice", "INV-1", "internalCost", 12.5))), List.of());

        UiContractException error = catchThrowableOfType(() -> catalog.validate(table), UiContractException.class);

        assertThat(error.getMessage()).contains("未声明的列").contains("internalCost");
    }

    @Test
    void rejectsNestedObjectsInTableCells() {
        UiComponent table = new UiComponent("t1", "table", 1, map(
                "columns", List.of(map("key", "invoice", "label", "发票号")),
                "rows", List.of(map("invoice", map("nested", "value")))), List.of());

        UiContractException error = catchThrowableOfType(() -> catalog.validate(table), UiContractException.class);

        assertThat(error.getMessage()).contains("只允许字符串、数字或布尔值");
    }

    @Test
    void rejectsDuplicateChartLabels() {
        UiComponent chart = new UiComponent("chart1", "chart.bar", 1, map(
                "title", "按类别统计",
                "series", List.of(
                        map("label", "住宿", "value", 10),
                        map("label", "住宿", "value", 20))), List.of());

        UiContractException error = catchThrowableOfType(() -> catalog.validate(chart), UiContractException.class);

        assertThat(error.getMessage()).contains("重复的标签");
    }

    @Test
    void rejectsUndeclaredActionKind() {
        UiComponent notice = new UiComponent("n1", "notice", 1,
                Map.of("level", "info", "message", "hello"),
                List.of(submit("save")));

        UiContractException error = catchThrowableOfType(() -> catalog.validate(notice), UiContractException.class);

        assertThat(error.getMessage()).contains("不允许 SUBMIT");
    }

    @Test
    void rejectsUnsafeIdentifiersAndLabels() {
        UiComponent form = new UiComponent("f<script>", "form", 1,
                Map.of("title", "x", "fields", List.of(field("a", "text", false))),
                List.of(new UiAction("save;drop", "这是一个特别特别特别特别特别长的按钮标签", UiAction.Kind.SUBMIT, false)));

        UiContractException error = catchThrowableOfType(() -> catalog.validate(form), UiContractException.class);

        assertThat(error.getMessage()).contains("componentId").contains("actionId");
    }

    @Test
    void rejectsTooManyFields() {
        List<Map<String, Object>> fields = new ArrayList<>();
        for (int i = 0; i < 13; i++) {
            fields.add(field("field" + i, "text", false));
        }
        UiComponent form = form(fields, List.of(submit("save")));

        UiContractException error = catchThrowableOfType(() -> catalog.validate(form), UiContractException.class);

        assertThat(error.getMessage()).contains("元素数量");
    }

    @Test
    void acceptsScalarTableValues() {
        UiComponent table = new UiComponent("t1", "table", 1, map(
                "title", "发票",
                "columns", List.of(
                        map("key", "invoice", "label", "发票号"),
                        map("key", "amount", "label", "金额", "align", "right")),
                "rows", List.of(map("invoice", "INV-1", "amount", 553.0))), List.of());

        catalog.validate(table);

        assertThat(table.type()).isEqualTo("table");
    }

    @Test
    void rejectsEmptyNoticeMessage() {
        UiComponent notice = new UiComponent("n1", "notice", 1,
                Map.of("level", "info", "message", ""), List.of());

        UiContractException error = catchThrowableOfType(() -> catalog.validate(notice), UiContractException.class);

        assertThat(error.getMessage()).contains("必填");
    }

    private static UiComponent form(List<Map<String, Object>> fields, List<UiAction> actions) {
        return new UiComponent("form1", "form", 1,
                Map.of("title", "补充报销信息", "fields", fields), actions);
    }

    private static UiComponent confirm() {
        return new UiComponent("confirm1", "confirm", 1, map(
                "title", "确认提交报销单？",
                "tone", "warning",
                "rows", List.of(map("label", "金额", "value", "¥1,999.50"))),
                List.of(
                        new UiAction("confirm_submit", "确认提交", UiAction.Kind.CONFIRM, true),
                        new UiAction("cancel_submit", "取消", UiAction.Kind.CANCEL, false)));
    }

    private static UiAction submit(String id) {
        return new UiAction(id, "提交", UiAction.Kind.SUBMIT, false);
    }

    private static Map<String, Object> field(String name, String type, boolean required) {
        return map("name", name, "label", name, "type", type, "required", required);
    }

    private static Map<String, Object> selectField(String name, boolean required) {
        Map<String, Object> field = field(name, "select", required);
        field.put("options", List.of(
                map("label", "专用发票", "value", "special"),
                map("label", "普通发票", "value", "normal")));
        return field;
    }

    @SafeVarargs
    private static <T> List<T> list(T... values) {
        return List.of(values);
    }

    private static Map<String, Object> map(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((String) pairs[i], pairs[i + 1]);
        }
        return map;
    }
}
