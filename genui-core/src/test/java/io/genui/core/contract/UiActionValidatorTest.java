package io.genui.core.contract;

import io.genui.core.protocol.UiAction;
import io.genui.core.protocol.UiComponent;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

class UiActionValidatorTest {

    private final UiActionValidator validator = new UiActionValidator();

    private final UiComponent form = new UiComponent("form1", "form", 1, map(
            "title", "补充信息",
            "fields", List.of(
                    field("costCenter", "text", true, "none"),
                    field("amount", "number", false, "none"),
                    field("travelDate", "date", false, "none"),
                    field("email", "text", false, "email"),
                    selectField("invoiceType", true))),
            List.of(new UiAction("save", "提交", UiAction.Kind.SUBMIT, false)));

    @Test
    void acceptsAValidSubmitAndNormalisesValues() {
        Map<String, Object> payload = map(
                "costCenter", "CC-1001",
                "amount", 1999.5,
                "travelDate", "2026-12-08",
                "email", "dev@example.com",
                "invoiceType", "special");

        Map<String, Object> result = validator.validate(form, "save", payload);

        assertThat(result).containsEntry("costCenter", "CC-1001")
                .containsEntry("amount", 1999.5)
                .containsEntry("invoiceType", "special");
    }

    @Test
    void rejectsMissingRequiredField() {
        UiContractException error = catchThrowableOfType(
                () -> validator.validate(form, "save", Map.of("invoiceType", "special")),
                UiContractException.class);

        assertThat(error.code()).isEqualTo("INVALID_ACTION_PAYLOAD");
        assertThat(error.getMessage()).contains("costCenter").contains("必填");
    }

    @Test
    void rejectsUnknownField() {
        UiContractException error = catchThrowableOfType(
                () -> validator.validate(form, "save", map("costCenter", "CC-1", "invoiceType", "special", "admin", true)),
                UiContractException.class);

        assertThat(error.getMessage()).contains("未声明的字段").contains("admin");
    }

    @Test
    void rejectsNumberSentAsString() {
        UiContractException error = catchThrowableOfType(
                () -> validator.validate(form, "save", map(
                        "costCenter", "CC-1", "invoiceType", "special", "amount", "1999.5")),
                UiContractException.class);

        assertThat(error.getMessage()).contains("payload.amount").contains("数字");
    }

    @Test
    void rejectsSelectValueOutsideOptions() {
        UiContractException error = catchThrowableOfType(
                () -> validator.validate(form, "save", map("costCenter", "CC-1", "invoiceType", "offshore")),
                UiContractException.class);

        assertThat(error.getMessage()).contains("invoiceType").contains("可选项");
    }

    @Test
    void rejectsMalformedEmail() {
        UiContractException error = catchThrowableOfType(
                () -> validator.validate(form, "save", map(
                        "costCenter", "CC-1", "invoiceType", "special", "email", "not-an-email")),
                UiContractException.class);

        assertThat(error.getMessage()).contains("邮箱格式");
    }

    @Test
    void rejectsMalformedDate() {
        UiContractException error = catchThrowableOfType(
                () -> validator.validate(form, "save", map(
                        "costCenter", "CC-1", "invoiceType", "special", "travelDate", "2026-13-40")),
                UiContractException.class);

        assertThat(error.getMessage()).contains("合法日期");
    }

    @Test
    void acceptsAConfirmWithNote() {
        UiComponent confirm = new UiComponent("c1", "confirm", 1, Map.of("title", "确认？"),
                List.of(
                        new UiAction("ok", "确认", UiAction.Kind.CONFIRM, true),
                        new UiAction("cancel", "取消", UiAction.Kind.CANCEL, false)));

        Map<String, Object> result = validator.validate(confirm, "ok", Map.of("note", "金额已核对"));

        assertThat(result).containsEntry("note", "金额已核对");
    }

    @Test
    void rejectsExtraPayloadOnConfirm() {
        UiComponent confirm = new UiComponent("c1", "confirm", 1, Map.of("title", "确认？"),
                List.of(
                        new UiAction("ok", "确认", UiAction.Kind.CONFIRM, true),
                        new UiAction("cancel", "取消", UiAction.Kind.CANCEL, false)));

        UiContractException error = catchThrowableOfType(
                () -> validator.validate(confirm, "ok", Map.of("amount", 1)),
                UiContractException.class);

        assertThat(error.getMessage()).contains("只允许 note");
    }

    @Test
    void rejectsUndeclaredAction() {
        UiContractException error = catchThrowableOfType(
                () -> validator.validate(form, "delete_all", Map.of()),
                UiContractException.class);

        assertThat(error.code()).isEqualTo("ACTION_NOT_FOUND");
    }

    @Test
    void rejectsSubmitOnNonFormComponent() {
        UiComponent notice = new UiComponent("n1", "notice", 1,
                Map.of("level", "info", "message", "hello"),
                List.of(new UiAction("save", "提交", UiAction.Kind.SUBMIT, false)));

        UiContractException error = catchThrowableOfType(
                () -> validator.validate(notice, "save", Map.of()),
                UiContractException.class);

        assertThat(error.getMessage()).contains("只有 form");
    }

    @Test
    void rejectsNumberOutsideDeclaredRange() {
        UiComponent bounded = new UiComponent("form2", "form", 1, map(
                "title", "x",
                "fields", List.of(numberField("amount", 0, 1000))),
                List.of(new UiAction("save", "提交", UiAction.Kind.SUBMIT, false)));

        UiContractException error = catchThrowableOfType(
                () -> validator.validate(bounded, "save", Map.of("amount", 1001)),
                UiContractException.class);

        assertThat(error.getMessage()).contains("不能大于");
    }

    @Test
    void rejectsOversizedPayload() {
        Map<String, Object> payload = new LinkedHashMap<>();
        for (int i = 0; i < 21; i++) {
            payload.put("k" + i, "v");
        }

        UiContractException error = catchThrowableOfType(
                () -> validator.validate(form, "save", payload),
                UiContractException.class);

        assertThat(error.getMessage()).contains("字段数量");
    }

    private static Map<String, Object> field(String name, String type, boolean required, String format) {
        return map("name", name, "label", name, "type", type, "required", required, "format", format);
    }

    private static Map<String, Object> numberField(String name, double min, double max) {
        return map("name", name, "label", name, "type", "number", "required", false, "min", min, "max", max);
    }

    private static Map<String, Object> selectField(String name, boolean required) {
        return map(
                "name", name, "label", name, "type", "select", "required", required,
                "options", List.of(
                        map("label", "专用发票", "value", "special"),
                        map("label", "普通发票", "value", "normal")));
    }

    private static Map<String, Object> map(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((String) pairs[i], pairs[i + 1]);
        }
        return map;
    }
}
