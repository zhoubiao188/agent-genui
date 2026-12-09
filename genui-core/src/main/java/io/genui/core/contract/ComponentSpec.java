package io.genui.core.contract;

import io.genui.core.protocol.UiAction;
import io.genui.core.protocol.UiComponent;

import java.util.List;

/**
 * The server-side contract for one component type: a prop schema, allowed
 * actions, and optional semantic checks that a plain schema cannot express.
 */
public record ComponentSpec(
        String type,
        int version,
        Schemas.ObjectSchema props,
        List<ActionRule> actions,
        ExtraValidation extra) {

    public ComponentSpec {
        actions = List.copyOf(actions);
    }

    public record ActionRule(UiAction.Kind kind, int min, int max) {
    }

    @FunctionalInterface
    public interface ExtraValidation {
        void validate(UiComponent component, List<String> errors);
    }
}
