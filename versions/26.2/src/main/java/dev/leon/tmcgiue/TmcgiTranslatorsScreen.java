package dev.leon.tmcgiue;

import dev.leon.tmcgiue.core.SceneQueryStore;
import dev.leon.tmcgiue.core.TranslatorRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * The translators (mods that use the TMCGI API to hand other mods' content to TMCGI): one switch per translator, with its state; the tooltip lists what it took over.
 * A switched off translator's claims do not count, TMCGI captures that content itself again. The choice is kept (TmcgiSettings.translatorsOff).
 */
final class TmcgiTranslatorsScreen extends OptionsSubScreen {
    TmcgiTranslatorsScreen(Screen lastScreen) {
        super(lastScreen, Minecraft.getInstance().options, TmcgiSettingsScreen.t("screen.translators"));
    }

    @Override
    public void onClose() {
        if (lastScreen instanceof TmcgiSettingsScreen main) {
            minecraft.gui.setScreen(main.fresh());
        } else {
            super.onClose();
        }
    }

    @Override
    protected void addOptions() {
        List<TranslatorRegistry.Status> statuses = TranslatorRegistry.INSTANCE.statuses();
        if (statuses.isEmpty()) {
            list.addBig(new StringWidget(310, 20, TmcgiSettingsScreen.t("translators.none"), minecraft.font));
            return;
        }
        CycleButton<Boolean> queries = TmcgiSettingsScreen.toggle("option.sceneQueries", SceneQueryStore.INSTANCE.enabled, v -> SceneQueryStore.INSTANCE.enabled = v, true);
        queries.setTooltip(Tooltip.create(TmcgiSettingsScreen.t("option.sceneQueries.tooltip")));
        list.addBig(queries);
        list.addBig(new TmcgiTerrainScreen.IntSlider("option.sceneQueryBudget", TmcgiSettings.SCENE_QUERY_BUDGET_MIN, TmcgiSettings.SCENE_QUERY_BUDGET_MAX, 4,
            () -> TmcgiSettings.sceneQueryBudget, v -> TmcgiSettings.sceneQueryBudget = v));
        for (TranslatorRegistry.Status status : statuses) {
            String state = status.state();
            list.addBig(CycleButtons.<Boolean>of(on -> on ? TmcgiSettingsScreen.t("translators.state." + (state.equals("off") ? "active" : state)) : TmcgiSettingsScreen.t("translators.state.off"), List.of(Boolean.TRUE, Boolean.FALSE), status.enabled())
                .withTooltip(on -> Tooltip.create(Component.literal(status.line().replace(' ', '\n'))))
                .create(0, 0, 310, 20, Component.literal(status.id() + " (" + status.mod() + ")"), (button, value) -> Translators.setEnabled(status.id(), value)));
            // Its health: time per frame, models, the renderer's parts for them, lights, views, errors (the last one in the tooltip).
            TranslatorRegistry.Health health = status.health();
            StringWidget line = new StringWidget(310, 12, TmcgiSettingsScreen.t("translators.health",
                String.format(java.util.Locale.ROOT, "%.2f", health.frameMs()), String.format(java.util.Locale.ROOT, "%.2f", health.peakMs()),
                health.shownModels(), health.models(), health.parts(), health.lights(), health.views(), health.errors()), minecraft.font);
            if (health.lastError() != null) {
                line.setTooltip(Tooltip.create(TmcgiSettingsScreen.t("translators.lastError", health.lastError())));
            }
            list.addBig(line);
        }
    }
}
