package dev.leon.tmcgi.lamp;

import dev.leon.tmcgiue.api.ScreenBuffer;
import dev.leon.tmcgiue.api.Translator;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;

import java.util.HashMap;
import java.util.Map;

/**
 * Screen buffers (TMCGI API v2): /tmcgithermal mask | seen | depth | off. The buffer is read from the renderer's main picture and drawn back over it from
 * Minecraft's HUD (TMCGI lays the HUD over its picture), so it shows how well the two line up.
 * mask: the living things within 64 blocks, white for monsters and players, grey for the rest, black elsewhere, through walls, over the whole screen.
 * seen: the same, only where they are seen. depth: the depth as grey in the top right corner (white near, black at 64 blocks).
 */
final class ScreenBufferDemo {
    private final Translator api;
    private ScreenBuffer buffer;
    private Identifier texture;
    private boolean fullScreen;
    private final Map<Integer, Integer> marked = new HashMap<>();

    ScreenBufferDemo(Translator api) {
        this.api = api;
    }

    void register() {
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        MonitorHud.thermal = (g, dt) -> {
            if (buffer == null || texture == null || !api.active()) {
                return;
            }
            if (fullScreen) {
                g.blit(texture, 0, 0, g.guiWidth(), g.guiHeight(), 0, 1, 0, 1);
            } else {
                int w = g.guiWidth() / 4, h = g.guiHeight() / 4, x = g.guiWidth() - w - 6;
                g.blit(texture, x, 6, x + w, 6 + h, 0, 1, 0, 1);
            }
            g.text(Minecraft.getInstance().font, Component.literal(buffer.kind() + " " + buffer.pictures()), 6, 6, 0xFFFFFF00, true);
        };
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> {
            var root = ClientCommands.literal("tmcgithermal");
            for (String action : new String[]{"mask", "seen", "depth", "off"}) {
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
            return "Screen buffers need TMCGI API v2 (this TMCGI is older, or the test translator is off).";
        }
        try {
            if (action.equals("off")) {
                if (buffer != null) {
                    buffer.remove();
                    buffer = null;
                }
                marked.clear();
                return "Screen buffer removed.";
            }
            ScreenBuffer.Kind kind = action.equals("depth") ? ScreenBuffer.Kind.DEPTH_GRAY : ScreenBuffer.Kind.MASK;
            // The window's aspect, so that the pixels are square.
            int width = 320, height = Math.max(16, width * mc.getWindow().getHeight() / Math.max(1, mc.getWindow().getWidth()));
            buffer = api.screenBuffer("thermal", kind).size(width, height).rate(30).far(64).throughWalls(!action.equals("seen"));
            texture = Identifier.parse(buffer.textureId());
            fullScreen = kind == ScreenBuffer.Kind.MASK;
            marked.clear();
            buffer.clearMarks();
            return switch (action) {
                case "mask" -> "Mask over the screen: living things within 64 blocks, through walls (white: monsters and players, grey: the rest).";
                case "seen" -> "Mask over the screen: living things within 64 blocks, only where they are seen.";
                default -> "Depth in the top right corner: white near, black at 64 blocks.";
            };
        } catch (LinkageError e) {
            return "This TMCGI has no screen buffers (API v1).";
        }
    }

    /** Every tick: marks the living things near the player (only the changes are sent). */
    private void tick(Minecraft mc) {
        if (buffer == null || buffer.kind() != ScreenBuffer.Kind.MASK || mc.level == null || mc.player == null) {
            return;
        }
        Map<Integer, Integer> now = new HashMap<>();
        for (LivingEntity entity : mc.level.getEntitiesOfClass(LivingEntity.class, mc.player.getBoundingBox().inflate(64))) {
            if (entity == mc.player) {
                continue;
            }
            now.put(entity.getId(), entity instanceof Enemy || entity instanceof Player ? 255 : 150);
        }
        for (Integer id : marked.keySet()) {
            if (!now.containsKey(id)) {
                buffer.mark(id, 0);
            }
        }
        for (Map.Entry<Integer, Integer> entry : now.entrySet()) {
            if (!entry.getValue().equals(marked.get(entry.getKey()))) {
                buffer.mark(entry.getKey(), entry.getValue());
            }
        }
        marked.clear();
        marked.putAll(now);
    }
}
