package dev.leon.tmcgi.lamp;

import dev.leon.tmcgiue.api.DynamicTexture;
import dev.leon.tmcgiue.api.Mesh;
import dev.leon.tmcgiue.api.Model;
import dev.leon.tmcgiue.api.Translator;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

import java.time.LocalTime;

/**
 * A dynamic texture (TMCGI API v2): /tmcgiscreen place | remove. A glowing screen three blocks ahead, 2 x 1.5 blocks, 192 x 144 pixels, that changes by itself:
 * a clock (redrawn each second), a bar that sweeps every two seconds and a wave that scrolls (each frame). Only what changed goes to the renderer.
 * What a real screen shows, and how the player works it, is the mod's own logic in Minecraft; the translator only writes the pixels.
 */
final class ScreenDemo {
    private static final int W = 192, H = 144, HEADER = 16;
    private static final double WIDTH = 2, HEIGHT = 1.5;
    private static final int BACKGROUND = 0xFF101820, HEADER_COLOR = 0xFF203040, TEXT = 0xFFE0F0FF, BAR = 0xFF40C0FF;
    /** Digits 0 to 9 and ':' in 3 x 5 pixels: rows from the top, bit 4 the left column. */
    private static final int[][] FONT = {
        {7, 5, 5, 5, 7}, {2, 6, 2, 2, 7}, {7, 1, 7, 4, 7}, {7, 1, 7, 1, 7}, {5, 5, 7, 1, 1},
        {7, 4, 7, 1, 7}, {7, 4, 7, 5, 7}, {7, 1, 1, 1, 1}, {7, 5, 7, 5, 7}, {7, 5, 7, 1, 7}, {0, 2, 0, 2, 0}};

    private final Translator api;
    private DynamicTexture screen;
    private Model model;
    private final int[] picture = new int[W * H];
    private String shownTime = "";

    ScreenDemo(Translator api) {
        this.api = api;
    }

    void register() {
        api.onFrame(this::frame);
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> {
            var root = ClientCommands.literal("tmcgiscreen");
            for (String action : new String[]{"place", "remove"}) {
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
            return "The screen needs TMCGI API v2 (this TMCGI is older, or the test translator is off).";
        }
        try {
            if (action.equals("place")) {
                return place(mc);
            }
            remove();
            return "Screen removed.";
        } catch (LinkageError e) {
            return "This TMCGI has no dynamic textures (API v1).";
        }
    }

    private String place(Minecraft mc) {
        if (mc.player == null) {
            return "Join a world first.";
        }
        double a = Math.toRadians(mc.player.getYRot());
        Vec3 forward = new Vec3(-Math.sin(a), 0, Math.cos(a));
        Vec3 right = new Vec3(-Math.cos(a), 0, -Math.sin(a));
        Vec3 center = mc.player.position().add(forward.scale(3)).add(0, 1.6, 0);

        screen = api.dynamicTexture("screen", W, H);
        java.util.Arrays.fill(picture, BACKGROUND);
        fill(0, 0, W, HEADER, HEADER_COLOR);
        screen.pixels(picture);
        shownTime = "";

        // The front (the texture, glowing) and a dark back, both 2 x 1.5 blocks about the centre.
        Vec3 l = right.scale(-WIDTH / 2), r = right.scale(WIDTH / 2), up = new Vec3(0, HEIGHT / 2, 0), back = forward.scale(0.02);
        Mesh mesh = new Mesh()
            .quad(screen.id(), corners(l.add(up), 0, 0, l.subtract(up), 0, 1, r.subtract(up), 1, 1, r.add(up), 1, 0))
            .quad(Mesh.NO_TEXTURE, corners(r.add(up).add(back), 0, 0, r.subtract(up).add(back), 0, 1, l.subtract(up).add(back), 1, 1, l.add(up).add(back), 1, 0), 0xFF202020);
        model = api.model("screen").mesh(mesh).at(center.x, center.y, center.z).emissive(true);
        return "Screen placed three blocks ahead: the clock, the bar and the wave change by themselves.";
    }

    private static float[] corners(Vec3 a, float ua, float va, Vec3 b, float ub, float vb, Vec3 c, float uc, float vc, Vec3 d, float ud, float vd) {
        return new float[]{
            (float) a.x, (float) a.y, (float) a.z, ua, va,
            (float) b.x, (float) b.y, (float) b.z, ub, vb,
            (float) c.x, (float) c.y, (float) c.z, uc, vc,
            (float) d.x, (float) d.y, (float) d.z, ud, vd};
    }

    private void remove() {
        if (model != null) {
            model.remove();
            model = null;
        }
        if (screen != null) {
            screen.remove();
            screen = null;
        }
    }

    /** Render thread, every frame. */
    private void frame() {
        if (screen == null) {
            return;
        }
        double seconds = System.nanoTime() / 1e9;
        // The clock: only when the second changes.
        String time = LocalTime.now().withNano(0).toString();
        if (!time.equals(shownTime)) {
            shownTime = time;
            fill(0, 0, 60, HEADER, HEADER_COLOR);
            int x = 4;
            for (char ch : time.toCharArray()) {
                int glyph = ch == ':' ? 10 : ch - '0';
                if (glyph >= 0 && glyph <= 10) {
                    glyph(FONT[glyph], x, 3);
                }
                x += 8;
            }
            send(0, 0, 60, HEADER);
        }
        // The bar: a small strip of the header, every frame.
        int barX = 70, barW = W - barX - 6;
        int at = (int) ((seconds / 2) % 1.0 * barW);
        fill(barX, 5, barW, 6, HEADER_COLOR);
        fill(barX, 7, barW, 2, 0xFF304858);
        fill(barX + Math.max(0, at - 12), 5, Math.min(12, at), 6, BAR);
        send(barX, 5, barW, 6);
        // The wave: the area below the header, every frame.
        fill(0, HEADER, W, H - HEADER, BACKGROUND);
        for (int x = 0; x < W; x++) {
            double phase = x / 24.0 - seconds * 2;
            int y = HEADER + (H - HEADER) / 2 + (int) (Math.sin(phase) * 40);
            int hue = (int) ((x * 2 + seconds * 60) % 360);
            fill(x, y - 1, 1, 3, hsv(hue));
        }
        send(0, HEADER, W, H - HEADER);
    }

    private void send(int x, int y, int w, int h) {
        screen.pixels(x, y, w, h, picture, y * W + x, W);
    }

    private void glyph(int[] rows, int x, int y) {
        for (int row = 0; row < 5; row++) {
            for (int column = 0; column < 3; column++) {
                if ((rows[row] & (4 >> column)) != 0) {
                    fill(x + column * 2, y + row * 2, 2, 2, TEXT);
                }
            }
        }
    }

    private void fill(int x, int y, int w, int h, int argb) {
        for (int yy = Math.max(y, 0); yy < Math.min(y + h, H); yy++) {
            for (int xx = Math.max(x, 0); xx < Math.min(x + w, W); xx++) {
                picture[yy * W + xx] = argb;
            }
        }
    }

    private static int hsv(int hue) {
        float h = hue / 60f;
        int i = (int) h;
        float f = h - i;
        int q = (int) (255 * (1 - f)), t = (int) (255 * f);
        int r, g, b;
        switch (i % 6) {
            case 0 -> { r = 255; g = t; b = 0; }
            case 1 -> { r = q; g = 255; b = 0; }
            case 2 -> { r = 0; g = 255; b = t; }
            case 3 -> { r = 0; g = q; b = 255; }
            case 4 -> { r = t; g = 0; b = 255; }
            default -> { r = 255; g = 0; b = q; }
        }
        return 0xFF000000 | r << 16 | g << 8 | b;
    }
}
