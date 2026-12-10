package dev.leon.tmcgiue;

import java.util.Collection;
import java.util.function.Function;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.network.chat.Component;

/**
 * The one place where a cycling button of the settings screens is begun: the screens call of(label, values, current) and go on with the builder (tooltip, create),
 * the same in every Bridge. Only this file differs between Minecraft versions. 26.x takes the current value with the label (builder(label, current)); 1.20.x takes it
 * with withInitialValue, which looks it up in the values given so far and so must come after withValues.
 */
final class CycleButtons {
    private CycleButtons() {
    }

    static <T> CycleButton.Builder<T> of(Function<T, Component> label, Collection<T> values, T current) {
        // 1.20.1 PORT: withValues first, so that withInitialValue finds the current value among them.
        return CycleButton.builder(label).withValues(values).withInitialValue(current);
    }
}
