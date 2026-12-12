package dev.leon.tmcgiue.core;

import dev.leon.tmcgiue.api.AttachmentRuleV2;
import dev.leon.tmcgiue.api.AttachmentRulesV2;
import dev.leon.tmcgiue.api.RotatorV2;
import dev.leon.tmcgiue.api.TransformV2;

import java.util.function.IntFunction;

/**
 * Where one object of a translator is: the one state behind its two handles (Light and LightV2, and so on). The old handle's calls come in Minecraft's axes and
 * blocks, the V2 handle's in Unreal's axes and centimetres; what was set last counts. Changed from any thread (the state is replaced whole), worked out on the render
 * thread once per frame (world).
 *
 * <p>An attachment made through the old handle keeps its own rules (its kind's legacy function: mostly the place only); one made through the V2 handle has the
 * attach point's whole transform, with this object's transform relative to it (Unreal's attachment).
 */
final class Spatial {
    /**
     * What it follows: an entity, a model or a bone; none of them: free. v2: by the V2 rules. dx, dy, dz: the old attachments' offset (blocks, Minecraft's axes);
     * offset: the old model on a rig's matrix.
     */
    record Binding(int entity, ModelStore.Housing housing, RigStore.Attach rig, boolean v2, double dx, double dy, double dz, float[] offset) {
        static final Binding FREE = new Binding(-1, null, null, false, 0, 0, 0, null);

        boolean free() {
            return entity == -1 && housing == null && rig == null;
        }

        static Binding entity(int id, double dx, double dy, double dz) {
            return id == -1 ? FREE : new Binding(id, null, null, false, dx, dy, dz, null);
        }

        static Binding model(ModelStore.Housing housing, double dx, double dy, double dz) {
            return new Binding(-1, housing, null, false, dx, dy, dz, null);
        }

        static Binding rig(RigStore.Attach rig, float[] offset) {
            return new Binding(-1, null, rig, false, 0, 0, 0, offset);
        }
    }

    /** Parts of a transform (State.keep). */
    private static final int LOCATION = 1, ROTATION = 2, SCALE = 4;

    /**
     * x, y, z: the place as given (blocks, Minecraft's axes: exact for the old handles). matrix: turning, scale and shift about it in Minecraft's axes (models and rig
     * instances; null for none), as it goes into their records. local: both together. before: while not null, the parts in keep are still to be worked out so that
     * they keep the world transform before has (AttachmentRuleV2.KEEP_WORLD, detach).
     */
    record State(double x, double y, double z, float[] matrix, Xf local, Binding binding, State before, int keep) {
        private State with(double x, double y, double z, float[] matrix, Xf local, int settled) {
            int left = keep & ~settled;
            return new State(x, y, z, matrix, local, binding, left == 0 ? null : before, left);
        }

        /** It has to be placed with this frame's attach points: attached by the V2 rules, or its place is still to be worked out. */
        boolean late() {
            return binding.v2 || before != null;
        }
    }

    /** The world transform of an object attached through its old handle, or null when what it follows is not there. */
    interface Legacy {
        Xf world(State state, IntFunction<double[]> entityPose);
    }

    /**
     * The old attachments of lights and effects: the place only, the turning is the object's own. The offset is the binding's, and with an entity also the object's
     * place when placeIsOffset (Light.attachToEntity).
     */
    static Legacy placeOnly(boolean placeIsOffset) {
        return (s, entityPose) -> {
            Binding b = s.binding;
            double[] at;
            if (b.rig != null) {
                at = RigStore.INSTANCE.point(b.rig);
            } else if (b.housing != null) {
                ModelStore.Place place = b.housing.place();
                at = place == null ? null : place.point(b.dx, b.dy, b.dz);
            } else {
                double[] pose = entityPose.apply(b.entity);
                at = pose == null ? null : placeIsOffset ? new double[] {s.x + pose[0], s.y + pose[1], s.z + pose[2]}
                    : new double[] {pose[0] + b.dx, pose[1] + b.dy, pose[2] + b.dz};
            }
            return at == null ? null : s.local.withLocation(at[0], at[2], at[1]);
        };
    }

    private final String name;
    private final Legacy legacy;
    volatile State state;
    // Render thread.
    private Xf last;
    private boolean resolving;
    private boolean warned;

    /** name: for the log ("light of translator x: key"). start: turning at first (a translator's first handle decides it, see the stores). */
    Spatial(String name, RotatorV2 start, Legacy legacy) {
        this.name = name;
        this.legacy = legacy;
        Xf local = start == RotatorV2.ZERO ? Xf.IDENTITY : Xf.at(0, 0, 0, start);
        this.state = new State(0, 0, 0, null, local, Binding.FREE, null, 0);
    }

    // The old handles.

    /** The place in blocks, Minecraft's axes (an entity attachment's offset, where the old handle has it so). */
    synchronized void at(double x, double y, double z) {
        State s = state;
        float[] m = s.matrix;
        Xf local = m == null ? s.local.withLocation(x, z, y) : s.local.withLocation(x + m[12], z + m[14], y + m[13]);
        state = s.with(x, y, z, m, local, LOCATION);
    }

    /** Model.transform and RigInstance.transform: a matrix about the place, in Minecraft's axes; null for none. */
    synchronized void matrix(float[] matrix) {
        State s = state;
        Xf local = matrix == null ? new Xf(s.x, s.z, s.y, 0, 0, 0, 1, 1, 1, 1) : Xf.fromMatrix(matrix, 0, s.x, s.y, s.z);
        state = s.with(s.x, s.y, s.z, matrix, local, LOCATION | ROTATION | SCALE);
    }

    /** Only its turning (a quaternion's, from the old handles' directions and angles); place and scale stay. */
    synchronized void turn(Xf rotation) {
        State s = state;
        Xf local = s.local.withRotation(rotation);
        state = s.with(s.x, s.y, s.z, s.matrix == null ? null : local.linear(), local, ROTATION);
    }

    /** An attachment by the old rules (or none): the place given last stays. */
    synchronized void bind(Binding binding) {
        State s = state;
        state = new State(s.x, s.y, s.z, s.matrix, s.local, binding, null, 0);
    }

    // The V2 handles. matrices: the kind has a matrix in its records (models, rig instances).

    private State set(State s, Xf local, boolean matrices, int settled) {
        return s.with(local.mcX(), local.mcY(), local.mcZ(), matrices ? local.linear() : null, local, settled);
    }

    synchronized void transform(TransformV2 transform, boolean matrices) {
        if (transform == null) {
            throw new IllegalArgumentException("TMCGI: a transform is needed (TransformV2.IDENTITY for none)");
        }
        state = set(state, Xf.of(transform), matrices, LOCATION | ROTATION | SCALE);
    }

    synchronized void location(double x, double y, double z, boolean matrices) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
            throw new IllegalArgumentException("TMCGI: a location needs finite values");
        }
        State s = state;
        state = set(s, s.local.withLocation(x / 100.0, y / 100.0, z / 100.0), matrices, LOCATION);
    }

    synchronized void rotation(RotatorV2 rotation, boolean matrices) {
        if (rotation == null) {
            throw new IllegalArgumentException("TMCGI: a rotation is needed (RotatorV2.ZERO for none)");
        }
        State s = state;
        state = set(s, s.local.withRotation(Xf.at(0, 0, 0, rotation)), matrices, ROTATION);
    }

    synchronized void attachToEntity(int entityId, AttachmentRulesV2 rules, TransformV2 relative, boolean matrices) {
        if (entityId == -1) {
            detach();
            return;
        }
        attach(new Binding(entityId, null, null, true, 0, 0, 0, null), rules, relative, matrices);
    }

    synchronized void attachToModel(ModelStore.Housing housing, AttachmentRulesV2 rules, TransformV2 relative, boolean matrices) {
        attach(new Binding(-1, housing, null, true, 0, 0, 0, null), rules, relative, matrices);
    }

    synchronized void attachToRig(RigStore.Attach rig, AttachmentRulesV2 rules, TransformV2 relative, boolean matrices) {
        attach(new Binding(-1, null, rig, true, 0, 0, 0, null), rules, relative, matrices);
    }

    private void attach(Binding binding, AttachmentRulesV2 rules, TransformV2 relative, boolean matrices) {
        AttachmentRulesV2 r = rules == null ? AttachmentRulesV2.KEEP_RELATIVE : rules;
        Xf given = relative == null ? Xf.IDENTITY : Xf.of(relative);
        Xf local = new Xf(0, 0, 0, 0, 0, 0, 1, 1, 1, 1);
        int keep = 0;
        // KEEP_RELATIVE takes what was given, SNAP_TO_TARGET none; KEEP_WORLD is worked out with the next frame (until then, and if that cannot be done, as given).
        if (r.location() != AttachmentRuleV2.SNAP_TO_TARGET) {
            local = local.withLocation(given.x(), given.y(), given.z());
            keep |= r.location() == AttachmentRuleV2.KEEP_WORLD ? LOCATION : 0;
        }
        if (r.rotation() != AttachmentRuleV2.SNAP_TO_TARGET) {
            local = local.withRotation(given);
            keep |= r.rotation() == AttachmentRuleV2.KEEP_WORLD ? ROTATION : 0;
        }
        if (r.scale() != AttachmentRuleV2.SNAP_TO_TARGET) {
            local = local.withScale(given);
            keep |= r.scale() == AttachmentRuleV2.KEEP_WORLD ? SCALE : 0;
        }
        state = new State(local.mcX(), local.mcY(), local.mcZ(), matrices ? local.linear() : null, local, binding, keep == 0 ? null : origin(state), keep);
    }

    /** What to take a kept world transform from: a state that only keeps another's is left out, and a long row of them (no frame was drawn meanwhile) is cut. */
    private static State origin(State s) {
        if (s.before != null && s.keep == (LOCATION | ROTATION | SCALE)) {
            return s.before;
        }
        int depth = 0;
        for (State b = s.before; b != null; b = b.before) {
            depth++;
        }
        return depth < 8 ? s : new State(s.x, s.y, s.z, s.matrix, s.local, s.binding, null, 0);
    }

    /** Free again, where it is in the world (worked out with the next frame). */
    synchronized void detach() {
        State s = state;
        if (!s.binding.free()) {
            state = new State(s.x, s.y, s.z, s.matrix, s.local, Binding.FREE, origin(s), LOCATION | ROTATION | SCALE);
        }
    }

    // Render thread.

    /**
     * Its world transform in this frame, or null while what it follows is not shown. entityPose: an entity's interpolated x, y, z (Minecraft's) and body yaw by its
     * id, or null when it is not there.
     */
    Xf world(IntFunction<double[]> entityPose, boolean matrices) {
        if (resolving) {
            if (!warned) {
                warned = true;
                Log.LOGGER.warn("[TMCGI API] event=attachment_cycle object=\"{}\" (it is attached to itself through others: not shown)", name);
            }
            return null;
        }
        resolving = true;
        try {
            Xf world = world(state, entityPose, matrices, true);
            if (world != null) {
                last = world;
            }
            return world;
        } finally {
            resolving = false;
        }
    }

    private Xf world(State s, IntFunction<double[]> entityPose, boolean matrices, boolean current) {
        Xf parent = s.binding.free() ? Xf.IDENTITY : s.binding.v2 ? parent(s.binding, entityPose) : null;
        if (s.before != null) {
            Xf was = world(s.before, entityPose, matrices, false);
            if (was == null) {
                was = last;
            }
            if (parent == null) {
                // The new attach point is not there yet: what is to be kept is the transform of now, not of when it appears.
                if (current && was != null) {
                    Xf fixed = was;
                    settle(s, new State(s.x, s.y, s.z, s.matrix, s.local, s.binding,
                        new State(fixed.mcX(), fixed.mcY(), fixed.mcZ(), null, fixed, Binding.FREE, null, 0), s.keep));
                }
                return null;
            }
            Xf local = s.local;
            if (was != null) {
                Xf relative = was.relativeTo(parent);
                if ((s.keep & LOCATION) != 0) {
                    local = local.withLocation(relative.x(), relative.y(), relative.z());
                }
                if ((s.keep & ROTATION) != 0) {
                    local = local.withRotation(relative);
                }
                if ((s.keep & SCALE) != 0) {
                    local = local.withScale(relative);
                }
            }
            if (current) {
                settle(s, new State(local.mcX(), local.mcY(), local.mcZ(), matrices ? local.linear() : null, local, s.binding, null, 0));
            }
            return s.binding.free() ? local : local.within(parent);
        }
        if (s.binding.free()) {
            return s.local;
        }
        if (!s.binding.v2) {
            return legacy.world(s, entityPose);
        }
        return parent == null ? null : s.local.within(parent);
    }

    private synchronized void settle(State from, State to) {
        // Changed meanwhile: worked out again with the next frame.
        if (state == from) {
            state = to;
        }
    }

    private static Xf parent(Binding binding, IntFunction<double[]> entityPose) {
        if (binding.rig != null) {
            return RigStore.INSTANCE.bone(binding.rig);
        }
        if (binding.housing != null) {
            return binding.housing.removed || !binding.housing.visible ? null : binding.housing.world();
        }
        double[] pose = entityPose.apply(binding.entity);
        return pose == null ? null : Xf.body(pose);
    }

    /** What it follows is the camera's own entity in first person, by however many steps: it casts only its shadow. After world. */
    boolean shadowOnly() {
        Binding binding = state.binding;
        if (binding.rig != null) {
            return RigStore.INSTANCE.shadowOnly(binding.rig);
        }
        if (binding.housing != null) {
            return binding.v2 && binding.housing.spatial.shadowOnly();
        }
        return binding.entity != -1 && RigStore.INSTANCE.firstPersonBody(binding.entity);
    }
}
