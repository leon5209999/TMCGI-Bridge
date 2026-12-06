package dev.leon.tmcgi.litematica;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * What Litematica decided to show, section by section, as its own chunk builder found it (the mixins feed this; nothing here touches TMCGI, so it is safe to load
 * without TMCGI). Litematica's builder runs on its worker threads: a rebuild of a section collects the blocks it renders into a list of its thread, and at its end
 * the list replaces the section's. The translator reads the sections on the render thread.
 */
public final class SchematicSections {
    /** A block Litematica renders: fluid is true for a fluid it renders (its block state is the fluid's block). */
    public record Shown(BlockPos pos, BlockState state, boolean fluid) {
    }

    /** One rebuilt section: its origin and its blocks by position (BlockPos.asLong). */
    public record Section(BlockPos origin, Map<Long, Shown> blocks) {
    }

    private static final ThreadLocal<List<Shown>> CURRENT = new ThreadLocal<>();
    private static final Map<Long, Section> SECTIONS = new ConcurrentHashMap<>();
    private static final ConcurrentLinkedQueue<Long> CHANGED = new ConcurrentLinkedQueue<>();
    private static volatile boolean reset;
    private static volatile Method getOrigin;

    private SchematicSections() {
    }

    /** ChunkRendererSchematicVbo.rebuildChunk starts on this thread. */
    public static void beginRebuild() {
        CURRENT.set(new ArrayList<>());
    }

    /** Litematica renders this block in the section being rebuilt on this thread. */
    public static void shown(BlockState state, BlockPos pos, boolean fluid) {
        List<Shown> list = CURRENT.get();
        if (list != null) {
            list.add(new Shown(pos.immutable(), state, fluid));
        }
    }

    /**
     * The rebuild ended: the section (renderer is the ChunkRendererSchematicVbo) now shows what was collected, unless the task (ChunkRenderTaskSchematic) is not
     * compiling any more. rebuildChunk returns early, having built nothing, for a task that was cancelled; publishing its empty list would wipe the section.
     */
    public static void endRebuild(Object renderer, Object task) {
        List<Shown> list = CURRENT.get();
        CURRENT.remove();
        BlockPos origin = origin(renderer);
        if (list == null || origin == null || !compiling(task)) {
            return;
        }
        Map<Long, Shown> blocks = new HashMap<>(list.size() * 2);
        for (Shown shown : list) {
            // A fluid and a waterlogged block at one place: the block wins, the fluid is drawn with it.
            blocks.merge(shown.pos().asLong(), shown, (a, b) -> a.fluid() ? b : a);
        }
        long key = origin.asLong();
        if (blocks.isEmpty()) {
            if (SECTIONS.remove(key) != null) {
                changed(key);
            }
            return;
        }
        SECTIONS.put(key, new Section(origin, Map.copyOf(blocks)));
        changed(key);
        // The faces on the borders of the sections next to it are culled against this one: they are built again too.
        for (net.minecraft.core.Direction face : net.minecraft.core.Direction.values()) {
            long next = origin.relative(face, 16).asLong();
            if (SECTIONS.containsKey(next)) {
                changed(next);
            }
        }
    }

    /** Litematica let go of the section's renderer (it left the render range). */
    public static void released(Object renderer) {
        BlockPos origin = origin(renderer);
        if (origin != null && SECTIONS.remove(origin.asLong()) != null) {
            changed(origin.asLong());
        }
    }

    /** The schematic world was made again (a new world or dimension, placements reloaded): every section goes. */
    public static void resetAll() {
        SECTIONS.clear();
        reset = true;
    }

    /** True once after resetAll. */
    public static boolean takeReset() {
        boolean was = reset;
        reset = false;
        return was;
    }

    private static final java.util.Set<Long> PENDING = ConcurrentHashMap.newKeySet();

    /** Queues a section to be built again, once however often it changes before that. */
    private static void changed(long key) {
        if (PENDING.add(key)) {
            CHANGED.add(key);
        }
    }

    /** The next section key that changed since it was last taken, or null. */
    public static Long nextChanged() {
        Long key = CHANGED.poll();
        if (key != null) {
            PENDING.remove(key);
        }
        return key;
    }

    public static Section section(long key) {
        return SECTIONS.get(key);
    }

    /** The block Litematica shows at a position, if its section is known (for face culling across sections). */
    public static Shown at(BlockPos pos) {
        Section section = SECTIONS.get(BlockPos.asLong(pos.getX() & ~15, pos.getY() & ~15, pos.getZ() & ~15));
        return section == null ? null : section.blocks().get(pos.asLong());
    }

    public static int sectionCount() {
        return SECTIONS.size();
    }

    private static volatile Method getStatus;

    /** ChunkRenderTaskSchematic.getStatus() is COMPILING (by reflection). When it cannot be read the result counts. */
    private static boolean compiling(Object task) {
        try {
            Method method = getStatus;
            if (method == null) {
                method = task.getClass().getMethod("getStatus");
                getStatus = method;
            }
            return String.valueOf(method.invoke(task)).equals("COMPILING");
        } catch (ReflectiveOperationException | RuntimeException e) {
            LitematicaTranslator.warnOnce("status", "Litematica's ChunkRenderTaskSchematic.getStatus() is not there (another Litematica version?)", e);
            return true;
        }
    }

    /** ChunkRendererSchematicVbo.getOrigin(), found by reflection (the type is Litematica's; this mod is not compiled against it). */
    private static BlockPos origin(Object renderer) {
        try {
            Method method = getOrigin;
            if (method == null) {
                method = renderer.getClass().getMethod("getOrigin");
                getOrigin = method;
            }
            return ((BlockPos) method.invoke(renderer)).immutable();
        } catch (ReflectiveOperationException | ClassCastException e) {
            LitematicaTranslator.warnOnce("origin", "Litematica's ChunkRendererSchematicVbo.getOrigin() is not there (another Litematica version?)", e);
            return null;
        }
    }
}
