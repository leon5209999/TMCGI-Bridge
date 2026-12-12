package dev.leon.tmcgi.lamp;

import dev.leon.tmcgiue.api.Effect;
import dev.leon.tmcgiue.api.Translator;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

/**
 * Particle effects (TMCGI API v2): /tmcgieffect sparks | fire | smoke | magic | boom | torch | flipbook | bounce | rain | trail | missile | missile20 | trigger |
 * off | on | clear. Each places one effect three blocks ahead, except trail, which follows the player, and missile, which flies off ahead leaving a long smoke
 * trail with a culling box of 160 blocks (missile20: the default 20, for comparison: look away from the missile and the trail goes).
 * It has its own translator with the range "v3+" (it uses reach): on an older TMCGI that translator is inactive and the commands only say so.
 */
final class EffectDemo {
    private final Translator api;
    private Effect effect;
    /** The flying missile: start, direction (blocks per second) and start time; null when none. */
    private double[] missile;
    private long missileStart;

    EffectDemo(Translator api) {
        this.api = api;
    }

    void register() {
        api.onFrame(this::flyMissile);
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> {
            var root = ClientCommands.literal("tmcgieffect");
            for (String action : new String[]{"sparks", "fire", "smoke", "magic", "boom", "torch", "flipbook", "bounce", "rain", "trail", "missile", "missile20", "trigger", "off", "on", "clear"}) {
                root.then(ClientCommands.literal(action).executes(c -> {
                    c.getSource().sendFeedback(Component.literal(run(action, c.getSource().getClient())));
                    return 1;
                }));
            }
            dispatcher.register(root);
        });
    }

    private String run(String action, Minecraft mc) {
        if (!api.active()) {
            return "The effects need TMCGI API v3 (this TMCGI is older, or the test translator is off).";
        }
        try {
            return switch (action) {
                case "trigger" -> effect == null ? "Place an effect first." : say(effect.trigger(), "Triggered: the bursts fire again.");
                case "off" -> effect == null ? "Place an effect first." : say(effect.active(false), "Off: no new particles, the others live out their lives.");
                case "on" -> effect == null ? "Place an effect first." : say(effect.active(true), "On again.");
                case "clear" -> {
                    clear();
                    yield "Effect removed.";
                }
                default -> place(action, mc);
            };
        } catch (LinkageError e) {
            return "This TMCGI has no particle effects or an older API (needs v3).";
        }
    }

    private static String say(Effect ignored, String message) {
        return message;
    }

    private String place(String kind, Minecraft mc) {
        if (mc.player == null) {
            return "Join a world first.";
        }
        clear();
        double a = Math.toRadians(mc.player.getYRot());
        Vec3 at = mc.player.position().add(-Math.sin(a) * 3, 0.2, Math.cos(a) * 3);
        effect = api.effect("demo").at(at.x, at.y, at.z);
        switch (kind) {
            case "sparks" -> effect.emitter("sparks").rate(40).blend(Effect.Blend.ADDITIVE)
                .lifetime(0.6f, 1.2f).sphere(0.1f, false).velocityCone(0, 1, 0, 35, 3, 6).size(0.04f, 0.08f, 1).color(6, 3, 1, 1)
                .acceleration(0, -20, 0).drag(0.5f).colorOverLife(6, 3, 1, 1, 2, 0.3f, 0, 0);
            case "fire" -> {
                effect.emitter("flames").rate(30).blend(Effect.Blend.ADDITIVE).sprite(api.texture("minecraft:textures/particle/flame.png"))
                    .lifetime(0.5f, 0.9f).box(0.3f, 0.05f, 0.3f).velocityCone(0, 1, 0, 10, 0.8f, 1.5f).size(0.25f, 0.4f, 1).rotation(0, 360)
                    .sizeOverLife(0.4f, 0.1f, 1).colorOverLife(3, 1.6f, 0.6f, 1, 1.5f, 0.3f, 0.05f, 0);
                effect.emitter("embers").rate(6).blend(Effect.Blend.ADDITIVE).lifetime(1, 2).box(0.3f, 0.1f, 0.3f)
                    .velocityCone(0, 1, 0, 25, 1, 2.5f).size(0.03f, 0.05f, 1).color(5, 2, 0.5f, 1).spin(90).vortex(0, 1, 0, 2);
            }
            case "smoke" -> effect.emitter("smoke").rate(12).lifetime(3, 5).sphere(0.3f, false).velocityCone(0, 1, 0, 15, 0.4f, 0.8f)
                .acceleration(0.4f, 0.2f, 0).drag(0.3f).rotation(0, 360).spin(20).sizeOverLife(0.4f, 1.6f, 1)
                .colorOverLife(0.35f, 0.35f, 0.35f, 0.7f, 0.6f, 0.6f, 0.6f, 0);
            case "magic" -> effect.emitter("swirl").rate(60).blend(Effect.Blend.ADDITIVE).lifetime(1.5f, 2.5f).sphere(1.2f, true)
                .size(0.05f, 0.1f, 1).vortex(0, 1, 0, 6).attractor(0, 1.5f, 0, 4, 3).acceleration(0, 0.5f, 0).drag(0.8f)
                .colorOverLife(0.6f, 1.5f, 4, 1, 3, 0.5f, 4, 0);
            case "boom" -> {
                effect.emitter("flash").burst(60).blend(Effect.Blend.ADDITIVE).lifetime(0.3f, 0.6f).sphere(0.3f, false).velocityOutward(4, 10)
                    .size(0.3f, 0.6f, 1).drag(3).colorOverLife(8, 5, 2, 1, 3, 0.5f, 0, 0);
                effect.emitter("debris").burst(40).lifetime(1, 2).sphere(0.2f, false).velocityCone(0, 1, 0, 70, 4, 9).size(0.06f, 0.12f, 1)
                    .color(0.25f, 0.2f, 0.15f, 1).acceleration(0, -20, 0).rotation(0, 360).spin(360);
                effect.emitter("smoke").burst(25).lifetime(2, 4).sphere(0.6f, false).velocityOutward(0.5f, 1.5f).drag(1)
                    .acceleration(0, 0.6f, 0).sizeOverLife(0.6f, 2.2f, 1).colorOverLife(0.3f, 0.28f, 0.25f, 0.8f, 0.5f, 0.5f, 0.5f, 0);
                effect.light(1, 0.7f, 0.4f, 4, 16).lightFlash(0.5f);
            }
            case "torch" -> {
                // A steady flame with a flickering light, colour and size from curves.
                effect.emitter("flame").rate(25).blend(Effect.Blend.ADDITIVE).sprite(api.texture("minecraft:textures/particle/flame.png"))
                    .lifetime(0.6f, 0.9f).sphere(0.08f, false).velocityCone(0, 1, 0, 8, 0.6f, 1).rotation(0, 360)
                    .sizeCurve(new float[] {0, 0.2f, 1}, new float[] {0.1f, 0.3f, 0.05f}, 1)
                    .colorCurve(new float[] {0, 0.3f, 0.7f, 1}, new float[] {4, 3, 2, 1, 3, 1.4f, 0.4f, 1, 1.5f, 0.3f, 0.05f, 0.6f, 0.3f, 0.05f, 0, 0});
                effect.light(1, 0.65f, 0.35f, 1, 10).lightFlicker(0.7f);
            }
            case "flipbook" -> effect.emitter("lanterns").rate(4).sprite(api.texture("minecraft:textures/block/sea_lantern.png")).subUv(1, 5)
                // The sea lantern texture is 5 pictures one above the other: a random first picture, then 6 a second.
                .lifetime(3, 4).box(1, 0.2f, 1).velocityCone(0, 1, 0, 10, 0.3f, 0.6f).size(0.3f, 0.4f, 1).subUvFrame(0, 4).subUvPlay(6, true)
                .colorCurve(new float[] {0, 0.15f, 0.8f, 1}, new float[] {1, 1, 1, 0, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 0});
            case "bounce" -> effect.emitter("balls").burst(30).rate(5).lifetime(4, 6).sphere(0.2f, false).velocityCone(0, 1, 0, 40, 3, 6)
                .size(0.12f, 0.2f, 1).color(1, 0.3f, 0.2f, 1, 0.2f, 0.5f, 1, 1).acceleration(0, -20, 0).collide(0.6f, 0.2f, false);
            case "rain" -> effect.emitter("drops").rate(200).lifetime(2, 2).box(3, 0, 3).velocityCone(0, -1, 0, 3, 8, 10).size(0.03f, 0.03f, 6)
                .color(0.6f, 0.7f, 0.9f, 0.6f).acceleration(0, -20, 0).collide(0, 0, true);
            case "missile", "missile20" -> {
                // Flies 12 blocks a second straight ahead for 8 seconds; the smoke stays where it was born and lives 6 seconds: a trail of up to 72 blocks.
                missile = new double[] {at.x, at.y + 1.5, at.z, -Math.sin(a) * 12, 0, Math.cos(a) * 12};
                missileStart = System.nanoTime();
                if (kind.equals("missile")) {
                    effect.reach(160);
                }
                effect.emitter("smoke").worldSpace(true).rate(80).lifetime(5, 6).sphere(0.2f, false).velocityCone(0, 1, 0, 180, 0.1f, 0.4f)
                    .sizeCurve(new float[] {0, 1}, new float[] {0.4f, 2.5f}, 1).colorOverLife(0.8f, 0.8f, 0.8f, 0.7f, 0.4f, 0.4f, 0.4f, 0);
                effect.emitter("flame").rate(60).blend(Effect.Blend.ADDITIVE).lifetime(0.1f, 0.2f).sphere(0.15f, false).size(0.3f, 0.5f, 1)
                    .colorOverLife(6, 3, 1, 1, 3, 1, 0.2f, 0);
                effect.light(1, 0.6f, 0.3f, 1, 10);
            }
            case "trail" -> {
                // Follows the player: a ribbon behind them, plus world space sparks left where they were born.
                effect.attachToEntity(mc.player.getId(), 0, 1, 0);
                effect.emitter("ribbon").ribbon(-1).blend(Effect.Blend.ADDITIVE).rate(40).lifetime(1.5f, 1.5f)
                    .sizeCurve(new float[] {0, 1}, new float[] {0.3f, 0}, 1).colorOverLife(0.5f, 2, 4, 1, 0.2f, 0.5f, 2, 0);
                effect.emitter("dust").worldSpace(true).rate(30).blend(Effect.Blend.ADDITIVE).lifetime(1, 2).sphere(0.3f, false)
                    .size(0.04f, 0.07f, 1).acceleration(0, -2, 0).colorOverLife(1, 2, 4, 1, 0.2f, 0.4f, 1, 0);
                effect.light(0.4f, 0.6f, 1, 0.6f, 6);
            }
            default -> {
                return "Unknown effect.";
            }
        }
        if (kind.startsWith("missile")) {
            return "Missile launched (" + (kind.equals("missile") ? "reach 160" : "default reach 20") + "). Watch it fly off, then look at the trail near you with the missile out of view.";
        }
        if (kind.equals("trail")) {
            return "Effect \"trail\" follows you.";
        }
        return "Effect \"" + kind + "\" placed three blocks ahead." + (kind.equals("boom") ? " /tmcgieffect trigger fires it again." : "");
    }

    /** Moves the missile (render thread, every frame); after 8 seconds it stops spawning and the smoke lives out its life. */
    private void flyMissile() {
        double[] m = missile;
        Effect e = effect;
        if (m == null || e == null) {
            return;
        }
        double t = (System.nanoTime() - missileStart) / 1e9;
        if (t > 8) {
            e.active(false);
            missile = null;
            return;
        }
        e.at(m[0] + m[3] * t, m[1] + m[4] * t, m[2] + m[5] * t);
    }

    private void clear() {
        missile = null;
        if (effect != null) {
            effect.remove();
            effect = null;
        }
    }
}
