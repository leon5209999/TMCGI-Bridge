package dev.leon.tmcgiue.api;

/**
 * A piece of cloth simulated by the renderer (Unreal's Chaos Cloth): a flag, a banner, a cape, a curtain, a sail. Its shape ({@link ClothMesh}) hangs from its
 * pinned vertices, which follow what it is attached to; the rest moves with gravity, wind, the motion of the attachment and its colliders. Only the renderer
 * simulates and draws it: Minecraft's picture does not show it, and nothing in the game collides with it.
 *
 * <p>Axes: a cloth has its own (the axes of its mesh and colliders): x to the left, y up, z forward. Free ({@link #at}) they are the world's (x east, y up, z
 * south), turned by {@link #rotation}. Attached to an entity they are the entity's body's: z the way its body faces (for a living entity its body yaw, which
 * lags behind the head; otherwise its yaw), y up, then turned by {@link #rotation}. Attached to a model they are the model's (its transform without scale).
 *
 * <p>Look: the texture (from {@link Translator#texture} or a dynamic texture) with the {@link Material} and colour, as on a model. Physics: a {@link Fabric}, or
 * its values one by one. Colliders: spheres and capsules in the cloth's own axes, moving with it (the body of the player a cape hangs from).
 *
 * <p>Set the look, physics, mesh and colliders when they change: each change of the mesh or colliders makes the renderer build the cloth anew (a few
 * milliseconds; the simulation starts again from rest). Placement and wind may change every frame. At most {@link #MAX_PER_TRANSLATOR} cloths of a translator
 * are shown, the nearest first. All methods may be called from any thread; they return this cloth.
 *
 * @since API v3 (declare "v3+": on a TMCGI with API v1 or v2 this interface does not exist)
 */
public interface Cloth {
    /** At most this many cloths of a translator are shown, the nearest to the camera first. */
    int MAX_PER_TRANSLATOR = 32;
    /** At most this many colliders per cloth. */
    int MAX_COLLIDERS = 16;

    /** Physics presets: weight and stiffness of common cloths. */
    enum Fabric {
        /** Light and soft, flutters in the least wind. */
        SILK(0.08f, 1.0f, 0.02f, 0.02f, 0.06f),
        /** Woven cloth: a cape, a flag (the default). */
        CLOTH(0.25f, 1.0f, 0.1f, 0.03f, 0.04f),
        /** Heavy canvas: a sail, a tent. */
        CANVAS(0.6f, 1.0f, 0.4f, 0.05f, 0.03f),
        /** Stiff and heavy: a leather cloak. */
        LEATHER(1.0f, 1.0f, 0.8f, 0.08f, 0.02f);

        /** kg per square block. */
        public final float density;
        /** 0 to 1. */
        public final float stretch;
        /** 0 to 1. */
        public final float bend;
        /** 0 to 1. */
        public final float damping;
        /** Air drag, 0 to 1. */
        public final float drag;

        Fabric(float density, float stretch, float bend, float damping, float drag) {
            this.density = density;
            this.stretch = stretch;
            this.bend = bend;
            this.damping = damping;
            this.drag = drag;
        }
    }

    String key();

    /** The shape (copied). Without one the cloth is not shown. */
    Cloth mesh(ClothMesh mesh);

    /** The texture (from {@link Translator#texture}, a surface or a dynamic texture); {@link Mesh#NO_TEXTURE} for the colour alone (the default). */
    Cloth texture(int texture);

    /** {@link Material#OPAQUE} (the default, both sides drawn), {@link Material#GUIDE} or {@link Material#GLASS} (front only). */
    Cloth material(Material material);

    /** ARGB, multiplies the texture as on a model; with GUIDE and GLASS the alpha is the opacity. Default opaque white. */
    Cloth color(int argb);

    /** With {@link Material#GLASS}: the refraction's slab thickness, as {@link Model#glassThickness}. */
    Cloth glassThickness(float blocks);

    /** Sets density, stiffness, damping and drag from a preset ({@link Fabric#CLOTH} by default). */
    Cloth fabric(Fabric fabric);

    /** kg per square block (0.01 to 10). */
    Cloth density(float kgPerSquareBlock);

    /** How strongly the cloth keeps its edges' lengths (stretch) and its rest angles (bend), 0 to 1 each. */
    Cloth stiffness(float stretch, float bend);

    /** How quickly its motion dies down, 0 to 1. */
    Cloth damping(float damping);

    /** How much the air slows it (and how much wind moves it), 0 to 1. */
    Cloth drag(float drag);

    /** Gravity as a share of the world's (1 the default; 0 floats). */
    Cloth gravity(float scale);

    /** Wind in blocks a second, world axes, on top of the renderer's weather wind (see {@link #weatherWind}). Default none. */
    Cloth wind(float x, float y, float z);

    /** How much of the renderer's weather wind blows on it: 1 (the default) all, 0 none (indoors). */
    Cloth weatherWind(float scale);

    /** Free at a world place (blocks). Ends an attachment. */
    Cloth at(double x, double y, double z);

    /**
     * Turns the cloth's axes, in degrees: yaw about up (as Minecraft's yaw: 90 turns forward from south to west), then pitch about the left axis (positive tips
     * forward down, as Minecraft's pitch), then roll about the forward axis (positive raises the left side). Free: from the world's axes; attached: from those
     * of the attachment. Default 0, 0, 0.
     */
    Cloth rotation(float yaw, float pitch, float roll);

    /** Attached to an entity (Minecraft's entity id): its origin at the entity's position plus (dx, dy, dz) in the body's axes (see the class comment). */
    Cloth attachToEntity(int entityId, double dx, double dy, double dz);

    /** Attached to a model: its origin at the model's origin plus (dx, dy, dz) in the model's axes. Not shown while the model is not. */
    Cloth attachToModel(Model model, double dx, double dy, double dz);

    /** Adds a sphere collider (cloth axes, blocks). */
    Cloth sphere(float x, float y, float z, float radius);

    /** Adds a capsule collider between two points (cloth axes, blocks). */
    Cloth capsule(float x1, float y1, float z1, float x2, float y2, float z2, float radius);

    /** Removes the colliders. */
    Cloth clearColliders();

    /** Shown or hidden (the simulation pauses while hidden). Default shown. */
    Cloth visible(boolean visible);

    /** Casts a shadow (default true). */
    Cloth castShadow(boolean castShadow);

    /** Starts the simulation again from rest, where it is now: after the attachment jumped (a teleport, a respawn). Moves of more than 4 blocks in a frame do it by themselves. */
    Cloth reset();

    /** Removes the cloth. The key can make a new one. */
    void remove();
}
