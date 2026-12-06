package dev.leon.tmcgi.lamp;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.leon.tmcgiue.api.*;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Interactive fixtures. Capture callbacks only change the selected target. */
final class ApiTests {
    private static final Logger LOG = LoggerFactory.getLogger("TMCGI-API-Test");
    private final Translator api;
    private ClientLevel world;
    private Entity target;
    private BlockPos block;
    private String partMode = "normal", weather = "off";
    private int ordinal, index;
    private long hits, frames, samples;
    private boolean logPart;
    private Model panel;
    private Light light;
    private View view;
    private Identifier texture;
    private RigFixture rig;
    /** mesh spin: the panel turns about its vertical axis through Model.transform, by this many degrees a tick (0: still). */
    private float spin, spinAngle;

    ApiTests(Translator api) {
        this.api = api;
    }

    void register() {
        rig = new RigFixture(api);
        api.onFrame(() -> { index = 0; frames++; });
        api.hookParts(Channel.ENTITIES, this::part);
        api.hookParts(Channel.BLOCK_ENTITIES, this::part);
        api.hookParts(Channel.CUSTOM_GEOMETRY, this::part);
        api.weather((x, y, z, dimension, biome, out) -> {
            if (weather.equals("off")) return;
            samples++;
            switch (weather) {
                case "rain" -> { out.rain = 1; out.snow = 0; out.thunder = 1; }
                case "snow" -> { out.rain = 1; out.snow = 1; }
                case "fog" -> out.fog = 1;
                case "cloud" -> out.clouds = 1;
                case "wind" -> { out.wind = 1; out.windDirection = 90; }
                case "dust" -> out.dust = 1;
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (world != mc.level) { reset(); world = mc.level; }
            if (target != null && target.isRemoved()) clearTarget();
            rig.tick();
            if (panel != null && spin != 0) {
                spinAngle += spin;
                double a = Math.toRadians(spinAngle);
                float c = (float) Math.cos(a), sn = (float) Math.sin(a);
                // About the y axis, column major, and half as large again so the scale shows too.
                float k = 1.5f;
                panel.transform(new float[]{c * k, 0, -sn * k, 0,  0, k, 0, 0,  sn * k, 0, c * k, 0,  0, 0, 0, 1});
            }
        });
        MonitorHud.draw = (g, dt) -> {
            if (view == null || !api.active()) return;
            int x = g.guiWidth() - 102;
            g.blit(texture, x, 6, x + 96, 102, 0, 1, 0, 1);
            g.text(Minecraft.getInstance().font, Component.literal("Read back " + view.pictures()), x, 104, -1, true);
        };
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> {
            var root = ClientCommands.literal("tmcgitest");
            group(root, "part", "select", "mark", "hide", "next", "normal");
            group(root, "visibility", "select", "ue", "mc", "both", "show");
            group(root, "blockcolor", "blue", "off");
            group(root, "light", "follow", "spot", "area", "off");
            group(root, "mesh", "show", "opaque", "through", "pbr", "pbrmaps", "spin", "still", "off");
            group(root, "weather", "rain", "snow", "fog", "cloud", "wind", "dust", "off", "lightning");
            group(root, "view", "start", "pause", "resume", "hideme", "hideblocks", "onlypanel", "onlyentities", "all", "off");
            group(root, "rig", "show", "hide", "unhide", "headoff", "off");
            group(root, "look", "waterplain", "waterhidden", "lavanoglow", "glassplain", "glasshidden", "stoneglow", "off");
            for (String name : new String[]{"status", "reset"}) {
                root.then(ClientCommands.literal(name).executes(c -> {
                    String msg = name.equals("reset") ? reset() : status();
                    c.getSource().sendFeedback(Component.literal(msg));
                    return 1;
                }));
            }
            dispatcher.register(root);
        });
    }

    private void group(LiteralArgumentBuilder<FabricClientCommandSource> root, String group, String... choices) {
        var branch = ClientCommands.literal(group);
        for (String action : choices) {
            branch.then(ClientCommands.literal(action).executes(c -> {
                Minecraft mc = c.getSource().getClient();
                if (mc.level == null || mc.player == null) return 0;
                if (world != mc.level) { reset(); world = mc.level; }
                String msg = switch (group) {
                    case "part", "visibility" -> targetAction(mc, group, action);
                    case "blockcolor" -> torchColor(action.equals("blue"));
                    case "light" -> light(mc, action);
                    case "mesh" -> mesh(mc, action);
                    case "weather" -> weather(mc, action);
                    case "view" -> view(mc, action);
                    case "rig" -> rig.action(mc, action);
                    case "look" -> look(action);
                    default -> throw new IllegalStateException(group);
                };
                c.getSource().sendFeedback(Component.literal(msg));
                return 1;
            }));
        }
        root.then(branch);
    }

    private String targetAction(Minecraft mc, String group, String action) {
        if (action.equals("select")) {
            if (mc.hitResult instanceof EntityHitResult hit) {
                clearTarget();
                target = hit.getEntity();
            } else if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                    && mc.level.getBlockEntity(hit.getBlockPos()) != null) {
                clearTarget();
                block = hit.getBlockPos().immutable();
            } else return "Get close and aim at a mob or a chest, then run select.";
            logPart = true;
            return "Selected " + (target == null ? block.toShortString() : target.getName().getString()) + "; recording its parts.";
        }
        if (target == null && block == null) return "Aim at a target and run select first.";
        if (group.equals("part")) {
            if (action.equals("next")) ordinal++;
            else partMode = action;
            hits = 0;
            logPart = true;
            return "Testing part ordinal " + ordinal + ", mode " + partMode + ". Run status to see the hit count.";
        }
        Visibility mode = switch (action) {
            case "ue" -> Visibility.HIDDEN_IN_RENDERER;
            case "mc" -> Visibility.HIDDEN_IN_MINECRAFT;
            case "both" -> Visibility.HIDDEN;
            default -> Visibility.SHOWN;
        };
        visibility(mode);
        return "Target visibility set to " + mode;
    }

    private void part(CapturedPart p) {
        if (target != null) {
            if (p.channel() == Channel.BLOCK_ENTITIES || p.entityId() != target.getId()) return;
        } else if (block == null || p.channel() != Channel.BLOCK_ENTITIES || p.blockX() != block.getX()
                || p.blockY() != block.getY() || p.blockZ() != block.getZ()) return;
        if (index++ != ordinal) return;
        hits++;
        if (logPart) {
            LOG.info("[TMCGI API] event=part_test channel={} type={} entity={} ordinal={} kind={} texture={} render_type={} mode={}",
                p.channel(), p.typeId(), p.entityId(), ordinal, p.kind(), p.texture(), p.renderType(), partMode);
            logPart = false;
        }
        if (partMode.equals("hide")) p.hide();
        if (partMode.equals("mark")) { p.color(0xE0FF40FF); p.guide(0); p.emissive(true); }
    }

    private void visibility(Visibility mode) {
        if (target != null) api.entityVisibility(target.getId(), mode);
        if (block != null) api.blockEntityVisibility(block.getX(), block.getY(), block.getZ(), mode);
    }

    private void clearTarget() {
        visibility(Visibility.SHOWN);
        target = null;
        block = null;
        ordinal = 0;
        hits = 0;
        partMode = "normal";
    }

    private static Vec3 ahead(Minecraft mc, double blocks) {
        double a = Math.toRadians(mc.player.getYRot());
        return mc.player.position().add(-Math.sin(a) * blocks, 0, Math.cos(a) * blocks);
    }

    private String light(Minecraft mc, String action) {
        if (light != null) { light.remove(); light = null; }
        if (action.equals("off")) return "Test light removed.";
        light = api.light("suite_light").brightness(2).radius(10).color(0x80CDFF).shadows(true);
        if (action.equals("follow")) {
            light.at(0, 2.4, 0).attachToEntity(mc.player.getId());
            return "Blue point light attached above the player's head.";
        }
        Vec3 p = ahead(mc, 3);
        light.at(p.x, p.y + 3, p.z).direction(0, -1, 0);
        if (action.equals("spot")) light.kind(Light.Kind.SPOT).cone(12, 28);
        else light.kind(Light.Kind.AREA).size(2, 1);
        return "Downward light placed in front: " + action;
    }

    private String mesh(Minecraft mc, String action) {
        if (action.equals("off")) {
            if (panel != null) panel.remove();
            panel = null;
            spin = 0;
            return "Colour panel and outline removed.";
        }
        if (action.equals("spin") || action.equals("still")) {
            if (panel == null) return "Run mesh show / opaque / pbr first.";
            spin = action.equals("spin") ? 4 : 0;
            if (spin == 0) { spinAngle = 0; panel.transform(null); }
            return spin != 0 ? "Panel spins around the vertical axis, scaled 1.5x (Model.transform, 4 degrees per tick)." : "Panel stopped; transform cleared.";
        }
        if (action.equals("pbr") || action.equals("pbrmaps")) return pbrPanel(mc, action.equals("pbrmaps"));
        if (action.equals("through") && panel == null) return "Run mesh show first.";
        if (action.equals("show") || action.equals("opaque")) {
            if (panel != null) panel.remove();
            Vec3 p = ahead(mc, 3);
            double yaw = Math.toRadians(mc.player.getYRot());
            float x = (float)Math.cos(yaw), z = (float)Math.sin(yaw);
            Mesh mesh = new Mesh().quad(Mesh.NO_TEXTURE, new float[]{x,0,z,0,1, -x,0,-z,1,1, -x,2,-z,1,0, x,2,z,0,0},
                0xFFFF0000, 0xFF00FF00, 0xFF0000FF, 0xFFFFFFFF);
            mesh.line(x,0,z,-x,0,-z,-1).line(-x,0,-z,-x,2,-z,-1).line(-x,2,-z,x,2,z,-1).line(x,2,z,x,0,z,-1);
            panel = api.model("suite_panel").mesh(mesh).at(p.x,p.y,p.z).lineWidth(3).throughBlocks(false);
            // opaque: the same corner colours on the opaque (entity) master, lit by the scene, which reads vertex colours.
            if (action.equals("opaque")) panel.material(Material.OPAQUE);
            else panel.material(Material.GUIDE).lighting(0);
        } else panel.throughBlocks(true);
        return switch (action) {
            case "show" -> "Corner gradient panel and outline in front (guide material).";
            case "opaque" -> "The same corner gradient panel in front, with the opaque material (lit by the scene): corners should be red, green, blue, white.";
            default -> "Outline only now shows through walls.";
        };
    }

    /**
     * pbr: an iron block sprite as a polished metal (constants only). pbrmaps: maps made here as PNG bytes: left half metal, right half not; roughness in stripes
     * from mirror to matte; a raised square in the normal map; a glowing cross in the emission map; dark corners in the occlusion map.
     */
    private String pbrPanel(Minecraft mc, boolean maps) {
        if (panel != null) panel.remove();
        Surface surface;
        if (!maps) {
            surface = Surface.of("minecraft:block/iron_block").roughness(0.1f).metallic(1);
        } else {
            int n = 64;
            java.awt.image.BufferedImage rough = new java.awt.image.BufferedImage(n, n, java.awt.image.BufferedImage.TYPE_BYTE_GRAY);
            java.awt.image.BufferedImage metal = new java.awt.image.BufferedImage(n, n, java.awt.image.BufferedImage.TYPE_BYTE_GRAY);
            java.awt.image.BufferedImage emit = new java.awt.image.BufferedImage(n, n, java.awt.image.BufferedImage.TYPE_BYTE_GRAY);
            java.awt.image.BufferedImage ao = new java.awt.image.BufferedImage(n, n, java.awt.image.BufferedImage.TYPE_BYTE_GRAY);
            java.awt.image.BufferedImage normal = new java.awt.image.BufferedImage(n, n, java.awt.image.BufferedImage.TYPE_INT_RGB);
            for (int y = 0; y < n; y++) {
                for (int x = 0; x < n; x++) {
                    rough.getRaster().setSample(x, y, 0, (y / 16) * 85);
                    metal.getRaster().setSample(x, y, 0, x < n / 2 ? 255 : 0);
                    emit.getRaster().setSample(x, y, 0, (Math.abs(x - n / 2) < 3 || Math.abs(y - n / 2) < 3) ? 255 : 0);
                    int edge = Math.min(Math.min(x, n - 1 - x), Math.min(y, n - 1 - y));
                    ao.getRaster().setSample(x, y, 0, Math.min(255, 80 + edge * 16));
                    // A raised square from 16 to 48: its rims lean outwards (green down the image, the default).
                    int r = 128, g = 128;
                    if (y > 16 && y < 48) { if (x == 16) r = 40; if (x == 47) r = 216; }
                    if (x > 16 && x < 48) { if (y == 16) g = 40; if (y == 47) g = 216; }
                    normal.setRGB(x, y, (r << 16) | (g << 8) | 255);
                }
            }
            surface = Surface.of("minecraft:block/white_concrete").normalPng(png(normal)).roughnessPng(png(rough)).metallicPng(png(metal))
                .emissionPng(png(emit)).occlusionPng(png(ao));
        }
        int tex = api.texture(maps ? "suite_pbr_maps" : "suite_pbr", surface);
        Vec3 p = ahead(mc, 3);
        double yaw = Math.toRadians(mc.player.getYRot());
        float x = (float)Math.cos(yaw), z = (float)Math.sin(yaw);
        Mesh mesh = new Mesh().quad(tex, new float[]{x,0,z,0,1, -x,0,-z,1,1, -x,2,-z,1,0, x,2,z,0,0});
        panel = api.model("suite_panel").mesh(mesh).at(p.x,p.y,p.z).material(Material.OPAQUE);
        return maps
            ? "Panel in front with generated maps: left half metal, right half not; mirror-smooth at the top to rough at the bottom; a raised square in the middle, a glowing cross, darkened edges."
            : "Panel in front: polished metal with the iron block texture (roughness 0.1, metallic 1); it should reflect its surroundings.";
    }

    private static byte[] png(java.awt.image.BufferedImage image) {
        try {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private String weather(Minecraft mc, String action) {
        if (action.equals("lightning")) {
            Vec3 p = ahead(mc, 12);
            api.lightning(p.x, p.y, p.z);
            return "Renderer lightning sent ahead.";
        }
        weather = action;
        samples = 0;
        return "Weather override " + action + "; wait for the sky to blend.";
    }

    private String view(Minecraft mc, String action) {
        if (action.equals("start")) {
            view = api.view("suite_monitor").size(256,256).rate(5).fov(70)
                .camera(mc.player.getX(), mc.player.getEyeY(), mc.player.getZ(), mc.player.getYRot(), mc.player.getXRot(), 0).paused(false);
            texture = Identifier.parse(view.textureId());
            return "Fixed camera started in the top right corner; turn around to check the picture-in-picture.";
        }
        if (view == null) return "Run view start first.";
        switch (action) {
            case "off" -> { view.remove(); view = null; }
            case "hideme" -> view.filter(ViewFilter.hide().entity(mc.player.getId()));
            case "hideblocks" -> view.filter(ViewFilter.hide().layer(ViewFilter.Layer.BLOCKS));
            case "onlypanel" -> {
                if (panel == null) return "Run mesh show / pbr first.";
                view.filter(ViewFilter.only().model(panel));
            }
            case "onlyentities" -> view.filter(ViewFilter.only().layer(ViewFilter.Layer.ENTITIES, ViewFilter.Layer.HAND));
            case "all" -> view.filter(null);
            default -> view.paused(action.equals("pause"));
        }
        return switch (action) {
            case "hideme" -> "Picture-in-picture hides the player (in third person the body should be gone).";
            case "hideblocks" -> "Picture-in-picture hides near blocks: only far terrain, sky and entities should remain.";
            case "onlypanel" -> "Picture-in-picture shows only the test panel, nothing else (the sky stays: it is not an object; turn it off with a feature).";
            case "onlyentities" -> "Picture-in-picture shows only entities and the hand.";
            case "all" -> "Picture-in-picture filter cleared.";
            default -> "Extra view " + action;
        };
    }

    private String status() {
        return "Captured frames " + frames + ", part ordinal " + ordinal + " hits " + hits + ", weather samples " + samples
            + ", view read-backs " + (view == null ? 0 : view.pictures());
    }

    private String torchColor(boolean blue) {
        int rgb = blue ? 0x2060FF : -1;
        api.blockLightColor("minecraft:torch", rgb).blockLightColor("minecraft:wall_torch", rgb);
        return blue ? "Torch light colour overridden to blue." : "Torch light colour restored.";
    }

    /** Block and fluid looks (Translator.blockLook, fluidLook): each change makes TMCGI send the world to the renderer again. */
    private String look(String action) {
        switch (action) {
            case "waterplain" -> api.fluidLook("minecraft:water", dev.leon.tmcgiue.api.FluidLook.plain());
            case "waterhidden" -> api.fluidLook("minecraft:water", dev.leon.tmcgiue.api.FluidLook.hidden());
            case "lavanoglow" -> api.fluidLook("minecraft:lava", dev.leon.tmcgiue.api.FluidLook.lava().glow(0));
            case "glassplain" -> api.blockLook("#c:glass_blocks", dev.leon.tmcgiue.api.BlockLook.plain()).blockLook("#c:glass_panes", dev.leon.tmcgiue.api.BlockLook.plain());
            case "glasshidden" -> api.blockLook("minecraft:glass", dev.leon.tmcgiue.api.BlockLook.hidden());
            case "stoneglow" -> api.blockLook("minecraft:stone", dev.leon.tmcgiue.api.BlockLook.auto().glow(10));
            default -> {
                for (String id : new String[]{"#c:glass_blocks", "#c:glass_panes", "minecraft:glass", "minecraft:stone"}) api.blockLook(id, null);
                for (String id : new String[]{"minecraft:water", "minecraft:lava"}) api.fluidLook(id, null);
            }
        }
        return switch (action) {
            case "waterplain" -> "Water drawn with Minecraft's own texture and biome colour (no TMCGI water material or underwater effects). The world is sent again.";
            case "waterhidden" -> "Water no longer drawn by TMCGI. The world is sent again.";
            case "lavanoglow" -> "Lava does not glow (the picture only; lighting is unchanged). The world is sent again.";
            case "glassplain" -> "Glass and glass panes drawn as plain translucent blocks (no refraction, no coloured light). The world is sent again.";
            case "glasshidden" -> "Plain glass no longer drawn by TMCGI. The world is sent again.";
            case "stoneglow" -> "Stone drawn with emission level 10. The world is sent again.";
            default -> "All block and fluid look overrides undone. The world is sent again.";
        };
    }

    private String reset() {
        torchColor(false);
        look("off");
        clearTarget();
        if (light != null) { light.remove(); light = null; }
        if (panel != null) { panel.remove(); panel = null; }
        if (view != null) { view.remove(); view = null; }
        if (rig != null) rig.remove();
        weather = "off";
        samples = 0;
        return "Part, visibility, colour panel, attached light, weather and extra view tests all reset.";
    }
}
