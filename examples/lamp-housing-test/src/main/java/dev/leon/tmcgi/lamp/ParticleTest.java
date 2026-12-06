package dev.leon.tmcgi.lamp;

import dev.leon.tmcgiue.api.CapturedParticle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.Map;

/** Client/render thread only. Count hook observations, not unique particle instances. */
final class ParticleTest {
    private static final Logger LOG = LoggerFactory.getLogger("TMCGI-Particle-Test");
    private static final int PHASE_TICKS = 100;
    private final Map<String, Integer> left = new HashMap<>(), right = new HashMap<>();
    private ClientLevel world;
    private double leftX, leftZ, rightX, rightZ, y;
    private int ticks, hidden;
    private boolean filtering;

    void start(Minecraft mc) {
        if (mc.player == null || mc.level == null) return;
        double yaw = Math.toRadians(mc.player.getYRot());
        double cos = Math.cos(yaw), sin = Math.sin(yaw);
        double x = mc.player.getX() - sin * 3, z = mc.player.getZ() + cos * 3;
        leftX = x + cos;
        leftZ = z + sin;
        rightX = x - cos;
        rightZ = z - sin;
        y = mc.player.getY() + 1;
        world = mc.level;
        ticks = 0;
        filtering = false;
        resetCounts();
        say(mc, "Particle test started: face ahead, flames on the left, smoke on the right. Both are shown for the first 5 s.");
    }

    void tick(Minecraft mc) {
        if (world == null) return;
        if (world != mc.level || mc.player == null) {
            world = null;
            return;
        }
        if (ticks == PHASE_TICKS || ticks == 2 * PHASE_TICKS) {
            String summary = (filtering ? "Filtered" : "Baseline") + ": left " + left + ", right " + right + ", quads hidden " + hidden;
            say(mc, summary);
            LOG.info("[TMCGI API] event=particle_test phase={} left_typeIds={} right_typeIds={} hidden={}",
                filtering ? "filter" : "baseline", left, right, hidden);
            if (filtering) {
                world = null;
                return;
            }
            filtering = true;
            resetCounts();
            say(mc, "For the next 5 s both keep spawning; only particles with typeId minecraft:smoke are hidden in the test area.");
        }
        if (ticks % 2 == 0) {
            mc.particleEngine.createParticle(ParticleTypes.FLAME, leftX, y, leftZ, 0, 0.015, 0);
            mc.particleEngine.createParticle(ParticleTypes.SMOKE, rightX, y, rightZ, 0, 0.015, 0);
        }
        ticks++;
    }

    void capture(CapturedParticle particle) {
        if (world == null || particle.y() < y - 0.5 || particle.y() > y + 2) return;
        Map<String, Integer> seen;
        if (near(particle, leftX, leftZ)) seen = left;
        else if (near(particle, rightX, rightZ)) seen = right;
        else return;
        String id = particle.typeId();
        seen.merge(id == null ? "<null>" : id, 1, Integer::sum);
        if (filtering && "minecraft:smoke".equals(id)) {
            particle.hide();
            hidden++;
        }
    }

    private static boolean near(CapturedParticle p, double x, double z) {
        double dx = p.x() - x, dz = p.z() - z;
        return dx * dx + dz * dz < 0.8 * 0.8;
    }

    private void resetCounts() {
        left.clear();
        right.clear();
        hidden = 0;
    }

    private static void say(Minecraft mc, String message) {
        mc.gui.hud.getChat().addClientSystemMessage(Component.literal(message));
    }
}
