package dev.leon.tmcgi.cape;

import dev.leon.tmcgiue.api.CapturedPart;
import dev.leon.tmcgiue.api.Channel;
import dev.leon.tmcgiue.api.Cloth;
import dev.leon.tmcgiue.api.ClothMesh;
import dev.leon.tmcgiue.api.Material;
import dev.leon.tmcgiue.api.TmcgiRegistrar;
import dev.leon.tmcgiue.api.TmcgiTranslator;
import dev.leon.tmcgiue.api.Translator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.ClientAsset;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.PlayerModelPart;

/**
 * Players' capes as cloth in the TMCGI renderer: an example of the cloth API (API v3). Each player with a cape shown gets a cloth of the cape's size, pinned at
 * the shoulders, with the cape's own texture; it swings as the player walks, runs, jumps, turns and crouches, and with the weather's wind. Minecraft's own cape
 * (a stiff board that flaps by an angle) is hidden from the renderer's picture by a part hook; Minecraft's picture keeps it.
 *
 * <p>Minecraft's cape: a box 10 x 16 x 1 pixels hanging from the top of the back, its outer side at (1, 1) to (11, 17) of a 64 x 32 texture. Here it is one
 * sheet of 10 x 16 cells, both sides showing the outer side (the inner side, at (12, 1), would need a second sheet).
 */
public final class CapeCloth implements TmcgiTranslator {
    private static final float PIXEL = 1.0f / 16.0f;
    /** The cape's size and its texture region (64 x 32). */
    private static final float WIDTH = 10 * PIXEL, HEIGHT = 16 * PIXEL;
    private static final float U0 = 1 / 64f, V0 = 1 / 32f, U1 = 11 / 64f, V1 = 17 / 32f;
    /** Where the cape hangs from, from the player's feet in the body's axes (z forward): the top of the back, a little behind it. Crouched: lower, further back. */
    private static final double TOP = 24 * PIXEL, BACK = -2.5 * PIXEL, CROUCHED_TOP = 20 * PIXEL, CROUCHED_BACK = -5 * PIXEL;
    /** How far the cape tips back while crouched (degrees), as the body leans forward. */
    private static final float CROUCH_TILT = 28;
    /** Players further than this (blocks) have no cloth. */
    private static final double RANGE = 64;
    /** The cape in water: gravity left after buoyancy, and how strongly the water slows it. */
    private static final float WATER_GRAVITY = 0.15f, WATER_DAMPING = 0.15f, WATER_DRAG = 1.0f;

    private Translator api;
    private final Map<Integer, Cape> capes = new HashMap<>();

    private static final class Cape {
        Cloth cloth;
        String texture;
        boolean seen;
        /** Whether the cape is set up for water (null: not set yet). */
        Boolean wet;
    }

    @Override
    public void register(TmcgiRegistrar registrar) {
        api = registrar.translator("cape_cloth_tmcgi:capes", "v3+").targets("minecraft");
        api.onFrame(this::frame);
        api.hookParts(Channel.ENTITIES, this::part, "minecraft:player");
    }

    /** Every frame (render thread): a cloth for each player whose cape is shown, placed on its body. */
    private void frame() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) {
            capes.values().forEach(cape -> cape.cloth.remove());
            capes.clear();
            return;
        }
        for (Cape cape : capes.values()) {
            cape.seen = false;
        }
        for (AbstractClientPlayer player : level.players()) {
            String texture = capeTexture(player);
            if (texture == null || player.distanceToSqr(mc.player) > RANGE * RANGE) {
                continue;
            }
            Cape cape = capes.computeIfAbsent(player.getId(), id -> new Cape());
            cape.seen = true;
            if (cape.cloth == null || !texture.equals(cape.texture)) {
                if (cape.cloth != null) {
                    cape.cloth.remove();
                }
                cape.texture = texture;
                cape.cloth = newCape(player.getId(), texture);
                cape.wet = null;
            }
            boolean crouched = player.isCrouching();
            float partialTick = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
            // Swimming and crawling: Minecraft turns the whole body about the feet by this pitch (AvatarRenderer.setupRotations), lying face down at 90.
            float swim = player.getSwimAmount(partialTick);
            float bodyPitch = swim > 0 ? Mth.lerp(swim, 0, player.isInWater() ? 90 + player.getXRot(partialTick) : 90) : 0;
            // Where the cape hangs in the upright body, then (swimming) moved as Minecraft moves the lying body, then turned with the body.
            double y = crouched ? CROUCHED_TOP : TOP, z = crouched ? CROUCHED_BACK : BACK;
            if (swim > 0 && player.isVisuallySwimming()) {
                y -= 1;
                z -= 0.3;
            }
            double p = Math.toRadians(bodyPitch), cp = Math.cos(p), sp = Math.sin(p);
            cape.cloth.attachToEntity(player.getId(), 0, y * cp - z * sp, y * sp + z * cp)
                // The sheet's front faces +z; turned around, it faces back, its left edge (u0) on the player's left as seen from behind. The body's pitch,
                // applied before the turn, is the opposite pitch after it.
                .rotation(180, (crouched ? -CROUCH_TILT : 0) - bodyPitch, 0)
                // The camera is inside the player in first person: its own cape would cover the view.
                .visible(player != mc.player || !mc.options.getCameraType().isFirstPerson());
            // In water: buoyant (little gravity), slowed hard by the water, no weather wind. Cheap to change: no rebuild.
            boolean wet = player.isUnderWater() || player.isInWater() && swim > 0;
            if (!Boolean.valueOf(wet).equals(cape.wet)) {
                cape.wet = wet;
                if (wet) {
                    cape.cloth.gravity(WATER_GRAVITY).damping(WATER_DAMPING).drag(WATER_DRAG).weatherWind(0);
                } else {
                    cape.cloth.damping(Cloth.Fabric.CLOTH.damping).drag(Cloth.Fabric.CLOTH.drag).gravity(1).weatherWind(1);
                }
            }
        }
        for (Iterator<Cape> it = capes.values().iterator(); it.hasNext(); ) {
            Cape cape = it.next();
            if (!cape.seen) {
                cape.cloth.remove();
                it.remove();
            }
        }
    }

    private Cloth newCape(int playerId, String texture) {
        ClothMesh mesh = ClothMesh.grid(WIDTH, HEIGHT, 10, 16, U0, V0, U1, V1).pinAbove(0);
        // The body and the legs as capsules in the cloth's axes. Turned around, the cloth's -z is the player's forward: the body's middle is as far in front of
        // the sheet as the sheet hangs behind it (BACK). Two side by side for the body's width, two for the legs.
        float body = (float) BACK;
        return api.cloth("cape/" + playerId)
            .mesh(mesh)
            .texture(api.texture(texture))
            .material(Material.OPAQUE)
            .fabric(Cloth.Fabric.CLOTH)
            .capsule(-2 * PIXEL, -1 * PIXEL, body, -2 * PIXEL, -11 * PIXEL, body, 2.2f * PIXEL)
            .capsule(2 * PIXEL, -1 * PIXEL, body, 2 * PIXEL, -11 * PIXEL, body, 2.2f * PIXEL)
            .capsule(-2 * PIXEL, -13 * PIXEL, body, -2 * PIXEL, -23 * PIXEL, body, 2.0f * PIXEL)
            .capsule(2 * PIXEL, -13 * PIXEL, body, 2 * PIXEL, -23 * PIXEL, body, 2.0f * PIXEL);
    }

    /** The cape's texture name of a player whose cape Minecraft would draw, else null (no cape, cape hidden in the skin settings, invisible, wearing wings). */
    private static String capeTexture(AbstractClientPlayer player) {
        ClientAsset.Texture cape = player.getSkin().cape();
        if (cape == null || player.isInvisible() || !player.isModelPartShown(PlayerModelPart.CAPE)
            || player.getItemBySlot(EquipmentSlot.CHEST).has(DataComponents.GLIDER)) {
            return null;
        }
        return cape.texturePath().toString();
    }

    /** Minecraft's cape of a player that has a cloth is left out of the renderer's picture. */
    private void part(CapturedPart part) {
        Cape cape = capes.get(part.entityId());
        if (cape != null && cape.texture != null && cape.texture.equals(part.texture())) {
            part.hide();
        }
    }
}
