package dev.leon.tmcgiue;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import dev.leon.tmcgiue.api.Channel;
import dev.leon.tmcgiue.api.TmcgiApi;
import dev.leon.tmcgiue.core.Json;
import dev.leon.tmcgiue.core.MissedReport;
import dev.leon.tmcgiue.core.TranslatorRegistry;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The machine readable feedback for translator authors (and the AI that writes a translator): client commands that write JSON files to &lt;game&gt;/tmcgi/.
 * <ul>
 *   <li>/tmcgi inspect: what the crosshair points at (entity, or block and its block entity): ids, mod, the classes that draw it, whether a translator took it
 *   over, and every drawing call it made in the next frame with what TMCGI made of it.</li>
 *   <li>/tmcgi missed [seconds]: what Minecraft drew that TMCGI did not get (MissedReport), with a window for the draws that mods make past the submit system.</li>
 *   <li>/tmcgi translators: the registered translators and their claims.</li>
 * </ul>
 * Each run also writes latest-inspect.json / latest-missed.json, so a script can read the newest without knowing the time.
 *
 * <p>PORTING SHEET: ClientCommandRegistrationCallback (Fabric command API v2), Minecraft.hitResult, the registries' getKey.
 */
final class Inspector {
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    /** An inspect that waits for its frame: written without the drawing if no frame comes (the renderer is not connected). */
    private static Map<String, Object> pendingInspect;
    private static long pendingSince;
    private static boolean missedOpen;

    private Inspector() {
    }

    static void register() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> dispatcher.register(ClientCommandManager.literal("tmcgi")
            .then(ClientCommandManager.literal("inspect").executes(Inspector::inspect))
            .then(ClientCommandManager.literal("missed")
                .executes(c -> missed(c, 5))
                .then(ClientCommandManager.argument("seconds", IntegerArgumentType.integer(1, 60)).executes(c -> missed(c, IntegerArgumentType.getInteger(c, "seconds")))))
            .then(ClientCommandManager.literal("translators").executes(Inspector::translators))));
        ClientTickEvents.END_CLIENT_TICK.register(Inspector::tick);
    }

    private static int inspect(CommandContext<FabricClientCommandSource> context) {
        Minecraft minecraft = context.getSource().getClient();
        Map<String, Object> tree = header();
        HitResult hit = minecraft.hitResult;
        EntityCapture capture = TmcgiUeBridgeClient.entityCapture();
        int captureId = Integer.MIN_VALUE;
        if (hit instanceof EntityHitResult entityHit) {
            Entity entity = entityHit.getEntity();
            tree.put("target", "entity");
            tree.put("entity", describe(minecraft, entity));
            captureId = entity.getId();
        } else if (hit instanceof BlockHitResult blockHit && hit.getType() == HitResult.Type.BLOCK && minecraft.level != null) {
            BlockPos pos = blockHit.getBlockPos();
            tree.put("target", "block");
            tree.put("block", describe(minecraft, pos));
            if (minecraft.level.getBlockEntity(pos) != null) {
                captureId = EntityCapture.blockEntityId(pos);
            }
        } else {
            tree.put("target", "nothing");
        }
        if (captureId != Integer.MIN_VALUE && capture != null) {
            pendingInspect = tree;
            pendingSince = System.nanoTime();
            capture.inspect(captureId, notes -> {
                if (pendingInspect == tree) {
                    tree.put("drawing", notes);
                    pendingInspect = null;
                    write(minecraft, "inspect", tree);
                }
            });
        } else {
            if (captureId != Integer.MIN_VALUE) {
                tree.put("drawing", "entity capture is off (not connected, or TMCGI_NO_ENTITIES)");
            }
            write(minecraft, "inspect", tree);
        }
        return 1;
    }

    private static int missed(CommandContext<FabricClientCommandSource> context, int seconds) {
        MissedReport.INSTANCE.openWindow(seconds);
        missedOpen = true;
        say(context.getSource().getClient(), TmcgiSettingsScreen.t("inspect.missed_started", seconds), ChatFormatting.YELLOW);
        return 1;
    }

    private static int translators(CommandContext<FabricClientCommandSource> context) {
        Minecraft minecraft = context.getSource().getClient();
        var lines = TranslatorRegistry.INSTANCE.describe();
        if (lines.isEmpty()) {
            say(minecraft, TmcgiSettingsScreen.t("inspect.no_translators"), ChatFormatting.GRAY);
        }
        for (String line : lines) {
            say(minecraft, Component.literal(line), ChatFormatting.GRAY);
        }
        return 1;
    }

    private static void tick(Minecraft minecraft) {
        if (pendingInspect != null && System.nanoTime() - pendingSince > 2_000_000_000L) {
            Map<String, Object> tree = pendingInspect;
            pendingInspect = null;
            tree.put("drawing", "no entity frame was captured within 2 s (the renderer is not connected?)");
            write(minecraft, "inspect", tree);
        }
        if (missedOpen && MissedReport.INSTANCE.windowEnded()) {
            missedOpen = false;
            Map<String, Object> tree = header();
            tree.putAll(MissedReport.INSTANCE.toTree());
            MissedReport.INSTANCE.closeWindow();
            write(minecraft, "missed", tree);
        }
    }

    private static Map<String, Object> header() {
        Map<String, Object> tree = new LinkedHashMap<>();
        tree.put("tmcgi_api_version", TmcgiApi.VERSION);
        tree.put("tmcgi_api_supported", TmcgiApi.SUPPORTED.toString());
        tree.put("time", LocalDateTime.now().toString());
        tree.put("translators", TranslatorRegistry.INSTANCE.describe());
        return tree;
    }

    private static Map<String, Object> describe(Minecraft minecraft, Entity entity) {
        Map<String, Object> map = new LinkedHashMap<>();
        String type = String.valueOf(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()));
        map.put("id", entity.getId());
        map.put("type", type);
        map.put("mod", namespace(type));
        map.put("class", classAndMod(entity.getClass()));
        try {
            map.put("renderer", classAndMod(minecraft.getEntityRenderDispatcher().getRenderer(entity).getClass()));
        } catch (RuntimeException e) {
            map.put("renderer", "none: " + e);
        }
        map.put("position", java.util.List.of(entity.getX(), entity.getY(), entity.getZ()));
        if (minecraft.gameRenderer != null && minecraft.gameRenderer.getMainCamera() != null) {
            map.put("distance", Math.round(Math.sqrt(entity.distanceToSqr(minecraft.gameRenderer.getMainCamera().getPosition())) * 100.0) / 100.0);
        }
        map.put("claimed_by", claim(Translators.claim(Channel.ENTITIES, type)));
        return map;
    }

    private static Map<String, Object> describe(Minecraft minecraft, BlockPos pos) {
        Map<String, Object> map = new LinkedHashMap<>();
        BlockState state = minecraft.level.getBlockState(pos);
        String id = String.valueOf(BuiltInRegistries.BLOCK.getKey(state.getBlock()));
        map.put("position", java.util.List.of(pos.getX(), pos.getY(), pos.getZ()));
        map.put("id", id);
        map.put("mod", namespace(id));
        map.put("state", state.toString());
        map.put("class", classAndMod(state.getBlock().getClass()));
        map.put("render_shape", String.valueOf(state.getRenderShape()));
        map.put("light_emission", state.getLightEmission());
        if (!state.getFluidState().isEmpty()) {
            map.put("fluid", String.valueOf(BuiltInRegistries.FLUID.getKey(state.getFluidState().getType())));
        }
        BlockEntity blockEntity = minecraft.level.getBlockEntity(pos);
        if (blockEntity != null) {
            Map<String, Object> be = new LinkedHashMap<>();
            String type = String.valueOf(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(blockEntity.getType()));
            be.put("type", type);
            be.put("class", classAndMod(blockEntity.getClass()));
            try {
                var renderer = minecraft.getBlockEntityRenderDispatcher().getRenderer(blockEntity);
                be.put("renderer", renderer == null ? "none (drawn only by the block's model)" : classAndMod(renderer.getClass()));
            } catch (RuntimeException e) {
                be.put("renderer", "none: " + e);
            }
            be.put("claimed_by", claim(Translators.claim(Channel.BLOCK_ENTITIES, type)));
            map.put("block_entity", be);
        }
        map.put("note", "Block models go through TMCGI's section export, not the translator API (not claimable in API " + TmcgiApi.VERSION + ").");
        return map;
    }

    private static Object claim(TranslatorRegistry.Claim claim) {
        if (claim == null) {
            return "nobody (TMCGI captures it)";
        }
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("translator", claim.translator());
        map.put("rule", claim.rule());
        return map;
    }

    private static String classAndMod(Class<?> type) {
        String mod = Translators.modOf(type);
        return type.getName() + (mod != null ? " (mod " + mod + ")" : "");
    }

    private static String namespace(String id) {
        int colon = id.indexOf(':');
        return colon < 0 ? "minecraft" : id.substring(0, colon);
    }

    private static void write(Minecraft minecraft, String kind, Map<String, Object> tree) {
        try {
            Path folder = FabricLoader.getInstance().getGameDir().resolve("tmcgi");
            Files.createDirectories(folder);
            String json = Json.write(tree);
            Path file = folder.resolve(kind + "-" + LocalDateTime.now().format(STAMP) + ".json");
            Files.writeString(file, json, StandardCharsets.UTF_8);
            Files.writeString(folder.resolve("latest-" + kind + ".json"), json, StandardCharsets.UTF_8);
            MutableComponent path = Component.literal(file.toString()).withStyle(style -> style.withUnderlined(true).withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_FILE, folder.toString())));
            say(minecraft, TmcgiSettingsScreen.t("inspect.written", path), ChatFormatting.GREEN);
            TmcgiUeBridgeClient.LOGGER.info("[TMCGI API] event={} file={}", kind, file);
        } catch (IOException e) {
            say(minecraft, TmcgiSettingsScreen.t("inspect.failed", e.toString()), ChatFormatting.RED);
        }
    }

    private static void say(Minecraft minecraft, MutableComponent message, ChatFormatting colour) {
        if (minecraft.gui != null) {
            minecraft.gui.getChat().addMessage(Component.literal("[TMCGI] ").append(message).withStyle(colour));
        }
    }
}
