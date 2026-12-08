package dev.leon.tmcgi.manpads;

import dev.leon.tmcgiue.api.CapturedParticle;
import dev.leon.tmcgiue.api.Effect;
import dev.leon.tmcgiue.api.TmcgiRegistrar;
import dev.leon.tmcgiue.api.TmcgiTranslator;
import dev.leon.tmcgiue.api.Translator;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.phys.Vec3;

/**
 * MANPADS missiles in the TMCGI renderer: a realistic smoke trail (the renderer's smoke flipbook, lit, soft edged, growing and fading over seconds) and a
 * bright exhaust with a flickering light, in place of the vanilla smoke and flame particles the mod sends along the missile.
 *
 * <p>MANPADS turns crossbow arrows into missiles on the server; the client only sees an arrow and, each tick, minecraft:smoke and minecraft:flame particles
 * just behind it. So a missile is recognised by that: a moving arrow with smoke or flame along its recent path. Those particles are hidden (only in the
 * renderer's picture: without the renderer Minecraft draws them as always), and the arrow gets an effect.
 *
 * <p>Far away the arrow itself is gone: Minecraft sends arrows to a client only within a few chunks (their tracking range is 4 chunks), but MANPADS sends the
 * trail's particles as long distance particles (512 blocks). So a missile whose arrow leaves becomes a <i>ghost</i>, followed by its newest particles (the
 * ones farthest ahead), and between them, or while its particles are out of view (TMCGI only sees the particles in view), by its last velocity for a while.
 * When nothing is left of it, the effect stays where it was, stops spawning, and its smoke lives out its life. A missile that explodes is gone at once: an
 * arrow that disappears near the player was removed by MANPADS, and a ghost in view whose particles stop has exploded.
 */
public final class ManpadsTmcgi implements TmcgiTranslator {
    /** The particles MANPADS sends along a missile. */
    private static final String SMOKE = "minecraft:smoke", FLAME = "minecraft:flame";
    /** A particle this close (blocks) to a missile's recent path is the missile's. */
    private static final double NEAR_PATH = 1.2;
    /** An arrow moving at least this fast (blocks a tick) can be a missile; stuck and slow ones are not looked at. */
    private static final double MIN_SPEED = 0.4;
    /** How long the path of a missile is kept (seconds), and how far apart its points are (blocks). */
    private static final double PATH_SECONDS = 3, PATH_SPACING = 0.75;
    /** Arrows farther from the player than this (blocks) are not followed. */
    private static final double RANGE = 512;
    /** The smoke's lifetime (seconds): after the missile is gone its effect is removed this much later. */
    private static final float SMOKE_MIN_LIFE = 4, SMOKE_MAX_LIFE = 7;
    /** A ghost without new particles for this long (seconds) is let go; until then it flies on at its last velocity. */
    private static final double GHOST_LOST = 1.5;
    /** MANPADS spawns the trail this many ticks of flight behind the missile (0.35 to 0.45). */
    private static final double TRAIL_BEHIND = 0.4;
    /**
     * An arrow that disappears closer than this to the player (blocks, horizontally) was removed by MANPADS (it exploded): its effect stops at once.
     * Farther it may only have left the client's tracking range (4 chunks, less with a lower entity distance) and becomes a ghost.
     */
    private static final double REMOVED_NEAR = 44;
    /** A ghost in view without new particles for this long (seconds) has exploded: TMCGI sees its particles every tick while they are in view. */
    private static final double GHOST_GONE_IN_VIEW = 0.3;
    /** "In view" for that: within this share of half the vertical field of view from the look direction, so surely on screen. */
    private static final double IN_VIEW_SHARE = 0.8;

    private Translator api;
    private final Map<Integer, Missile> missiles = new HashMap<>();
    /** Effects of missiles that are gone, living out their smoke: effect to the time (nanoTime) it is removed. */
    private final Map<Effect, Long> fading = new HashMap<>();

    @Override
    public void register(TmcgiRegistrar registrar) {
        api = registrar.translator("manpads_tmcgi:missiles", "v3+").targets("manpads");
        api.onFrame(this::frame);
        api.hookParticles(this::particle, SMOKE, FLAME);
    }

    private enum State {
        /** The arrow is there (possibly not a missile yet). */
        ARROW,
        /** A missile whose arrow left: followed by its particles. */
        GHOST,
        /** Done: kept only while its path is, so its last vanilla particles stay hidden. */
        GONE
    }

    private static final class Missile {
        final int id;
        State state = State.ARROW;
        final ArrayDeque<double[]> path = new ArrayDeque<>();
        /** The missile's place and velocity (blocks a second). */
        double x, y, z, vx, vy, vz;
        boolean seen;
        Effect effect;
        boolean spawning;
        // Ghost: when the place was last measured from a particle, and the best particle of this frame (farthest ahead near the predicted place).
        long measured;
        double mx, my, mz;
        /** The particle the last measurement came from: a new one has to be ahead of it. */
        double px, py, pz;
        double bestAhead;
        double[] best;

        Missile(int id) {
            this.id = id;
        }

        double speed() {
            return Math.sqrt(vx * vx + vy * vy + vz * vz);
        }
    }

    /** Every frame (render thread): follows the arrows and ghosts, starts and stops the missiles' effects. */
    private void frame() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        long now = System.nanoTime();
        if (level == null || mc.player == null) {
            clearAll();
            return;
        }
        Vec3 player = mc.player.position();
        for (Missile missile : missiles.values()) {
            missile.seen = false;
        }
        for (Entity entity : level.entitiesForRendering()) {
            if (!(entity instanceof AbstractArrow) || entity.isRemoved() || entity.position().distanceToSqr(player) > RANGE * RANGE) {
                continue;
            }
            Missile missile = missiles.get(entity.getId());
            if (missile == null || missile.state == State.GONE) {
                missile = new Missile(entity.getId());
                missiles.put(missile.id, missile);
            } else if (missile.state == State.GHOST) {
                // The arrow is back in range: follow it again.
                missile.state = State.ARROW;
                missile.effect.attachToEntity(missile.id, 0, 0, 0);
            }
            missile.seen = true;
            Vec3 at = entity.position();
            Vec3 v = entity.getDeltaMovement();
            missile.x = at.x;
            missile.y = at.y;
            missile.z = at.z;
            missile.vx = v.x * 20;
            missile.vy = v.y * 20;
            missile.vz = v.z * 20;
            addPath(missile, now);
            if (missile.effect != null) {
                // Spawns while it flies: the trail does not depend on its particles being in view.
                setSpawning(missile, missile.speed() >= MIN_SPEED * 20);
            }
        }
        for (Iterator<Missile> it = missiles.values().iterator(); it.hasNext(); ) {
            Missile missile = it.next();
            if (!missile.seen && missile.state == State.ARROW) {
                double dx = missile.x - player.x, dz = missile.z - player.z;
                if (missile.effect != null && missile.spawning && dx * dx + dz * dz > REMOVED_NEAR * REMOVED_NEAR) {
                    toGhost(missile, now);
                } else {
                    leave(missile, now);
                }
            }
            if (missile.state == State.GHOST) {
                followGhost(missile, now, mc);
            }
            trim(missile, now);
            if (missile.state == State.GONE && missile.path.isEmpty()) {
                it.remove();
            }
        }
        fading.entrySet().removeIf(e -> {
            if (now >= e.getValue()) {
                e.getKey().remove();
                return true;
            }
            return false;
        });
    }

    private void toGhost(Missile missile, long now) {
        missile.state = State.GHOST;
        missile.measured = now;
        missile.mx = missile.x;
        missile.my = missile.y;
        missile.mz = missile.z;
        missile.px = missile.x - missile.vx / 20 * TRAIL_BEHIND;
        missile.py = missile.y - missile.vy / 20 * TRAIL_BEHIND;
        missile.pz = missile.z - missile.vz / 20 * TRAIL_BEHIND;
        missile.best = null;
        missile.bestAhead = Double.NEGATIVE_INFINITY;
        missile.effect.attachToEntity(-1, 0, 0, 0);
        missile.effect.at(missile.x, missile.y, missile.z);
    }

    /** A ghost: takes this frame's best particle as its new place (and its velocity from the move), else flies on; let go when lost. */
    private void followGhost(Missile missile, long now, Minecraft mc) {
        double[] best = missile.best;
        missile.best = null;
        missile.bestAhead = Double.NEGATIVE_INFINITY;
        double speedNow = missile.speed();
        if (best != null && speedNow > 1e-6
            && ((best[0] - missile.px) * missile.vx + (best[1] - missile.py) * missile.vy + (best[2] - missile.pz) * missile.vz) / speedNow > 0.2) {
            // A particle ahead of the last one: new. It was spawned a little behind the missile.
            double nx = best[0] + missile.vx / 20 * TRAIL_BEHIND, ny = best[1] + missile.vy / 20 * TRAIL_BEHIND, nz = best[2] + missile.vz / 20 * TRAIL_BEHIND;
            double elapsed = (now - missile.measured) / 1e9;
            if (elapsed > 0.03) {
                double wx = (nx - missile.mx) / elapsed, wy = (ny - missile.my) / elapsed, wz = (nz - missile.mz) / elapsed;
                double was = missile.speed(), measuredSpeed = Math.sqrt(wx * wx + wy * wy + wz * wz);
                if (measuredSpeed < was * 3 + 20) {
                    missile.vx = missile.vx * 0.5 + wx * 0.5;
                    missile.vy = missile.vy * 0.5 + wy * 0.5;
                    missile.vz = missile.vz * 0.5 + wz * 0.5;
                }
                missile.mx = nx;
                missile.my = ny;
                missile.mz = nz;
                missile.px = best[0];
                missile.py = best[1];
                missile.pz = best[2];
                missile.measured = now;
            }
        }
        double since = (now - missile.measured) / 1e9;
        if (since > GHOST_LOST || since > GHOST_GONE_IN_VIEW && surelyInView(mc, missile.mx + missile.vx * since,
            missile.my + missile.vy * since, missile.mz + missile.vz * since)) {
            leave(missile, now);
            return;
        }
        missile.x = missile.mx + missile.vx * since;
        missile.y = missile.my + missile.vy * since;
        missile.z = missile.mz + missile.vz * since;
        missile.effect.at(missile.x, missile.y, missile.z);
        addPath(missile, now);
    }

    /** Whether a place is well inside the player's view, where TMCGI sees its particles. */
    private static boolean surelyInView(Minecraft mc, double x, double y, double z) {
        Vec3 eye = mc.player.getEyePosition(1), look = mc.player.getViewVector(1);
        double dx = x - eye.x, dy = y - eye.y, dz = z - eye.z, length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (length < 1e-6) {
            return true;
        }
        double half = Math.toRadians(mc.options.fov().get() * 0.5 * IN_VIEW_SHARE);
        return (dx * look.x + dy * look.y + dz * look.z) / length >= Math.cos(half);
    }

    private void setSpawning(Missile missile, boolean spawn) {
        if (spawn != missile.spawning) {
            missile.spawning = spawn;
            missile.effect.active(spawn);
        }
    }

    private static void addPath(Missile missile, long now) {
        double[] tail = missile.path.peekLast();
        if (tail == null || sq(tail[0] - missile.x, tail[1] - missile.y, tail[2] - missile.z) >= PATH_SPACING * PATH_SPACING) {
            missile.path.addLast(new double[] {missile.x, missile.y, missile.z, now});
        }
    }

    private static void trim(Missile missile, long now) {
        while (!missile.path.isEmpty() && (now - missile.path.peekFirst()[3]) / 1e9 > PATH_SECONDS) {
            missile.path.removeFirst();
        }
    }

    /** A smoke or flame particle (render thread, before it is sent): a missile's own is hidden; an arrow it belongs to becomes a missile. */
    private void particle(CapturedParticle particle) {
        double x = particle.x(), y = particle.y(), z = particle.z();
        for (Missile missile : missiles.values()) {
            if (missile.state == State.GHOST) {
                // Near where the ghost should be: hidden, and the one farthest ahead is its newest.
                double speed = missile.speed();
                double r = Math.max(6, speed * 0.25 + 4);
                double dx = x - missile.x, dy = y - missile.y, dz = z - missile.z;
                if (dx * dx + dy * dy + dz * dz <= r * r) {
                    particle.hide();
                    double ahead = speed > 1e-6 ? (dx * missile.vx + dy * missile.vy + dz * missile.vz) / speed : 0;
                    if (ahead > missile.bestAhead) {
                        missile.bestAhead = ahead;
                        missile.best = new double[] {x, y, z};
                    }
                    return;
                }
            }
            if (missile.state == State.ARROW && missile.effect == null && missile.speed() < MIN_SPEED * 20) {
                continue;
            }
            if (nearPath(missile, x, y, z)) {
                particle.hide();
                if (missile.state == State.ARROW && missile.effect == null) {
                    missile.effect = missileEffect(missile);
                    missile.spawning = true;
                }
                return;
            }
        }
    }

    private static boolean nearPath(Missile missile, double x, double y, double z) {
        double r2 = NEAR_PATH * NEAR_PATH;
        double[] previous = null;
        for (double[] point : missile.path) {
            if (previous != null && segmentDistanceSq(previous, point, x, y, z) <= r2) {
                return true;
            }
            previous = point;
        }
        if (previous != null) {
            return segmentDistanceSq(previous, new double[] {missile.x, missile.y, missile.z}, x, y, z) <= r2;
        }
        return sq(missile.x - x, missile.y - y, missile.z - z) <= r2;
    }

    private static double segmentDistanceSq(double[] a, double[] b, double x, double y, double z) {
        double dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2];
        double length = dx * dx + dy * dy + dz * dz;
        double t = length < 1e-9 ? 0 : Math.max(0, Math.min(1, ((x - a[0]) * dx + (y - a[1]) * dy + (z - a[2]) * dz) / length));
        return sq(a[0] + dx * t - x, a[1] + dy * t - y, a[2] + dz * t - z);
    }

    private static double sq(double x, double y, double z) {
        return x * x + y * y + z * z;
    }

    /** The effect of a missile: follows the arrow; smoke in world space, exhaust with the missile, an orange flickering light. */
    private Effect missileEffect(Missile missile) {
        // The trail is as long as the missile flies in the smoke's lifetime: the culling box goes that far.
        double speed = Math.max(missile.speed(), 10);
        float reach = (float) Math.min(512, speed * SMOKE_MAX_LIFE + 16);
        // About six puffs a block, so the trail stays closed at any speed.
        float rate = (float) Math.max(60, Math.min(900, speed * 6));
        Effect effect = api.effect("missile/" + missile.id).attachToEntity(missile.id, 0, 0, 0).reach(reach);

        effect.emitter("smoke").sprite(Effect.SMOKE).worldSpace(true).softEdge(1.0f).rate(rate)
            .lifetime(SMOKE_MIN_LIFE, SMOKE_MAX_LIFE).sphere(0.12f, false).velocityCone(0, 1, 0, 180, 0.05f, 0.35f)
            .subUvFrame(0, 63).rotation(0, 360).spin(8)
            .drag(0.9f).acceleration(0, 0.12f, 0)
            .sizeCurve(new float[] {0, 0.08f, 0.4f, 1}, new float[] {0.35f, 1.1f, 2.6f, 4.2f}, 1)
            // Lit orange by the exhaust at first (above 1 it glows), then white grey, thinning out.
            .colorCurve(new float[] {0, 0.04f, 0.35f, 1},
                new float[] {1.8f, 1.1f, 0.55f, 0.0f, 0.92f, 0.88f, 0.82f, 0.8f, 0.8f, 0.8f, 0.8f, 0.45f, 0.72f, 0.72f, 0.74f, 0});

        effect.emitter("exhaust").sprite(Effect.SMOKE).blend(Effect.Blend.ADDITIVE).softEdge(0.2f).rate(160)
            .lifetime(0.04f, 0.1f).sphere(0.06f, false).subUvFrame(0, 63).rotation(0, 360)
            .size(0.35f, 0.65f, 1).colorOverLife(7, 3.5f, 1.2f, 1, 3, 0.7f, 0.15f, 0);

        effect.light(1, 0.55f, 0.25f, 1.6f, 12).lightFlicker(0.5f);
        return effect;
    }

    /** The missile is gone: its effect stays where it was, stops spawning and is removed when its smoke is gone. */
    private void leave(Missile missile, long now) {
        missile.state = State.GONE;
        Effect effect = missile.effect;
        if (effect == null) {
            return;
        }
        effect.attachToEntity(-1, 0, 0, 0);
        effect.at(missile.x, missile.y, missile.z);
        effect.active(false).removeLight();
        fading.put(effect, now + (long) ((SMOKE_MAX_LIFE + 1) * 1e9));
        missile.effect = null;
    }

    private void clearAll() {
        for (Missile missile : missiles.values()) {
            if (missile.effect != null) {
                missile.effect.remove();
            }
        }
        missiles.clear();
        fading.keySet().forEach(Effect::remove);
        fading.clear();
    }
}
