package io.genui.core.contract;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A deliberately small, dependency-free schema language for component props.
 *
 * <p>It is intentionally less expressive than JSON Schema: no $ref, no
 * recursion, no free-form regex from the model. Every rule here is fixed at
 * compile time, which makes validation cheap and impossible to weaponise with
 * a catastrophic-backtracking pattern.</p>
 */
public final class Schemas {

    private Schemas() {
    }

    public interface Schema {
        boolean required();

        void validate(String path, Object value, List<String> errors);
    }

    public record StringSchema(
            boolean required,
            int minLength,
            int maxLength,
            Set<String> allowed,
            Set<String> formats) implements Schema {

        public StringSchema {
            allowed = allowed == null ? null : Collections.unmodifiableSet(new LinkedHashSet<>(allowed));
            formats = formats == null ? null : Collections.unmodifiableSet(new LinkedHashSet<>(formats));
        }

        @Override
        public void validate(String path, Object value, List<String> errors) {
            if (value == null) {
                if (required) {
                    errors.add(path + ": 必填");
                }
                return;
            }
            if (!(value instanceof String s)) {
                errors.add(path + ": 必须是字符串");
                return;
            }
            if (required && s.isBlank()) {
                errors.add(path + ": 必填");
            }
            if (s.length() < minLength || s.length() > maxLength) {
                errors.add(path + ": 长度必须在 " + minLength + "~" + maxLength + " 之间");
            }
            if (allowed != null && !allowed.contains(s)) {
                errors.add(path + ": 必须是 " + allowed + " 之一");
            }
            if (formats != null) {
                for (String format : formats) {
                    if (!Formats.matches(format, s)) {
                        errors.add(path + ": 不是合法的 " + format + " 格式");
                    }
                }
            }
        }
    }

    public record NumberSchema(boolean required, boolean integerOnly, Double min, Double max) implements Schema {

        @Override
        public void validate(String path, Object value, List<String> errors) {
            if (value == null) {
                if (required) {
                    errors.add(path + ": 必填");
                }
                return;
            }
            if (!(value instanceof Number number)) {
                errors.add(path + ": 必须是数字");
                return;
            }
            double d = number.doubleValue();
            if (Double.isNaN(d) || Double.isInfinite(d)) {
                errors.add(path + ": 必须是有限数字");
                return;
            }
            if (integerOnly && d != Math.rint(d)) {
                errors.add(path + ": 必须是整数");
            }
            if (min != null && d < min) {
                errors.add(path + ": 不能小于 " + min);
            }
            if (max != null && d > max) {
                errors.add(path + ": 不能大于 " + max);
            }
        }
    }

    public record BooleanSchema(boolean required) implements Schema {

        @Override
        public void validate(String path, Object value, List<String> errors) {
            if (value == null) {
                if (required) {
                    errors.add(path + ": 必填");
                }
                return;
            }
            if (!(value instanceof Boolean)) {
                errors.add(path + ": 必须是布尔值");
            }
        }
    }

    /**
     * Strings, numbers and booleans only. Used for table cells and default
     * values, where we never want nested objects from an LLM.
     */
    public record ScalarSchema(boolean required, int maxLength) implements Schema {

        @Override
        public void validate(String path, Object value, List<String> errors) {
            if (value == null) {
                if (required) {
                    errors.add(path + ": 必填");
                }
                return;
            }
            if (value instanceof String s) {
                if (s.length() > maxLength) {
                    errors.add(path + ": 字符串长度不能超过 " + maxLength);
                }
                return;
            }
            if (value instanceof Number n) {
                double d = n.doubleValue();
                if (Double.isNaN(d) || Double.isInfinite(d)) {
                    errors.add(path + ": 必须是有限数字");
                }
                return;
            }
            if (!(value instanceof Boolean)) {
                errors.add(path + ": 只允许字符串、数字或布尔值");
            }
        }
    }

    public record ArraySchema(boolean required, int minItems, int maxItems, Schema item) implements Schema {

        @Override
        public void validate(String path, Object value, List<String> errors) {
            if (value == null) {
                if (required) {
                    errors.add(path + ": 必填");
                }
                return;
            }
            if (!(value instanceof List<?> list)) {
                errors.add(path + ": 必须是数组");
                return;
            }
            if (list.size() < minItems || list.size() > maxItems) {
                errors.add(path + ": 元素数量必须在 " + minItems + "~" + maxItems + " 之间");
            }
            for (int i = 0; i < list.size(); i++) {
                item.validate(path + "[" + i + "]", list.get(i), errors);
            }
        }
    }

    public record ObjectSchema(boolean required, Map<String, Schema> properties) implements Schema {

        public ObjectSchema {
            properties = Collections.unmodifiableMap(new LinkedHashMap<>(properties));
        }

        @Override
        public void validate(String path, Object value, List<String> errors) {
            if (value == null) {
                if (required) {
                    errors.add(path + ": 必填");
                }
                return;
            }
            if (!(value instanceof Map<?, ?> map)) {
                errors.add(path + ": 必须是对象");
                return;
            }
            for (Object key : map.keySet()) {
                if (!(key instanceof String name) || !properties.containsKey(name)) {
                    errors.add(path + "." + key + ": 不允许的字段");
                }
            }
            properties.forEach((name, schema) ->
                    schema.validate(path + "." + name, map.get(name), errors));
        }
    }

    /**
     * Free-form string-keyed map with scalar values. Used for table rows; the
     * catalog additionally checks that every row key is a declared column.
     */
    public record MapSchema(boolean required, int maxKeys, Schema valueSchema) implements Schema {

        @Override
        public void validate(String path, Object value, List<String> errors) {
            if (value == null) {
                if (required) {
                    errors.add(path + ": 必填");
                }
                return;
            }
            if (!(value instanceof Map<?, ?> map)) {
                errors.add(path + ": 必须是对象");
                return;
            }
            if (map.size() > maxKeys) {
                errors.add(path + ": 字段数量不能超过 " + maxKeys);
            }
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (!(entry.getKey() instanceof String key) || key.length() > 40) {
                    errors.add(path + ": 非法的字段名");
                    continue;
                }
                valueSchema.validate(path + "." + key, entry.getValue(), errors);
            }
        }
    }

    static final class Formats {

        private Formats() {
        }

        static boolean matches(String format, String value) {
            return switch (format) {
                case "email" -> value.matches("^[^@\\s]{1,64}@[^@\\s]{1,255}\\.[A-Za-z]{2,10}$");
                case "phone" -> value.matches("^1[3-9]\\d{9}$");
                case "date" -> isDate(value);
                case "none" -> true;
                default -> false;
            };
        }

        private static boolean isDate(String value) {
            try {
                LocalDate.parse(value);
                return true;
            } catch (DateTimeParseException e) {
                return false;
            }
        }
    }

    public static StringSchema str(boolean required, int maxLength) {
        return new StringSchema(required, 0, maxLength, null, null);
    }

    public static StringSchema str(boolean required, int minLength, int maxLength) {
        return new StringSchema(required, minLength, maxLength, null, null);
    }

    public static StringSchema enumStr(boolean required, String... values) {
        return new StringSchema(required, 0, 64, new LinkedHashSet<>(List.of(values)), null);
    }

    public static StringSchema date(boolean required) {
        return new StringSchema(required, 10, 10, null, Set.of("date"));
    }

    public static StringSchema formatted(boolean required, int maxLength, String... formats) {
        return new StringSchema(required, 0, maxLength, null, new LinkedHashSet<>(List.of(formats)));
    }

    public static NumberSchema num(boolean required, Double min, Double max) {
        return new NumberSchema(required, false, min, max);
    }

    public static NumberSchema integer(boolean required, Double min, Double max) {
        return new NumberSchema(required, true, min, max);
    }

    public static BooleanSchema bool(boolean required) {
        return new BooleanSchema(required);
    }

    public static ScalarSchema scalar(boolean required, int maxLength) {
        return new ScalarSchema(required, maxLength);
    }

    public static ArraySchema array(boolean required, int minItems, int maxItems, Schema item) {
        return new ArraySchema(required, minItems, maxItems, item);
    }

    public static ObjectSchema object(boolean required, Map<String, Schema> properties) {
        return new ObjectSchema(required, properties);
    }

    public static MapSchema mapOf(boolean required, int maxKeys, Schema valueSchema) {
        return new MapSchema(required, maxKeys, valueSchema);
    }

    public static Map<String, Schema> fields(Object... pairs) {
        if (pairs.length % 2 != 0) {
            throw new IllegalArgumentException("fields() expects name/schema pairs");
        }
        Map<String, Schema> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((String) pairs[i], (Schema) pairs[i + 1]);
        }
        return map;
    }

    public static List<String> emptyErrors() {
        return new ArrayList<>();
    }
}
