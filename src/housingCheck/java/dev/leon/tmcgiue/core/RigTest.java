package dev.leon.tmcgiue.core;

import dev.leon.tmcgiue.api.Light;
import dev.leon.tmcgiue.api.Model;
import dev.leon.tmcgiue.api.Mesh;
import dev.leon.tmcgiue.api.Rig;
import dev.leon.tmcgiue.api.RigInstance;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Standalone core regression check of rigs: the matrix chain, poses and commits, hiding, entity anchors, overlay, texture override, lights on bones. */
public final class RigTest implements RigStore.Host {
    private record Part(int object, long source, int shape, int texture, int flags, int overlay, float[] matrix) {
    }

    private final List<Part> parts = new ArrayList<>();
    private final Map<Integer, double[]> entities = new HashMap<>();
    private int object;
    private int nextShape;
    private int defined;
    private int firstPersonEntity = -1;
    private final Object capture = new Object();

    public static void main(String[] args) {
        new RigTest().run();
    }

    private void run() {
        Mesh quad = new Mesh().quad(Mesh.NO_TEXTURE, new float[]{0, 0, 0, 0, 0, 1, 0, 0, 1, 0, 1, 1, 0, 1, 1, 0, 1, 0, 0, 1});
        Mesh textured = new Mesh().quad(ModelStore.INSTANCE.texture("fixture:textures/body.png"), new float[]{0, 0, 0, 0, 0, 1, 0, 0, 1, 0, 1, 1, 0, 1, 1, 0, 1, 0, 0, 1});
        Rig rig = RigStore.INSTANCE.rig("fixture", "walker");
        int root = rig.bone("root", -1);
        int arm = rig.bone("arm", root);
        int hand = rig.bone("hand", arm);
        check(root == 0 && arm == 1 && hand == 2 && rig.bone("arm", -1) == 1, "bone indices");
        rig.mesh(root, 0, textured).mesh(arm, 0, quad).mesh(hand, 0, quad).mesh(hand, 1, quad).layer(1, null, true);
        rig.pivot(arm, 0, 1, 0).socket("tip", hand, 0, 0.5f, 0);
        try {
            rig.bone("bad", 7);
            throw new AssertionError("a missing parent was accepted");
        } catch (IllegalArgumentException expected) {
        }

        RigInstance walker = RigStore.INSTANCE.instance("fixture", "a", rig).at(10, 20, 30);
        emit();
        check(parts.size() == 4, "rest: root, arm, hand, hand glow; got " + parts.size());
        check(defined == 4, "four shapes defined once");
        translation(part(root, 0), 10, 20, 30);
        translation(part(hand, 0), 10, 20, 30);
        check((part(hand, 1).flags & 2) != 0 && (part(hand, 0).flags & 2) == 0, "layer 1 is emissive, layer 0 is not");
        check(part(root, 0).texture == 77, "the mesh's own texture");

        // Poses are not shown before commit; the chain multiplies parents into children.
        walker.pose(root, translate(1, 0, 0)).pose(arm, 0, 0, 0, 0, 0, (float) (Math.PI / 2), 1, 1, 1);
        emit();
        translation(part(arm, 0), 10, 20, 30);
        walker.commit();
        emit();
        check(defined == 4, "no shape defined again for a new pose");
        translation(part(root, 0), 11, 20, 30);
        // Arm turned 90° about z around its pivot (0, 1, 0): the origin goes to (1, 1, 0) relative to the pivot... T(p)·Rz·T(-p)·(0,0,0) = (1, 1, 0).
        translation(part(arm, 0), 12, 21, 30);
        float[] armMatrix = part(arm, 0).matrix;
        close(armMatrix[0], 0);
        close(armMatrix[1], 1);
        // The hand has no pose of its own: it follows the arm.
        translation(part(hand, 0), 12, 21, 30);

        // Model space pose: the parents are not applied.
        walker.poseModel(hand, translate(0, 5, 0)).commit();
        emit();
        translation(part(hand, 0), 10, 25, 30);

        // Hiding: a bone's own meshes, or its children; part keys stay the same.
        long handSource = part(hand, 0).source;
        walker.hidden(arm, true).commit();
        emit();
        check(find(arm, 0) == null && find(hand, 0) != null, "hidden hides the bone only");
        check(part(hand, 0).source == handSource, "a hidden bone does not move the others' keys");
        walker.hidden(arm, false).childrenHidden(root, true).commit();
        emit();
        check(find(root, 0) != null && find(arm, 0) == null && find(hand, 0) == null, "children hidden hides all below");
        walker.childrenHidden(root, false).commit();

        // Overlay, colour, texture override, transform of the rig's space.
        walker.overlay(1.0f, true).texture(0, ModelStore.INSTANCE.texture("fixture:textures/red.png")).transform(translate(0, 0, 100));
        emit();
        check(part(root, 0).overlay == (15 | (3 << 16)), "overlay packed as Minecraft's");
        check(part(root, 0).texture == 78, "texture override");
        translation(part(root, 0), 11, 20, 130);
        walker.overlay(0, false).texture(0, -1).transform(null);

        // Following an entity: off while it is not shown, at its position plus the offset, shadow only in first person.
        walker.attachToEntity(42).at(0, 1, 0);
        emit();
        check(parts.isEmpty(), "entity not shown: nothing");
        entities.put(42, new double[]{100, 200, 300});
        emit();
        translation(part(root, 0), 101, 201, 300);
        firstPersonEntity = 42;
        emit();
        check((part(arm, 0).flags & 0x100) != 0, "first person body: shadow only");
        firstPersonEntity = -1;

        // A light on a socket: it follows the bone; its bone casts no shadow unless asked.
        Light lamp = LightStore.INSTANCE.light("fixture", "lamp").attachToRig(walker, "tip", 0, 0, 0);
        emit();
        double[] tip = lightPosition();
        // Hand at model (0, 5, 0) relative to the entity anchor (100, 201, 300); tip is (0, 0.5, 0) on it.
        check(Math.abs(tip[0] - 100) < 1e-4 && Math.abs(tip[1] - 206.5) < 1e-4 && Math.abs(tip[2] - 300) < 1e-4, "light at the socket: " + tip[0] + " " + tip[1] + " " + tip[2]);
        check((part(hand, 0).flags & 0x200) != 0 && (part(arm, 0).flags & 0x200) == 0, "the lit bone casts no shadow, the others do");
        walker.castShadow(true);
        emit();
        check((part(hand, 0).flags & 0x200) == 0, "explicit shadow wins");
        walker.visible(false);
        emit();
        check(lightFrameCount() == 0, "hidden instance: its light is off");
        walker.visible(true);
        try {
            lamp.attachToRig(walker, "nothing", 0, 0, 0);
            throw new AssertionError("a missing socket was accepted");
        } catch (IllegalArgumentException expected) {
        }
        try {
            Rig other = RigStore.INSTANCE.rig("other", "r");
            other.bone("b", -1);
            lamp.attachToRig(RigStore.INSTANCE.instance("other", "x", other), "b", 0, 0, 0);
            throw new AssertionError("a foreign instance was accepted");
        } catch (IllegalArgumentException expected) {
        }
        try {
            RigStore.INSTANCE.instance("fixture", "y", RigStore.INSTANCE.rig("other", "r"));
            throw new AssertionError("a foreign rig was accepted");
        } catch (IllegalArgumentException expected) {
        }

        // A model on the socket: placed with the bone's pose in the same frame, lights on it follow, a hidden bone hides it, shadow only in first person.
        lamp.visible(false);
        Model sword = ModelStore.INSTANCE.model("fixture", "sword").mesh(quad).attachToRig(walker, "tip", translate(1, 0, 0));
        Light lantern = LightStore.INSTANCE.light("fixture", "lantern").attachToModel(sword, 0, 0, 0);
        emitAll();
        int rigObject = part(root, 0).object;
        float[] h = part(hand, 0).matrix;
        Part blade = modelPart(rigObject);
        check(blade != null, "the attached model is shown");
        // The socket (100, 206.5, 300) moved one block along the hand's x axis.
        translation(blade, 100 + h[0], 206.5 + h[1], 300 + h[2]);
        double[] lit = lightPosition();
        check(Math.abs(lit[0] - blade.matrix[12]) < 1e-4 && Math.abs(lit[1] - blade.matrix[13]) < 1e-4 && Math.abs(lit[2] - blade.matrix[14]) < 1e-4,
            "a light on the attached model follows it");
        walker.hidden(hand, true).commit();
        emitAll();
        check(modelPart(rigObject) == null && lightFrameCount() == 0, "hidden bone: its model and the model's light are off");
        walker.hidden(hand, false).commit();
        // A lamp housing casts no shadow, so in first person it would draw nothing: without its light the model casts one.
        lantern.remove();
        firstPersonEntity = 42;
        emitAll();
        check(modelPart(rigObject) != null && (modelPart(rigObject).flags & 0x100) != 0, "first person: the attached model casts only its shadow");
        firstPersonEntity = -1;
        sword.attachToRig(null, null, null).at(5, 5, 5);
        emitAll();
        translation(modelPart(rigObject), 5, 5, 5);
        try {
            sword.attachToRig(walker, "nothing", null);
            throw new AssertionError("a missing socket was accepted for a model");
        } catch (IllegalArgumentException expected) {
        }
        sword.remove();
        emitAll();
        lamp.visible(true);

        // Inactive translator, removed rig.
        parts.clear();
        RigStore.INSTANCE.emit(this, capture, 0, 0, 0, t -> false);
        check(parts.isEmpty(), "inactive translator: nothing");
        rig.remove();
        emit();
        check(parts.isEmpty(), "removed rig: its instances are gone");
        check(RigStore.INSTANCE.stats("fixture").instances() == 0, "instance count back to 0");
        System.out.println("RigTest passed");
    }

    /** The models, the rig instances, then the models on them, as EntityCapture does. */
    private void emitAll() {
        parts.clear();
        ModelStore.INSTANCE.emit(this, capture, 0, 0, 0, t -> true);
        RigStore.INSTANCE.emit(this, capture, 0, 0, 0, t -> true);
        ModelStore.INSTANCE.emitAttached(this, 0, 0, 0, t -> true);
    }

    private Part modelPart(int rigObject) {
        for (Part part : parts) {
            if (part.object != rigObject) {
                return part;
            }
        }
        return null;
    }

    private void emit() {
        parts.clear();
        RigStore.INSTANCE.emit(this, capture, 0, 0, 0, t -> true);
    }

    private Part find(int bone, int layer) {
        for (Part part : parts) {
            if (part.source >>> 24 == bone && ((part.source >>> 20) & 0xF) == layer) {
                return part;
            }
        }
        return null;
    }

    private Part part(int bone, int layer) {
        Part part = find(bone, layer);
        check(part != null, "no part of bone " + bone + " layer " + layer);
        return part;
    }

    private static void translation(Part part, double x, double y, double z) {
        float[] m = part.matrix;
        check(Math.abs(m[12] - x) < 1e-4 && Math.abs(m[13] - y) < 1e-4 && Math.abs(m[14] - z) < 1e-4,
            "translation " + m[12] + " " + m[13] + " " + m[14] + ", expected " + x + " " + y + " " + z);
    }

    private static void close(float value, float expected) {
        check(Math.abs(value - expected) < 1e-5, "matrix element " + value + ", expected " + expected);
    }

    private static float[] translate(float x, float y, float z) {
        return new float[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, x, y, z, 1};
    }

    private ByteBuffer lights() {
        byte[] bytes = LightStore.INSTANCE.frame(0, 0, 0, id -> null, t -> true, 1);
        return bytes == null ? null : ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
    }

    private int lightFrameCount() {
        ByteBuffer b = lights();
        if (b == null) {
            return 0;
        }
        b.position(5);
        return b.getShort();
    }

    private double[] lightPosition() {
        ByteBuffer b = lights();
        check(b != null, "no lights frame");
        b.position(5);
        check(b.getShort() == 1, "one light");
        b.position(b.position() + 6);
        return new double[]{b.getDouble(), b.getDouble(), b.getDouble()};
    }

    private static void check(boolean ok, String message) {
        if (!ok) {
            throw new AssertionError(message);
        }
    }

    @Override
    public int texture(String name) {
        return name.endsWith("body.png") ? 77 : name.endsWith("red.png") ? 78 : -1;
    }

    @Override
    public int frames(int texture) {
        return 1;
    }

    @Override
    public int defineShape(int existing, int quads, float[] data, int[] colors, int shapeFlags, float cx, float cy, float cz) {
        defined++;
        return existing >= 0 ? existing : nextShape++;
    }

    @Override
    public void beginObject(int id) {
        object = id;
    }

    @Override
    public void part(long source, int shape, int texture, int flags, int color, float[] matrix) {
        part(source, shape, texture, flags, color, RigStore.NO_OVERLAY, matrix);
    }

    @Override
    public void part(long source, int shape, int texture, int flags, int color, int overlay, float[] matrix) {
        parts.add(new Part(object, source, shape, texture, flags, overlay, matrix.clone()));
    }

    @Override
    public double[] entityPosition(int entityId) {
        return entities.get(entityId);
    }

    @Override
    public double[] entityPose(int entityId) {
        double[] at = entities.get(entityId);
        return at == null ? null : new double[]{at[0], at[1], at[2], at.length > 3 ? at[3] : 0};
    }

    @Override
    public boolean firstPersonBody(int entityId) {
        return entityId == firstPersonEntity;
    }
}
