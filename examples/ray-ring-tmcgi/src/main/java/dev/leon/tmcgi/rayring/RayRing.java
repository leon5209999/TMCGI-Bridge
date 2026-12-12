package dev.leon.tmcgi.rayring;

import dev.leon.tmcgiue.api.*;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * The smallest use of the scene queries (TMCGI API v4): {@code /tmcgirays hardware|software} sends a level ring of rays from the player's eyes and says in the
 * chat what they hit. {@code ... through} goes through everything, {@code ... reflect} follows mirrored rays, {@code /tmcgirays distance} samples the distance field.
 */
public final class RayRing implements TmcgiTranslator {
    private static final int RAYS = 360;
    /** Centimetres: 64 blocks. */
    private static final double REACH = 64 * SpaceV2.CM_PER_BLOCK;

    private Translator translator;

    @Override
    public void register(TmcgiRegistrar registrar) {
        translator = registrar.translator("tmcgi_ray_ring:ring", "v4+");
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> {
            var root = ClientCommands.literal("tmcgirays");
            for (TraceMethodV2 method : TraceMethodV2.values()) {
                // The method is named in every query: TMCGI never puts another in its place.
                TraceV2 first = TraceV2.of(method);
                root.then(ClientCommands.literal(method.name().toLowerCase(Locale.ROOT))
                        .executes(c -> ring(first))
                        .then(ClientCommands.literal("through").executes(c -> ring(first.primary(PrimaryV2.PENETRATE, 8))))
                        .then(ClientCommands.literal("reflect").executes(c -> ring(first.reflection(ReflectionV2.SPECULAR, 3)))));
            }
            root.then(ClientCommands.literal("distance").executes(c -> distance()));
            dispatcher.register(root);
        });
    }

    private int ring(TraceV2 trace) {
        double[] eye = eye();
        // Inactive on a TMCGI without API v4: nothing of v4 may be called then.
        if (eye == null || !translator.active()) {
            say("TMCGI API v4 is not available.");
            return 0;
        }
        SceneQueryV2 query = translator.sceneQueryV2();
        if (!query.supports(trace.method())) {
            say(trace.method() + " is not available now.");
            return 0;
        }
        // Without RayBatchV2.HIT_ENTITIES: from the eyes every ray would hit the player's own model first.
        RayBatchV2 rays = query.rays(RAYS);
        for (int i = 0; i < RAYS; i++) {
            // Level: X and Y are the ground plane in the V2 space, Z is up.
            double angle = 2 * Math.PI * i / RAYS;
            rays.add(eye[0], eye[1], eye[2], Math.cos(angle), Math.sin(angle), 0, REACH);
        }
        long sent = System.nanoTime();
        query.submit(rays, trace, hits -> report(trace, hits, (System.nanoTime() - sent) / 1_000_000.0));
        return 1;
    }

    /** On the client's main thread, some frames later, exactly once whatever happened. */
    private static void report(TraceV2 trace, RayHitsV2 hits, double ms) {
        Map<HitKindV2, Integer> kinds = new EnumMap<>(HitKindV2.class);
        int segments = 0, truncated = 0, nearest = -1;
        for (int i = 0; i < hits.size(); i++) {
            for (int s = 0; s < hits.segmentCount(i); s++) {
                kinds.merge(hits.kind(i, s), 1, Integer::sum);
                segments++;
            }
            truncated += hits.truncated(i) ? 1 : 0;
            // NaN (nothing hit) is never nearer.
            if (hits.distance(i) < (nearest < 0 ? Double.POSITIVE_INFINITY : hits.distance(nearest))) {
                nearest = i;
            }
        }
        say(String.format(Locale.ROOT, "%s %s: %d rays, %d segments, %d truncated, %.0f ms", trace.method(), hits.status(), hits.size(), segments, truncated, ms));
        say("Hits: " + kinds);
        if (nearest >= 0) {
            say(String.format(Locale.ROOT, "Nearest: %s at %.2f blocks, block %d %d %d", hits.kind(nearest), hits.distance(nearest) / SpaceV2.CM_PER_BLOCK,
                    hits.blockX(nearest), hits.blockY(nearest), hits.blockZ(nearest)));
        }
    }

    private int distance() {
        double[] eye = eye();
        if (eye == null || !translator.active() || !translator.sceneQueryV2().supports(TraceMethodV2.SOFTWARE)) {
            say("The distance field is not available now.");
            return 0;
        }
        SceneQueryV2 query = translator.sceneQueryV2();
        PointBatchV2 points = query.points(1);
        points.add(eye[0], eye[1], eye[2]);
        query.sampleDistance(points, samples -> say(samples.status() + (samples.valid(0)
                ? String.format(Locale.ROOT, ": %.2f blocks to the nearest surface", samples.distance(0) / SpaceV2.CM_PER_BLOCK) : ": outside the distance field")));
        return 1;
    }

    /** The player's eyes in the V2 space: Unreal's axes, centimetres. */
    private static double[] eye() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player == null ? null : SpaceV2.fromMinecraft(mc.player.getX(), mc.player.getEyeY(), mc.player.getZ());
    }

    private static void say(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.sendSystemMessage(Component.literal("[rays] " + text));
        }
    }
}
