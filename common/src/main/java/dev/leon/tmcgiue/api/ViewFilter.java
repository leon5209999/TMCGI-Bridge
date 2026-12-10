package dev.leon.tmcgiue.api;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * What an extra view draws (see {@link View#filter}): everything but what is listed ({@link #hide}), or only what is listed ({@link #only}). What can be listed:
 * whole layers of TMCGI's world, Minecraft entities by their id, and this translator's own models and rig instances. The sky, sun, clouds and fog are not objects:
 * switch them with {@link View#feature} ("Atmosphere", "Cloud", "Fog", ...). Lights still light what is drawn; hidden objects cast no shadow in the view.
 *
 * <p>Cost: the renderer gathers the listed objects for every picture of the view. Small lists are cheap; a whole layer of the world ({@link Layer#BLOCKS} is
 * thousands of section components) costs a little on the game thread per picture.
 */
public final class ViewFilter {
    /** Whole layers of TMCGI's world. */
    public enum Layer {
        /** The blocks of the loaded chunks (sections: solid, water, glass, glowing faces, breaking cracks). */
        BLOCKS,
        /** TMCGI's far terrain beyond the loaded chunks. */
        FAR_TERRAIN,
        /** Minecraft's entities (players, mobs, items, ...), with what they hold and wear. */
        ENTITIES,
        /** Block entities (chests, signs, banners, ...). */
        BLOCK_ENTITIES,
        /** Every translator's models and rig instances. */
        MODELS,
        /** Particles. */
        PARTICLES,
        /** The first-person hand and held item of the main camera. */
        HAND
    }

    private final boolean only;
    private final Set<Layer> layers = EnumSet.noneOf(Layer.class);
    private final List<Integer> entities = new ArrayList<>();
    private final List<Model> models = new ArrayList<>();
    private final List<RigInstance> rigs = new ArrayList<>();

    private ViewFilter(boolean only) {
        this.only = only;
    }

    /** Draws everything but what is listed. */
    public static ViewFilter hide() {
        return new ViewFilter(false);
    }

    /** Draws only what is listed (nothing else: list the layers to keep, as BLOCKS). */
    public static ViewFilter only() {
        return new ViewFilter(true);
    }

    public ViewFilter layer(Layer... list) {
        Collections.addAll(layers, list);
        return this;
    }

    /** Minecraft entities by their id (Entity.getId()). */
    public ViewFilter entity(int... ids) {
        for (int id : ids) {
            entities.add(id);
        }
        return this;
    }

    /** This translator's models. */
    public ViewFilter model(Model... list) {
        Collections.addAll(models, list);
        return this;
    }

    /** This translator's rig instances. */
    public ViewFilter rig(RigInstance... list) {
        Collections.addAll(rigs, list);
        return this;
    }

    public boolean isOnly() {
        return only;
    }

    public Set<Layer> layers() {
        return Collections.unmodifiableSet(layers);
    }

    public List<Integer> entities() {
        return Collections.unmodifiableList(entities);
    }

    public List<Model> models() {
        return Collections.unmodifiableList(models);
    }

    public List<RigInstance> rigs() {
        return Collections.unmodifiableList(rigs);
    }
}
