package dev.leon.tmcgiue;

import dev.leon.tmcgiue.core.BridgeProtocol;
import dev.leon.tmcgiue.core.BridgeConnection;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.BlockDestructionProgress;

import java.util.SortedSet;

/**
 * The cracks on a block that is being broken. Minecraft draws them in its own world rendering, which the renderer replaces, so the blocks that are being broken (their position
 * and stage, 0 to 9) go to the renderer, which puts a slightly larger box with the crack texture around each. The ten crack textures are sent once per connection, as
 * block textures.
 */
final class BlockBreakExport {
    private static final int MAX_BLOCKS = 16;
    private static int texturesGeneration = -1;
    private static int listGeneration = -1;
    private static String lastList = "";

    private BlockBreakExport() {
    }

    /** Render thread, every frame with a level. */
    static void update(ClientLevel level, BridgeConnection connection) {
        int generation = connection.epoch();
        if (generation != texturesGeneration) {
            texturesGeneration = generation;
            for (int stage = 0; stage < 10; stage++) {
                byte[] png = TextureScaler.limit(EntityCapture.readResource(Identifier.fromNamespaceAndPath("minecraft", "textures/block/destroy_stage_" + stage + ".png")),
                    TextureScaler.BLOCK_SIZE, "destroy_stage_" + stage);
                if (png.length > 0) {
                    connection.sendUrgent(BridgeProtocol.blockTexture("block/destroy_stage_" + stage, png, new byte[0], new byte[0], new byte[0]));
                }
            }
        }
        int[] blocks = new int[MAX_BLOCKS * 4];
        int count = 0;
        StringBuilder list = new StringBuilder();
        // 1.21.11 PORT: the level renderer keeps the cracks (access widener; 26.2: the level).
        for (Long2ObjectMap.Entry<SortedSet<BlockDestructionProgress>> entry : Minecraft.getInstance().levelRenderer.destructionProgress.long2ObjectEntrySet()) {
            SortedSet<BlockDestructionProgress> progresses = entry.getValue();
            if (progresses == null || progresses.isEmpty() || count >= MAX_BLOCKS) {
                continue;
            }
            BlockPos pos = BlockPos.of(entry.getLongKey());
            int stage = Math.max(0, Math.min(9, progresses.last().getProgress()));
            blocks[count * 4] = pos.getX();
            blocks[count * 4 + 1] = pos.getY();
            blocks[count * 4 + 2] = pos.getZ();
            blocks[count * 4 + 3] = stage;
            list.append(pos.getX()).append(',').append(pos.getY()).append(',').append(pos.getZ()).append(',').append(stage).append(';');
            count++;
        }
        String now = list.toString();
        if (generation != listGeneration || !now.equals(lastList)) {
            listGeneration = generation;
            lastList = now;
            connection.sendUrgent(BridgeProtocol.blockBreak(blocks, count));
        }
    }
}
