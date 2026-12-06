package dev.leon.tmcgiue;

import dev.leon.tmcgiue.core.BridgeProtocol;
import dev.leon.tmcgiue.core.BridgeConnection;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Lights that move with what gives them (the Dynamic Lights setting): a block that gives light held in a hand (the player's, another player's, a mob's) or lying
 * on the ground as an item. The light is the block's own: its light level (lightEmission of the state the item would place, so the blocks of mods too, and the level
 * a light block's item carries) and the colour the
 * blocks' lights have (EmitterColor). Items that are not blocks give no light. The renderer shines them like block lights; the nearest MAX are sent.
 */
final class DynamicLights {
    static final int MAX = 16;
    private static final double RANGE = 64.0;

    private static final int[] IDS = new int[MAX];
    private static final double[] POSITIONS = new double[MAX * 3];
    private static final int[] LEVELS = new int[MAX];
    private static final int[] COLORS = new int[MAX];
    private static final double[] DISTANCES = new double[MAX];
    private static int sentCount;
    private static int sentEpoch = -1;

    private DynamicLights() {
    }

    static void update(Minecraft minecraft, Camera camera, BridgeConnection connection) {
        ClientLevel level = minecraft.level;
        int count = 0;
        if (TmcgiSettings.dynamicLights && level != null && camera != null && camera.isInitialized()) {
            float partialTick = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
            Vec3 eye = camera.position();
            for (Entity entity : level.entitiesForRendering()) {
                if (entity.distanceToSqr(eye) > RANGE * RANGE) {
                    continue;
                }
                int light;
                BlockState state;
                if (entity instanceof ItemEntity item) {
                    state = blockOf(item.getItem());
                    light = state != null ? state.getLightEmission() : 0;
                } else if (entity instanceof LivingEntity living) {
                    // The brighter of the two hands.
                    BlockState main = blockOf(living.getMainHandItem());
                    BlockState off = blockOf(living.getOffhandItem());
                    int mainLight = main != null ? main.getLightEmission() : 0;
                    int offLight = off != null ? off.getLightEmission() : 0;
                    state = mainLight >= offLight ? main : off;
                    light = Math.max(mainLight, offLight);
                } else {
                    continue;
                }
                if (light <= 0) {
                    continue;
                }
                Vec3 at;
                // The light casts shadows, so it has to be outside the model that carries it and out of the blocks.
                Vec3 feet = entity.getPosition(partialTick);
                if (entity instanceof ItemEntity) {
                    // Above the item, which bobs up to about 0.6.
                    at = clear(level, entity, feet.add(0.0, 0.1, 0.0), feet.add(0.0, 0.7, 0.0));
                } else {
                    // In front of the body, where the hands are; in first person a little below the eye.
                    double y = entity == camera.entity() && !camera.isDetached() ? eye.y - 0.35 : feet.y + entity.getBbHeight() * 0.6;
                    Vec3 body = new Vec3(feet.x, y, feet.z);
                    Vec3 front = Vec3.directionFromRotation(0.0F, entity.getViewYRot(partialTick)).scale(entity.getBbWidth() * 0.5 + 0.2);
                    at = clear(level, entity, body, body.add(front));
                }
                double distance = at.distanceToSqr(eye);
                // Keep the nearest MAX, in order (insertion into a short sorted list).
                int slot = count < MAX ? count : MAX - 1;
                if (count >= MAX && distance >= DISTANCES[MAX - 1]) {
                    continue;
                }
                while (slot > 0 && DISTANCES[slot - 1] > distance) {
                    copy(slot - 1, slot);
                    slot--;
                }
                IDS[slot] = entity.getId();
                POSITIONS[slot * 3] = at.x;
                POSITIONS[slot * 3 + 1] = at.y;
                POSITIONS[slot * 3 + 2] = at.z;
                LEVELS[slot] = Math.min(light, 15);
                COLORS[slot] = EmitterColor.of(state);
                DISTANCES[slot] = distance;
                if (count < MAX) {
                    count++;
                }
            }
        }
        // Every frame while there are lights (they move); an empty frame once when the last one is gone, and again on a new connection.
        if (count > 0 || sentCount > 0 || connection.epoch() != sentEpoch) {
            connection.send(BridgeProtocol.dynamicLights(IDS, POSITIONS, LEVELS, COLORS, count));
            sentCount = count;
            sentEpoch = connection.epoch();
        }
    }

    /** The point on the way from from to to that is short of any block, by a little. */
    private static Vec3 clear(ClientLevel level, Entity entity, Vec3 from, Vec3 to) {
        BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, entity));
        if (hit.getType() == HitResult.Type.MISS) {
            return to;
        }
        return from.add(to.subtract(from).normalize().scale(Math.max(0.0, hit.getLocation().distanceTo(from) - 0.1)));
    }

    private static void copy(int from, int to) {
        IDS[to] = IDS[from];
        POSITIONS[to * 3] = POSITIONS[from * 3];
        POSITIONS[to * 3 + 1] = POSITIONS[from * 3 + 1];
        POSITIONS[to * 3 + 2] = POSITIONS[from * 3 + 2];
        LEVELS[to] = LEVELS[from];
        COLORS[to] = COLORS[from];
        DISTANCES[to] = DISTANCES[from];
    }

    private static BlockState blockOf(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof BlockItem block
            ? stack.getOrDefault(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY).apply(block.getBlock().defaultBlockState()) : null;
    }
}
