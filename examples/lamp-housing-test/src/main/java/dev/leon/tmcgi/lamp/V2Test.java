package dev.leon.tmcgi.lamp;

import dev.leon.tmcgiue.api.*;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;

/**
 * The V2 forms (API v4): {@code /tmcgiv2 axes} three bars along Unreal's axes, {@code arm} a turning chain of models with a lamp and sparks at its end (attachments
 * with location, rotation and scale), {@code same} the old and the V2 form moving one object, {@code follow} a model on the player's body, {@code lights} 400 lights.
 */
final class V2Test {
    private final Translator t;
    private ClientLevel world;
    private ModelV2 upper, lower;
    private double angle;

    V2Test(Translator translator) {
        t = translator;
    }

    void register() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> {
            var root = ClientCommands.literal("tmcgiv2");
            for (String action : new String[] {"axes", "arm", "same", "follow", "lights", "clear"}) {
                root.then(ClientCommands.literal(action).executes(c -> {
                    c.getSource().sendFeedback(Component.literal(run(action)));
                    return 1;
                }));
            }
            dispatcher.register(root);
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (world != null && world != mc.level) {
                clear();
            }
        });
        t.onFrame(() -> {
            if (upper != null) {
                angle += 0.5;
                upper.rotation(RotatorV2.of(0, angle, 0));
                lower.attachToModel(upper, AttachmentRulesV2.KEEP_RELATIVE, TransformV2.of(200, 0, 0, RotatorV2.of(45 * Math.sin(Math.toRadians(angle * 2)), 0, 0), 0.5, 0.5, 0.5));
            }
        });
    }

    private String run(String action) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !t.active()) {
            return "Join a world first, with TMCGI API v4.";
        }
        clear();
        world = mc.level;
        // Three blocks in front of the player, at the height of the eyes.
        double yaw = Math.toRadians(mc.player.getYRot());
        double x = mc.player.getX() - 3 * Math.sin(yaw), y = mc.player.getEyeY(), z = mc.player.getZ() + 3 * Math.cos(yaw);
        double[] at = SpaceV2.fromMinecraft(x, y, z);
        switch (action) {
            case "axes" -> {
                t.modelV2("x").mesh(bar(100, 0xFFFF4040)).emissive(true).at(at[0], at[1], at[2]);
                t.modelV2("y").mesh(bar(100, 0xFF40FF40)).emissive(true).transform(TransformV2.of(at[0], at[1], at[2], RotatorV2.of(0, 90, 0)));
                t.modelV2("z").mesh(bar(100, 0xFF4040FF)).emissive(true).transform(TransformV2.of(at[0], at[1], at[2], RotatorV2.of(90, 0, 0)));
                return "Red points east (X), green south (Y), blue up (Z), one block each.";
            }
            case "arm" -> {
                upper = t.modelV2("upper").mesh(bar(200, 0xFFC0C0C0)).at(at[0], at[1], at[2]);
                lower = t.modelV2("lower").mesh(bar(200, 0xFFFFC040));
                t.lightV2("lamp").kind(Light.Kind.SPOT).color(0xFFE0A0).radius(1000).cone(15, 25)
                        .attachToModel(lower, AttachmentRulesV2.KEEP_RELATIVE, TransformV2.of(210, 0, 0));
                EffectV2 sparks = t.effectV2("sparks").attachToModel(lower, AttachmentRulesV2.KEEP_RELATIVE, TransformV2.of(200, 0, 0));
                sparks.emitter("sparks").clear().rate(60).blend(Effect.Blend.ADDITIVE).sprite(t.texture("minecraft:textures/particle/flame.png")).lifetime(0.5f, 1)
                        .velocityCone(1, 0, 0, 10, 100, 200).size(5, 10, 1).color(4, 2, 1, 1).acceleration(0, 0, -300);
                return "A grey arm turns; a yellow one at its end, half as big, nods. The spot light and the sparks leave along the yellow arm, and the sparks always fall down.";
            }
            case "same" -> {
                t.modelV2("one").mesh(bar(100, 0xFFFF40FF)).emissive(true).at(at[0], at[1], at[2]);
                t.model("one").at(x, y + 1, z);
                return "One bar only, a block above the eyes' height: the old form moved the V2 form's object.";
            }
            case "follow" -> {
                t.modelV2("badge").mesh(bar(60, 0xFF40FFFF)).emissive(true).attachToEntity(mc.player.getId(), AttachmentRulesV2.KEEP_RELATIVE, TransformV2.of(0, 0, 220));
                return "A bar over the player's head (third person): it points where the body faces, not where the head looks.";
            }
            case "lights" -> {
                for (int i = 0; i < 400; i++) {
                    t.lightV2("many/" + i).kind(Light.Kind.POINT).color(java.awt.Color.HSBtoRGB(i / 400f, 0.8f, 1) & 0xFFFFFF).radius(200)
                            .at(at[0] + (i % 20 - 10) * 200, at[1] + (i / 20 - 10) * 200, at[2]);
                }
                return "400 lights on a grid of 20 by 20, two blocks apart. Light Count Limit on: only the nearest shine, as many as its number with the block lights; off, or 512 and more: all 400.";
            }
            default -> {
                return "Cleared.";
            }
        }
    }

    private void clear() {
        upper = lower = null;
        world = null;
        for (String key : new String[] {"x", "y", "z", "upper", "lower", "one", "badge"}) {
            t.modelV2(key).remove();
        }
        t.lightV2("lamp").remove();
        t.effectV2("sparks").remove();
        for (int i = 0; i < 400; i++) {
            t.lightV2("many/" + i).remove();
        }
    }

    /** A bar along X from 0 to length, 10 cm thick, front faces outside (counter-clockwise seen from the front). */
    private static MeshV2 bar(float length, int argb) {
        float w = 5;
        MeshV2 mesh = new MeshV2();
        float[][] c = {{0, -w, -w}, {length, -w, -w}, {length, w, -w}, {0, w, -w}, {0, -w, w}, {length, -w, w}, {length, w, w}, {0, w, w}};
        // Bottom, top, north (-Y), south (+Y), west (-X), east (+X).
        int[][] faces = {{0, 1, 2, 3}, {7, 6, 5, 4}, {1, 0, 4, 5}, {3, 2, 6, 7}, {0, 3, 7, 4}, {2, 1, 5, 6}};
        for (int[] f : faces) {
            float[] quad = new float[20];
            for (int i = 0; i < 4; i++) {
                System.arraycopy(c[f[i]], 0, quad, i * 5, 3);
            }
            mesh.quad(MeshV2.NO_TEXTURE, quad, argb);
        }
        return mesh;
    }
}
