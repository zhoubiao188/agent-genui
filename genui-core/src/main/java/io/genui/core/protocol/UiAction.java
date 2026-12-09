package io.genui.core.protocol;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * An action the user can trigger from a generated component.
 *
 * <p>{@code dangerous} is a UI hint and a policy input: a confirm action that
 * changes business state must be marked dangerous, so both the renderer and
 * the backend can treat it differently.</p>
 */
public record UiAction(String actionId, String label, Kind kind, boolean dangerous) {

    public enum Kind {
        SUBMIT,
        CONFIRM,
        CANCEL;

        @JsonValue
        public String jsonValue() {
            return name().toLowerCase();
        }

        @JsonCreator
        public static Kind from(String value) {
            if (value == null) {
                return null;
            }
            return valueOf(value.trim().toUpperCase());
        }
    }
}
