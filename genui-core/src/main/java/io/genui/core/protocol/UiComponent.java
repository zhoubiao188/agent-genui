package io.genui.core.protocol;

import java.util.List;
import java.util.Map;

/**
 * A declarative UI instruction produced by the agent.
 *
 * <p>This is data, not markup. The frontend resolves {@code type} against a
 * fixed component registry; unknown types are ignored instead of interpreted.
 * {@code version} allows the component contract to evolve without breaking
 * older clients.</p>
 */
public record UiComponent(
        String componentId,
        String type,
        int version,
        Map<String, Object> props,
        List<UiAction> actions) {

    public UiComponent {
        props = props == null ? Map.of() : props;
        actions = actions == null ? List.of() : List.copyOf(actions);
    }
}
