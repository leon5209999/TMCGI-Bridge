package dev.leon.tmcgiue;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Rendering settings: Unreal's scalability groups, the anti aliasing, Lumen, MegaLights and hardware ray tracing. */
final class TmcgiRenderScreen extends OptionsSubScreen {
    private final Screen parent;
    /** Where the list is scrolled to when the page opens: a page made again (remake) keeps the place of the one before. */
    private double initialScroll;

    TmcgiRenderScreen(Screen lastScreen) {
        super(lastScreen, Minecraft.getInstance().options, TmcgiSettingsScreen.t("screen.render"));
        parent = lastScreen;
    }

    @Override
    protected void init() {
        super.init();
        list.setScrollAmount(initialScroll);
    }

    /** Makes the page again (which buttons there are depends on a choice), scrolled to where it was: a new page starts at the top. */
    private void remake() {
        TmcgiRenderScreen next = new TmcgiRenderScreen(parent);
        next.initialScroll = list.scrollAmount();
        minecraft.gui.setScreen(next);
    }

    private static Component[] percentNames() {
        Component[] names = new Component[TmcgiSettings.RESOLUTION_LEVELS.length];
        for (int i = 0; i < names.length; i++) {
            names[i] = Component.literal(TmcgiSettings.RESOLUTION_LEVELS[i] + "%");
        }
        return names;
    }

    /** "4 Chunks", and Unlimited for 0. */
    private static Component[] distanceNames() {
        Component[] names = new Component[TmcgiSettings.RAY_TRACING_DISTANCES.length];
        for (int i = 0; i < names.length; i++) {
            int chunks = TmcgiSettings.RAY_TRACING_DISTANCES[i];
            names[i] = chunks > 0 ? TmcgiSettingsScreen.t("distance.chunks", chunks) : TmcgiSettingsScreen.t("distance.unlimited");
        }
        return names;
    }

    /** The block lights' intensity, in steps of 0.01x from 0.02x to 2x (kept in percent). */
    private static final class BlockLightSlider extends net.minecraft.client.gui.components.AbstractSliderButton {
        private static final int MIN = TmcgiSettings.BLOCK_LIGHT_MIN, MAX = TmcgiSettings.BLOCK_LIGHT_MAX;

        BlockLightSlider() {
            super(0, 0, 310, 20, Component.empty(), (TmcgiSettings.blockLightIntensity - MIN) / (double) (MAX - MIN));
            setTooltip(TmcgiSettingsScreen.tip("option.blockLightIntensity"));
            updateMessage();
        }

        private int percent() {
            return MIN + (int) Math.round(value * (MAX - MIN));
        }

        @Override
        protected void updateMessage() {
            setMessage(TmcgiSettingsScreen.t("option.blockLightIntensity", String.format(java.util.Locale.ROOT, "%.2fx", percent() / 100.0)));
        }

        @Override
        protected void applyValue() {
            int percent = percent();
            if (percent != TmcgiSettings.blockLightIntensity) {
                TmcgiSettings.blockLightIntensity = percent;
                TmcgiSettings.changed();
            }
        }
    }

    /**
     * A slider over a list of values (the numbers of the light count limit). The shown value can be capped by another setting (the shadowed lights by the lights):
     * refresh() redraws it when that one changes. With zeroIsAny, a 0 among the steps shows as "any" (no limit).
     */
    private static final class StepSlider extends net.minecraft.client.gui.components.AbstractSliderButton {
        private final String key;
        private final int[] steps;
        private final java.util.function.IntSupplier getter;
        private final java.util.function.IntConsumer setter;
        private final java.util.function.IntSupplier cap;
        private final boolean zeroIsAny;
        private Runnable onChange = () -> { };

        StepSlider(String key, int[] steps, java.util.function.IntSupplier getter, java.util.function.IntConsumer setter, java.util.function.IntSupplier cap) {
            this(key, steps, getter, setter, cap, false);
        }

        StepSlider(String key, int[] steps, java.util.function.IntSupplier getter, java.util.function.IntConsumer setter, java.util.function.IntSupplier cap, boolean zeroIsAny) {
            super(0, 0, 310, 20, Component.empty(), position(steps, getter.getAsInt()));
            this.zeroIsAny = zeroIsAny;
            this.key = key;
            this.steps = steps;
            this.getter = getter;
            this.setter = setter;
            this.cap = cap;
            setTooltip(net.minecraft.client.gui.components.Tooltip.create(TmcgiSettingsScreen.t(key + ".tooltip")));
            updateMessage();
        }

        private static double position(int[] steps, int value) {
            // The step equal to the value, else the nearest one (steps need not be sorted: "any" is a 0 at the end).
            int index = 0;
            for (int i = 0; i < steps.length; i++) {
                if (Math.abs((long) steps[i] - value) < Math.abs((long) steps[index] - value)) {
                    index = i;
                }
            }
            return steps.length > 1 ? index / (double) (steps.length - 1) : 0.0;
        }

        private int stepValue() {
            return steps[(int) Math.round(value * (steps.length - 1))];
        }

        void refresh() {
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            int shown = stepValue();
            setMessage(zeroIsAny && shown == 0 ? TmcgiSettingsScreen.t(key, TmcgiSettingsScreen.t(key + ".any"))
                : TmcgiSettingsScreen.t(key, Math.min(shown, cap.getAsInt())));
        }

        @Override
        protected void applyValue() {
            int v = stepValue();
            if (v != getter.getAsInt()) {
                setter.accept(v);
                TmcgiSettings.changedLive();
                onChange.run();
            }
        }
    }

    /** A mode of an upscaler or a frame generation multiplier: translated when there is a text for it (upscalerMode.Quality), else the renderer's name. */
    private static Component choiceName(TmcgiSettings.Choice choice) {
        return Component.translatableWithFallback("tmcgi_ue_bridge.upscalerMode." + choice.id(), choice.name());
    }

    /**
     * The anti aliasing: FXAA, TAA and TSR, and the upscalers that the renderer can use on this machine (it says which: TmcgiSettings.upscalers). Choosing changes which
     * buttons there are (the upscaler's quality instead of the resolution, its frame generation), so the page is made again.
     */
    private net.minecraft.client.gui.components.CycleButton<String> antiAliasingButton() {
        List<String> keys = new ArrayList<>();
        for (int method : TmcgiSettings.ANTI_ALIASING_METHODS) {
            keys.add("aa:" + method);
        }
        for (TmcgiSettings.Upscaler upscaler : TmcgiSettings.upscalers()) {
            keys.add("up:" + upscaler.id());
        }
        TmcgiSettings.Upscaler active = TmcgiSettings.activeUpscaler();
        String current = active != null ? "up:" + active.id() : "aa:" + TmcgiSettings.antiAliasingMethod;
        if (!keys.contains(current)) {
            keys.add(current);
        }
        return CycleButtons.<String>of(key -> {
            if (key.startsWith("up:")) {
                String id = key.substring(3);
                return Component.literal(TmcgiSettings.upscalers().stream().filter(u -> u.id().equals(id)).map(TmcgiSettings.Upscaler::name).findFirst().orElse(id));
            }
            int method = Integer.parseInt(key.substring(3));
            for (int i = 0; i < TmcgiSettings.ANTI_ALIASING_METHODS.length; i++) {
                if (TmcgiSettings.ANTI_ALIASING_METHODS[i] == method) {
                    return Component.literal(TmcgiSettings.ANTI_ALIASING_NAMES[i]);
                }
            }
            return Component.literal(key);
        }, keys, current).withTooltip(key -> TmcgiSettingsScreen.tip("option.antiAliasingMode"))
            .create(0, 0, 150, 20, TmcgiSettingsScreen.t("option.antiAliasingMode"), (button, key) -> {
            if (key.startsWith("up:")) {
                String id = key.substring(3);
                TmcgiSettings.chooseUpscaler(TmcgiSettings.upscalers().stream().filter(u -> u.id().equals(id)).findFirst().orElse(null));
            } else {
                TmcgiSettings.chooseUpscaler(null);
                TmcgiSettings.antiAliasingMethod = Integer.parseInt(key.substring(3));
            }
            TmcgiSettings.changed();
            remake();
        });
    }

    /** One of the upscaler's choices (its quality modes, or its frame generation multipliers), in the renderer's order. */
    private static net.minecraft.client.gui.components.CycleButton<String> choiceButton(String name, List<TmcgiSettings.Choice> choices, String current,
        java.util.function.Consumer<String> set) {
        List<String> ids = new ArrayList<>();
        for (TmcgiSettings.Choice choice : choices) {
            ids.add(choice.id());
        }
        return CycleButtons.<String>of(id -> choices.stream().filter(c -> c.id().equals(id)).findFirst()
            .map(TmcgiRenderScreen::choiceName).orElse(Component.literal(id)), ids, current).withTooltip(id -> TmcgiSettingsScreen.tip(name))
            .create(0, 0, 150, 20, TmcgiSettingsScreen.t(name), (button, id) -> {
                set.accept(id);
                TmcgiSettings.changed();
            });
    }

    /**
     * Lighting and reflections (TmcgiSettings.rayLighting): the surface cache, hit lighting for reflections only, or for everything. Hit lighting needs hardware ray tracing:
     * with it off the button shows the surface cache and cannot be changed (the player's choice is kept for when it is on again). Told to the renderer at once.
     */
    private static net.minecraft.client.gui.components.CycleButton<Integer> rayLightingButton() {
        boolean rayTracing = TmcgiSettings.hardwareRayTracing;
        net.minecraft.client.gui.components.CycleButton<Integer> button = CycleButtons.<Integer>of(
                v -> TmcgiSettingsScreen.t(v == TmcgiSettings.RAY_LIGHTING_ALL ? "option.rayLighting.all"
                    : v == TmcgiSettings.RAY_LIGHTING_REFLECTIONS ? "option.rayLighting.reflections" : "option.rayLighting.surfaceCache"), java.util.Arrays.stream(TmcgiSettings.RAY_LIGHTING_MODES).boxed().toList(), rayTracing ? TmcgiSettings.rayLighting : TmcgiSettings.RAY_LIGHTING_SURFACE_CACHE)
            .withTooltip(v -> TmcgiSettingsScreen.tip(rayTracing ? "option.rayLighting" : "option.rayLighting.needsRayTracing"))
            .create(0, 0, 310, 20, TmcgiSettingsScreen.t("option.rayLighting"), (b, value) -> {
                TmcgiSettings.rayLighting = value;
                TmcgiSettings.changedLive();
            });
        button.active = rayTracing;
        return button;
    }

    private static net.minecraft.client.gui.components.CycleButton<Integer> quality(String name, int current, java.util.function.IntConsumer set) {
        return TmcgiSettingsScreen.levels(name, TmcgiSettingsScreen.texts(TmcgiSettings.QUALITY_NAMES), TmcgiSettings.QUALITY_LEVELS, current, set);
    }

    /** Back to the TMCGI page, made again so that it shows the settings as they are now (the Global Preset button says Custom after a change). */
    @Override
    public void onClose() {
        if (lastScreen instanceof TmcgiSettingsScreen main) {
            minecraft.gui.setScreen(main.fresh());
        } else {
            super.onClose();
        }
    }

    /** With the section titles in the middle (TmcgiOptionsList). */
    @Override
    protected void addContents() {
        list = layout.addToContents(new TmcgiOptionsList(minecraft, width, this));
        addOptions();
    }

    @Override
    protected void addOptions() {
        list.addHeader(TmcgiSettingsScreen.t("header.quality"));
        // An upscaler decides the resolution it renders at from its quality mode.
        TmcgiSettings.Upscaler upscaler = TmcgiSettings.activeUpscaler();
        list.addSmall(upscaler != null
                ? choiceButton("option.upscalerQuality", upscaler.modes(), TmcgiSettings.upscalerMode, v -> TmcgiSettings.upscalerMode = v)
                : TmcgiSettingsScreen.levels("option.resolution", percentNames(), TmcgiSettings.RESOLUTION_LEVELS, TmcgiSettings.resolutionQuality,
                    v -> TmcgiSettings.resolutionQuality = v),
            quality("option.viewDistance", TmcgiSettings.viewDistanceQuality, v -> TmcgiSettings.viewDistanceQuality = v));
        list.addSmall(
            quality("option.antiAliasingQuality", TmcgiSettings.antiAliasingQuality, v -> TmcgiSettings.antiAliasingQuality = v),
            quality("option.shadows", TmcgiSettings.shadowQuality, v -> TmcgiSettings.shadowQuality = v));
        // Global illumination quality only means something with Lumen.
        net.minecraft.client.gui.components.AbstractWidget illumination;
        if (TmcgiSettings.lumen) {
            illumination = quality("option.globalIllumination", TmcgiSettings.globalIlluminationQuality, v -> TmcgiSettings.globalIlluminationQuality = v);
        } else {
            illumination = Button.builder(TmcgiSettingsScreen.t("option.globalIllumination.na"), b -> { }).width(150)
                .tooltip(TmcgiSettingsScreen.tip("option.globalIllumination.na")).build();
            illumination.active = false;
        }
        list.addSmall(illumination, quality("option.reflections", TmcgiSettings.reflectionQuality, v -> TmcgiSettings.reflectionQuality = v));
        list.addSmall(
            quality("option.postProcessing", TmcgiSettings.postProcessQuality, v -> TmcgiSettings.postProcessQuality = v),
            quality("option.textures", TmcgiSettings.textureQuality, v -> TmcgiSettings.textureQuality = v));
        list.addSmall(
            quality("option.effects", TmcgiSettings.effectsQuality, v -> TmcgiSettings.effectsQuality = v),
            quality("option.shading", TmcgiSettings.shadingQuality, v -> TmcgiSettings.shadingQuality = v));

        list.addHeader(TmcgiSettingsScreen.t("header.lighting"));
        list.addSmall(antiAliasingButton(),
            TmcgiSettingsScreen.toggle("option.lumen", TmcgiSettings.lumen, v -> {
                TmcgiSettings.lumen = v;
                // The global illumination button is a different one with and without Lumen.
                remake();
            }));
        // The upscaler's own denoiser, for one that has it. Where it cannot be used the switch is there too, off and greyed out, and says what it needs.
        if (upscaler != null && !upscaler.denoised().isEmpty()) {
            net.minecraft.client.gui.components.CycleButton<Boolean> denoiser = TmcgiSettingsScreen.toggle("option.denoiser." + upscaler.id(),
                TmcgiSettings.denoiser && upscaler.denoiserSupported(), v -> TmcgiSettings.denoiser = v);
            if (!upscaler.denoiserSupported()) {
                denoiser.active = false;
                denoiser.setTooltip(net.minecraft.client.gui.components.Tooltip.create(TmcgiSettingsScreen.t("option.denoiser." + upscaler.id() + ".unsupported")));
            }
            list.addBig(denoiser);
        }
        // Only for an upscaler that can generate frames here: Off and its multipliers. In Minecraft's window it shows Off and cannot be changed (the player's choice
        // is kept for the renderer's window, see TmcgiSettings.effectiveFrameGeneration).
        if (upscaler != null && !upscaler.frameGeneration().isEmpty()) {
            List<TmcgiSettings.Choice> frames = new ArrayList<>();
            frames.add(new TmcgiSettings.Choice(TmcgiSettings.FRAME_GENERATION_OFF, "Off"));
            upscaler.frameGeneration().stream().filter(f -> !f.id().equals(TmcgiSettings.FRAME_GENERATION_OFF)).forEach(frames::add);
            net.minecraft.client.gui.components.CycleButton<String> frameGeneration = choiceButton("option.frameGeneration", frames,
                TmcgiSettings.effectiveFrameGeneration(), v -> TmcgiSettings.frameGeneration = v);
            if (!TmcgiSettings.ueWindow) {
                frameGeneration.active = false;
                frameGeneration.setTooltip(net.minecraft.client.gui.components.Tooltip.create(TmcgiSettingsScreen.t("option.frameGeneration.needsUeWindow")));
            }
            list.addBig(frameGeneration);
        }
        list.addSmall(
            TmcgiSettingsScreen.toggle("option.megaLights", TmcgiSettings.megaLights, v -> TmcgiSettings.megaLights = v),
            TmcgiSettingsScreen.toggle("option.hardwareRayTracing", TmcgiSettings.hardwareRayTracing,
                v -> v != TmcgiSettings.launchedWithRayTracing ? TmcgiSettingsScreen.t("option.restartToApply", TmcgiSettingsScreen.onOff(v)) : TmcgiSettingsScreen.onOff(v),
                v -> {
                    TmcgiSettings.hardwareRayTracing = v;
                    // The lighting and reflections button can be changed only with hardware ray tracing.
                    remake();
                }, false));
        net.minecraft.client.gui.components.CycleButton<Boolean> ueWindowButton = CycleButtons.<Boolean>of(
                v -> TmcgiSettingsScreen.t(v ? "option.ueWindow.ue" : "option.ueWindow.minecraft"), java.util.List.of(Boolean.FALSE, Boolean.TRUE), TmcgiSettings.ueWindow)
            .withTooltip(v -> net.minecraft.client.gui.components.Tooltip.create(TmcgiSettingsScreen.t("option.ueWindow.tooltip")))
            .create(0, 0, 310, 20, TmcgiSettingsScreen.t("option.ueWindow"), (button, value) -> {
                TmcgiSettings.ueWindow = value;
                TmcgiSettings.changed();
                // The frame generation button can be used only in the renderer's window, the frame sync one only in Minecraft's.
                remake();
            });
        // The renderer's window lies over Minecraft's borderless fullscreen only: in a window or in exclusive fullscreen it cannot be chosen (RendererWindow).
        // Already on (the fallback has not come yet), it can still be switched back to Minecraft's window.
        if (!TmcgiSettings.ueWindow && !RendererWindow.borderlessFullscreen()) {
            ueWindowButton.active = false;
            ueWindowButton.setTooltip(net.minecraft.client.gui.components.Tooltip.create(TmcgiSettingsScreen.t("option.ueWindow.needsBorderless")));
        }
        list.addBig(ueWindowButton);
        list.addSmall(TmcgiSettingsScreen.toggle("option.motionBlur", TmcgiSettings.motionBlur, v -> TmcgiSettings.motionBlur = v),
            // Minecraft decides which lights there are, so this needs no restart.
            TmcgiSettingsScreen.toggle("option.dynamicLights", TmcgiSettings.dynamicLights, v -> TmcgiSettings.dynamicLights = v, true));
        // The renderer looks at it every frame, so it needs no restart.
        list.addBig(CycleButtons.<Integer>of(
                v -> TmcgiSettingsScreen.t(v == TmcgiSettings.TRANSLUCENT_LIGHT_FULL ? "option.translucentLightResolution.full"
                    : v == TmcgiSettings.TRANSLUCENT_LIGHT_HALF ? "option.translucentLightResolution.half" : "option.translucentLightResolution.off"), java.util.List.of(TmcgiSettings.TRANSLUCENT_LIGHT_OFF, TmcgiSettings.TRANSLUCENT_LIGHT_HALF, TmcgiSettings.TRANSLUCENT_LIGHT_FULL), TmcgiSettings.translucentLight)
            .withTooltip(v -> net.minecraft.client.gui.components.Tooltip.create(TmcgiSettingsScreen.t("option.translucentLightResolution.tooltip")))
            .create(0, 0, 310, 20, TmcgiSettingsScreen.t("option.translucentLightResolution"), (button, value) -> {
                TmcgiSettings.translucentLight = value;
                TmcgiSettings.changedLive();
            }));
        list.addBig(new BlockLightSlider());
        // Minecraft and the renderer look at it every frame, so it needs no restart. Both windows use it (see TmcgiSettings.frameSync).
        net.minecraft.client.gui.components.CycleButton<Integer> frameSync = CycleButtons.<Integer>of(
                mode -> TmcgiSettingsScreen.t(mode == TmcgiSettings.FRAME_SYNC_FULL ? "option.waitForRenderer.full"
                    : mode == TmcgiSettings.FRAME_SYNC_HALF ? "option.waitForRenderer.half" : "option.waitForRenderer.off"), java.util.List.of(TmcgiSettings.FRAME_SYNC_FULL, TmcgiSettings.FRAME_SYNC_HALF, TmcgiSettings.FRAME_SYNC_OFF), TmcgiSettings.effectiveFrameSync())
            .withTooltip(v -> net.minecraft.client.gui.components.Tooltip.create(TmcgiSettingsScreen.t("option.waitForRenderer.tooltip")))
            .create(0, 0, 310, 20, TmcgiSettingsScreen.t("option.waitForRenderer"), (button, value) -> {
                TmcgiSettings.frameSync = value;
                TmcgiSettings.changedLive();
            });
        list.addBig(frameSync);
        list.addBig(CycleButtons.<Boolean>of(TmcgiSettingsScreen::onOff, java.util.List.of(Boolean.TRUE, Boolean.FALSE), TmcgiSettings.lightLimit)
            .withTooltip(v -> net.minecraft.client.gui.components.Tooltip.create(TmcgiSettingsScreen.t("option.lightLimit.tooltip")))
            .create(0, 0, 310, 20, TmcgiSettingsScreen.t("option.lightLimit"), (button, value) -> {
                TmcgiSettings.lightLimit = value;
                TmcgiSettings.changed();
                // The sliders of the limit show only while it is on.
                remake();
            }));
        if (TmcgiSettings.lightLimit) {
            // Told to the running renderer at once; MegaLights and the deferred lights follow the same numbers. The shadowed lights are at most the lights.
            StepSlider shadows = new StepSlider("option.lightShadowCount", TmcgiSettings.LIGHT_SHADOW_COUNTS, () -> TmcgiSettings.lightShadowCount,
                v -> TmcgiSettings.lightShadowCount = v, () -> TmcgiSettings.lightLimitCount);
            StepSlider lights = new StepSlider("option.lightLimitCount", TmcgiSettings.LIGHT_LIMIT_COUNTS, () -> TmcgiSettings.lightLimitCount,
                v -> TmcgiSettings.lightLimitCount = v, () -> Integer.MAX_VALUE);
            lights.onChange = shadows::refresh;
            list.addBig(lights);
            list.addBig(shadows);
            list.addBig(new StepSlider("option.lightShadowDistance", TmcgiSettings.LIGHT_SHADOW_DISTANCES, () -> TmcgiSettings.lightShadowDistance,
                v -> TmcgiSettings.lightShadowDistance = v, () -> Integer.MAX_VALUE, true));
        }
        list.addBig(TmcgiSettingsScreen.levels("option.rayTracingDistance", distanceNames(), TmcgiSettings.RAY_TRACING_DISTANCES, TmcgiSettings.rayTracingDistance,
            v -> TmcgiSettings.rayTracingDistance = v));
        list.addBig(rayLightingButton());
        list.addHeader(TmcgiSettingsScreen.t("header.performance"));
        list.addBig(Button.builder(TmcgiSettingsScreen.t("button.restartRenderer"), b -> {
            minecraft.gui.hud.getChat().addClientSystemMessage(TmcgiSettingsScreen.t(RendererLauncher.restart() ? "chat.restarting" : "chat.restartManual"));
        }).tooltip(TmcgiSettingsScreen.tip("button.restartRenderer")).build());
    }
}
