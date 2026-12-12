package dev.leon.tmcgi.lamp;

import dev.leon.tmcgiue.api.*;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;

public final class LampTest implements TmcgiTranslator {
    private Translator translator;
    private ClientLevel world;
    private Model shade;
    private Light light;
    private double x, y, z;

    public void register(TmcgiRegistrar registrar) {
        translator = registrar.translator("tmcgi_lamp_test:lamp", "v1+");
        new ApiTests(translator).register();
        // Particle effects are API v2: their own translator, inactive on a TMCGI with API v1 (the rest of the suite still runs there).
        new EffectDemo(registrar.translator("tmcgi_lamp_test:effects", "v3+")).register();
        // Dynamic textures are API v2 too: a screen to draw on.
        new ScreenDemo(registrar.translator("tmcgi_lamp_test:screen", "v2+")).register();
        // Screen buffers are API v2 too: a thermal look from the renderer's own depth and custom stencil.
        new ScreenBufferDemo(registrar.translator("tmcgi_lamp_test:thermal", "v2+")).register();
        // Scene queries and the V2 forms are API v4.
        new QueryTest(registrar.translator("tmcgi_lamp_test:query", "v4+")).register();
        new V2Test(registrar.translator("tmcgi_lamp_test:v2", "v4+")).register();
        ParticleTest particles = new ParticleTest();
        translator.hookParticles(particles::capture);
        ClientTickEvents.END_CLIENT_TICK.register(particles::tick);
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> {
            var root = ClientCommands.literal("tmcgilamp");
            for (String action : new String[]{"place", "shadow", "open", "move", "hide", "show", "clear"}) {
                root.then(ClientCommands.literal(action).executes(c -> {
                    String result = run(action, c.getSource().getClient());
                    c.getSource().sendFeedback(Component.literal(result));
                    return 1;
                }));
            }
            root.then(ClientCommands.literal("particles").executes(c -> {
                particles.start(c.getSource().getClient());
                return 1;
            }));
            dispatcher.register(root);
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (world != null && world != mc.level) clear();
        });
    }

    private String run(String action, Minecraft mc) {
        if (action.equals("place")) {
            clear();
            if (mc.player == null || mc.level == null) return "Join a world first.";
            double yaw = Math.toRadians(mc.player.getYRot());
            x = mc.player.getX() - 3 * Math.sin(yaw);
            y = mc.player.getY() + 1;
            z = mc.player.getZ() + 3 * Math.cos(yaw);
            world = mc.level;
            shade = translator.model("shade").at(x, y, z).material(Material.OPAQUE).mesh(cube());
            light = translator.light("bulb").kind(Light.Kind.POINT).shadows(true)
                .brightness(1).radius(8).color(0xFFB65C).attachToModel(shade, 0.5, 0.5, 0.5);
            return "Closed lamp housing placed (light attached by default). Watch the warm light on the ground.";
        }
        if (shade == null || world != mc.level) return "Place the housing with /tmcgilamp place first.";
        switch (action) {
            case "shadow" -> { shade.castShadow(true); return "Housing shadow on; watch the direct light outside it."; }
            case "open" -> { shade.castShadow(false); return "Housing shadow off; watch the direct light outside it."; }
            case "move" -> { x += 3; shade.at(x, y, z); return "Housing moved 3 blocks east; watch the light spot."; }
            case "hide" -> { shade.visible(false); return "Housing hidden; the attached light should go out."; }
            case "show" -> { shade.visible(true); return "Housing shown; the attached light should come back."; }
            default -> { clear(); return "Test light and housing removed."; }
        }
    }

    private void clear() {
        if (light != null) light.remove();
        if (shade != null) shade.remove();
        light = null;
        shade = null;
        world = null;
    }

    /** Six opaque faces with outward winding. Geometry is local to the model. */
    private static Mesh cube() {
        Mesh mesh = new Mesh();
        int[][] faces = {{0,4,6,2}, {1,3,7,5}, {0,1,5,4}, {2,6,7,3}, {0,2,3,1}, {4,5,7,6}};
        for (int[] face : faces) {
            float[] vertices = new float[20];
            for (int i = 0; i < 4; i++) {
                int corner = face[i];
                vertices[i * 5] = corner & 1;
                vertices[i * 5 + 1] = (corner >> 1) & 1;
                vertices[i * 5 + 2] = (corner >> 2) & 1;
                vertices[i * 5 + 3] = i == 1 || i == 2 ? 1 : 0;
                vertices[i * 5 + 4] = i >= 2 ? 1 : 0;
            }
            mesh.quad(Mesh.NO_TEXTURE, vertices);
        }
        return mesh;
    }
}
