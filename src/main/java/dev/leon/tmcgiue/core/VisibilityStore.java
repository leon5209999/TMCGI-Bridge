package dev.leon.tmcgiue.core;

import dev.leon.tmcgiue.api.Visibility;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What translators set to be hidden, one thing at a time (version free): entities by id, block entities by position. A thing set by a translator that is not active
 * (off, paused) is shown as usual. The platform asks it per entity and block entity it captures, and from the mixins that stop Minecraft's own drawing.
 */
public final class VisibilityStore {
    public static final VisibilityStore INSTANCE = new VisibilityStore();

    private record Setting(String translator, Visibility visibility) {
    }

    private final Map<Integer, Setting> entities = new ConcurrentHashMap<>();
    private final Map<Long, Setting> blockEntities = new ConcurrentHashMap<>();
    private volatile boolean empty = true;

    private VisibilityStore() {
    }

    /** Nothing is set: the platform skips the lookups. */
    public boolean isEmpty() {
        return empty;
    }

    public void entity(String translator, int id, Visibility visibility) {
        if (visibility == null || visibility == Visibility.SHOWN) {
            entities.remove(id);
        } else {
            entities.put(id, new Setting(translator, visibility));
        }
        empty = entities.isEmpty() && blockEntities.isEmpty();
    }

    public void blockEntity(String translator, int x, int y, int z, Visibility visibility) {
        long key = pack(x, y, z);
        if (visibility == null || visibility == Visibility.SHOWN) {
            blockEntities.remove(key);
        } else {
            blockEntities.put(key, new Setting(translator, visibility));
        }
        empty = entities.isEmpty() && blockEntities.isEmpty();
    }

    /** True when the entity is not to be captured for the renderer. */
    public boolean entityHiddenInRenderer(int id) {
        return hiddenIn(entities.get(id), Visibility.HIDDEN_IN_RENDERER);
    }

    /** True when Minecraft is not to draw the entity itself. */
    public boolean entityHiddenInMinecraft(int id) {
        return hiddenIn(entities.get(id), Visibility.HIDDEN_IN_MINECRAFT);
    }

    public boolean blockEntityHiddenInRenderer(int x, int y, int z) {
        return hiddenIn(blockEntities.get(pack(x, y, z)), Visibility.HIDDEN_IN_RENDERER);
    }

    public boolean blockEntityHiddenInMinecraft(int x, int y, int z) {
        return hiddenIn(blockEntities.get(pack(x, y, z)), Visibility.HIDDEN_IN_MINECRAFT);
    }

    /** A new world or connection: entity ids and positions mean other things now. */
    public void clear() {
        entities.clear();
        blockEntities.clear();
        empty = true;
    }

    private static boolean hiddenIn(Setting setting, Visibility where) {
        return setting != null && (setting.visibility == Visibility.HIDDEN || setting.visibility == where)
            && TranslatorRegistry.INSTANCE.isActive(setting.translator);
    }

    private static long pack(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }
}
