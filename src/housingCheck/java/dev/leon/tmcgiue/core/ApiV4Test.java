package dev.leon.tmcgiue.core;

import dev.leon.tmcgiue.api.AttachmentRuleV2;
import dev.leon.tmcgiue.api.AttachmentRulesV2;
import dev.leon.tmcgiue.api.Cloth;
import dev.leon.tmcgiue.api.ClothMeshV2;
import dev.leon.tmcgiue.api.Effect;
import dev.leon.tmcgiue.api.EffectV2;
import dev.leon.tmcgiue.api.Light;
import dev.leon.tmcgiue.api.LightV2;
import dev.leon.tmcgiue.api.Mesh;
import dev.leon.tmcgiue.api.MeshV2;
import dev.leon.tmcgiue.api.Model;
import dev.leon.tmcgiue.api.ModelV2;
import dev.leon.tmcgiue.api.RigInstanceV2;
import dev.leon.tmcgiue.api.RigV2;
import dev.leon.tmcgiue.api.RotatorV2;
import dev.leon.tmcgiue.api.ScreenBuffer;
import dev.leon.tmcgiue.api.SpaceV2;
import dev.leon.tmcgiue.api.TransformV2;
import dev.leon.tmcgiue.api.ViewV2;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** API v4: Unreal's rotators and transforms, the two handles of one object, and the attachments with Unreal's rules, as the renderer's frames have them. */
public final class ApiV4Test implements RigStore.Host {
    private record Part(int object, int flags, float[] matrix) {
    }

    /** One light of an API_LIGHTS frame. */
    private record Lamp(double x, double y, double z, Xf turned, float radius) {
        double[] forward() {
            return turned.rotate(1, 0, 0);
        }
    }

    private final List<Part> parts = new ArrayList<>();
    private final Map<Integer, double[]> entities = new HashMap<>();
    private int object;
    private int firstPerson = -1;

    public static void main(String[] args) {
        ApiV4Test test = new ApiV4Test();
        rotators();
        transforms();
        space();
        meshes();
        test.handles();
        test.attachments();
        test.rigs();
        test.rest();
        System.out.println("ApiV4Test passed");
    }

    private static void rotators() {
        vector(RotatorV2.of(0, 90, 0).forward(), 0, 1, 0, "yaw 90 looks along y");
        vector(RotatorV2.of(90, 0, 0).forward(), 0, 0, 1, "pitch 90 looks up");
        vector(RotatorV2.of(0, 0, 90).up(), 0, 1, 0, "roll 90 (clockwise seen from behind): up goes right, as FRotator");
        double[] q = RotatorV2.of(0, 90, 0).quaternion();
        check(near(q[0], 0) && near(q[1], 0) && near(q[2], Math.sqrt(0.5)) && near(q[3], Math.sqrt(0.5)), "yaw 90 as FQuat");
        Random random = new Random(4);
        for (int i = 0; i < 2000; i++) {
            RotatorV2 a = rotator(random), b = rotator(random);
            check(RotatorV2.fromMatrix(a.matrix()).equalsRotation(a), "matrix and back " + a);
            check(a.combine(a.inverse()).equalsRotation(RotatorV2.ZERO), "inverse " + a);
            double[] v = {random.nextGaussian(), random.nextGaussian(), random.nextGaussian()};
            double[] first = a.rotate(v[0], v[1], v[2]);
            vector(a.combine(b).rotate(v[0], v[1], v[2]), b.rotate(first[0], first[1], first[2]), "combine: this first, then the parent");
            vector(Xf.at(0, 0, 0, a).rotate(v[0], v[1], v[2]), first, "the quaternion turns as the rotator");
        }
    }

    private static void transforms() {
        Random random = new Random(5);
        for (int i = 0; i < 2000; i++) {
            TransformV2 parent = transform(random, 1), child = transform(random, 1);
            TransformV2 world = child.combine(parent);
            double[] p = {random.nextGaussian() * 100, random.nextGaussian() * 100, random.nextGaussian() * 100};
            TransformV2 back = world.relativeTo(parent);
            vector(back.transformPoint(p[0], p[1], p[2]), child.transformPoint(p[0], p[1], p[2]), "relativeTo undoes combine");
            // The core's form agrees with the API's, in blocks.
            Xf core = Xf.of(child).within(Xf.of(parent));
            double[] expected = world.transformPoint(p[0], p[1], p[2]);
            double[] got = core.point(p[0] / 100, p[1] / 100, p[2] / 100);
            vector(new double[] {got[0] * 100, got[1] * 100, got[2] * 100}, expected, "core and API combine alike");
            // Through a matrix of Minecraft's axes and back.
            Xf again = Xf.fromMatrix(core.toMatrix(3, 4, 5), 0, 3, 4, 5);
            double[] matrix = again.point(p[0] / 100, p[1] / 100, p[2] / 100);
            check(Math.abs(matrix[0] - got[0]) + Math.abs(matrix[1] - got[1]) + Math.abs(matrix[2] - got[2]) < 1e-3, "matrix and back");
            // A mirrored one, without shear (an even scale above it).
            Xf mirror = Xf.of(transform(random, -1)), above = Xf.of(TransformV2.of(1, 2, 3, rotator(random), 2, 2, 2));
            Xf relative = mirror.within(above).relativeTo(above);
            double[] m1 = relative.point(1, 2, 3), m2 = mirror.point(1, 2, 3);
            check(Math.abs(m1[0] - m2[0]) + Math.abs(m1[1] - m2[1]) + Math.abs(m1[2] - m2[2]) < 1e-6, "mirrored relativeTo");
        }
    }

    private static void space() {
        vector(SpaceV2.fromMinecraft(1, 2, 3), 100, 300, 200, "Minecraft to Unreal");
        vector(SpaceV2.toMinecraft(100, 300, 200), 1, 2, 3, "Unreal to Minecraft");
        vector(SpaceV2.rotatorFromMinecraft(0, 0).forward(), 0, 1, 0, "yaw 0 is south, +y");
        vector(SpaceV2.rotatorFromMinecraft(90, 0).forward(), -1, 0, 0, "yaw 90 is west, -x");
        vector(SpaceV2.rotatorFromMinecraft(0, 90).forward(), 0, 0, -1, "pitch 90 is down");
        int[] block = SpaceV2.blockAt(-1, 250, 6400);
        check(block[0] == -1 && block[1] == 64 && block[2] == 2, "block at");
    }

    private static void meshes() {
        Mesh mesh = MeshShapes.fromV2(new MeshV2().quad(Mesh.NO_TEXTURE, new float[] {100, 200, 300, 0, 0, 1, 2, 3, 0, 1, 4, 5, 6, 1, 1, 7, 8, 9, 1, 0}));
        check(mesh.quadCount() == 1 && mesh.corner(0, 0, 0) == 1 && mesh.corner(0, 0, 1) == 3 && mesh.corner(0, 0, 2) == 2, "V2 mesh: y and z change places, centimetres to blocks");
        check(mesh.corner(0, 3, 3) == 1 && mesh.corner(0, 3, 4) == 0, "corner order and uv stay");
    }

    /** One object, two handles: the last call counts whichever it came through. */
    private void handles() {
        Light old = LightStore.INSTANCE.light("v4", "lamp");
        LightV2 lamp = LightStore.INSTANCE.lightV2("v4", "lamp");
        check(lamp == LightStore.INSTANCE.lightV2("v4", "lamp") && old == LightStore.INSTANCE.light("v4", "lamp"), "the same key gives the same handles");
        near(light().forward(), 0, 0, -1, "a light shines down at first");
        old.at(0.1, 64.3, -7.7);
        Lamp at = light();
        check(at.x == 0.1 && at.y == 64.3 && at.z == -7.7, "the old handle's place is exact");
        lamp.at(100, 200, 300).rotation(RotatorV2.of(0, 90, 0)).radius(500);
        at = light();
        check(near(at.x, 1) && near(at.y, 3) && near(at.z, 2) && at.radius == 5, "V2 place and radius");
        near(at.forward(), 0, 1, 0, "V2 rotation");
        old.direction(1, 0, 0);
        near(light().forward(), 1, 0, 0, "the old direction after it");
        check(near(light().x, 1), "which keeps the place");
        old.remove();
        check(lights().isEmpty(), "removed through one handle: gone");

        // More than the old limit of one translator.
        for (int i = 0; i < 300; i++) {
            LightStore.INSTANCE.lightV2("v4", "many" + i).at(i * 100, 0, 0);
        }
        List<Lamp> many = lights();
        check(many.size() == 300 && LightStore.INSTANCE.shown("v4") == 300, "no limit of lights: " + many.size());
        check(many.get(0).x == 0 && many.get(299).x == 299, "the nearest first");
        for (int i = 0; i < 300; i++) {
            LightStore.INSTANCE.light("v4", "many" + i).remove();
        }
        lights();
    }

    private void attachments() {
        LightV2 lamp = LightStore.INSTANCE.lightV2("v4", "att");
        // To an entity that faces west (body yaw 90): one metre before it, half a metre to its right.
        entities.put(7, new double[] {10, 64, 20, 90});
        lamp.attachToEntity(7, AttachmentRulesV2.KEEP_RELATIVE, TransformV2.of(100, 50, 150));
        Lamp at = light();
        check(near(at.x, 9) && near(at.y, 65.5) && near(at.z, 19.5), "before and to the right of an entity facing west: " + at);
        near(at.forward(), -1, 0, 0, "it looks where the body does");
        // Relative moves while attached.
        lamp.at(0, 0, 0);
        check(near(light().x, 10), "at is relative while attached");
        entities.remove(7);
        check(lights().isEmpty(), "entity gone: not shown");
        entities.put(7, new double[] {10, 64, 20, 90});

        // To a model: its whole transform, scale too.
        ModelV2 base = ModelStore.INSTANCE.modelV2("v4", "base").transform(TransformV2.of(1000, 0, 0, RotatorV2.of(0, 90, 0), 2, 2, 2));
        lamp.attachToModel(base, AttachmentRulesV2.KEEP_RELATIVE, TransformV2.of(100, 0, 0));
        at = light();
        check(near(at.x, 10) && near(at.z, 2) && near(at.y, 0), "on a turned and scaled model: " + at);
        near(at.forward(), 0, 1, 0, "turned with it");

        // Keep the world transform; then the model moves, then let go.
        lamp.detach();
        lamp.transform(TransformV2.of(500, 600, 700, RotatorV2.of(10, 20, 30)));
        light();
        lamp.attachToModel(base, AttachmentRulesV2.KEEP_WORLD, TransformV2.IDENTITY);
        at = light();
        check(near(at.x, 5) && near(at.z, 6) && near(at.y, 7), "KEEP_WORLD stays where it was: " + at);
        near(at.forward(), RotatorV2.of(10, 20, 30).forward(), "and turned as it was");
        base.at(1000, 0, 100);
        nextFrame();
        at = light();
        check(near(at.x, 5) && near(at.z, 6) && near(at.y, 8), "then it follows: " + at);
        lamp.detach();
        at = light();
        check(near(at.x, 5) && near(at.y, 8), "detached where it is: " + at);
        base.at(0, 0, 0);
        nextFrame();
        check(near(light().x, 5), "and stays there");

        // Mixed rules: snap to the place, keep the turning of the world.
        lamp.rotation(RotatorV2.of(0, 0, 0));
        light();
        lamp.attachToModel(base, AttachmentRulesV2.of(AttachmentRuleV2.SNAP_TO_TARGET, AttachmentRuleV2.KEEP_WORLD, AttachmentRuleV2.SNAP_TO_TARGET), TransformV2.of(9, 9, 9));
        at = light();
        check(near(at.x, 0) && near(at.y, 0) && near(at.z, 0), "snapped to the model");
        near(at.forward(), 1, 0, 0, "its turning kept");
        base.visible(false);
        nextFrame();
        check(lights().isEmpty(), "hidden model: not shown");
        base.visible(true);

        // The old light on a V2 model, and its offset through the model's transform.
        nextFrame();
        Light old = LightStore.INSTANCE.light("v4", "att").attachToModel(ModelStore.INSTANCE.model("v4", "base"), 1, 0, 0);
        at = light();
        check(near(at.x, 0) && near(at.z, 2), "the old offset through the V2 transform: " + at);
        old.remove();
        lights();

        // Attached to each other: not shown, no endless loop.
        ModelV2 a = ModelStore.INSTANCE.modelV2("v4", "a").mesh(quad()), b = ModelStore.INSTANCE.modelV2("v4", "b").mesh(quad());
        a.attachToModel(b, null, null);
        b.attachToModel(a, null, null);
        nextFrame();
        check(parts.isEmpty(), "a cycle is not shown");
        // Many changes while no frame is drawn do not pile up.
        for (int i = 0; i < 5000; i++) {
            a.attachToEntity(7, AttachmentRulesV2.KEEP_WORLD, TransformV2.IDENTITY);
            a.detach();
            a.attachToEntity(7, AttachmentRulesV2.of(AttachmentRuleV2.KEEP_WORLD, AttachmentRuleV2.KEEP_RELATIVE, AttachmentRuleV2.KEEP_RELATIVE), TransformV2.IDENTITY);
        }
        a.attachToEntity(7, null, TransformV2.of(0, 0, 100));
        nextFrame();
        // b follows a, which follows the entity: both there.
        check(parts.size() == 2, "a chain is shown, " + parts.size());
        for (Part part : parts) {
            check(near(part.matrix[12], 10) && near(part.matrix[13], 65) && near(part.matrix[14], 20), "both at the entity's head");
        }
        firstPerson = 7;
        nextFrame();
        check(parts.size() == 2 && (parts.get(0).flags & 0x100) != 0 && (parts.get(1).flags & 0x100) != 0, "first person: only their shadows");
        firstPerson = -1;
        a.remove();
        nextFrame();
        check(parts.isEmpty(), "removed: what follows it is not shown");
        b.remove();
        base.remove();
    }

    private void rigs() {
        RigV2 rig = RigStore.INSTANCE.rigV2("v4", "rig");
        int root = rig.bone("root", -1), arm = rig.bone("arm", root);
        // The arm turns about a point 100 cm up; its socket is 100 cm along x and looks to +y.
        rig.pivot(arm, 0, 0, 100).mesh(arm, 0, quad()).socket("tip", arm, TransformV2.of(100, 0, 100, RotatorV2.of(0, 90, 0)));
        RigInstanceV2 walker = RigStore.INSTANCE.instanceV2("v4", "walker", rig).transform(TransformV2.of(1000, 2000, 300, RotatorV2.of(0, 90, 0)));
        LightV2 lamp = LightStore.INSTANCE.lightV2("v4", "tip").attachToRig(walker, "tip", AttachmentRulesV2.KEEP_RELATIVE, TransformV2.IDENTITY);
        nextFrame();
        Lamp at = light();
        // Yaw 90: the rig's x is the world's y.
        check(near(at.x, 10) && near(at.z, 21) && near(at.y, 4), "at the socket: " + at);
        near(at.forward(), -1, 0, 0, "turned with the instance and the socket");
        // The arm pitches up by 90 about its pivot: the socket, 100 along x from it, goes 100 up.
        walker.pose(arm, TransformV2.of(0, 0, 0, RotatorV2.of(90, 0, 0))).commit();
        nextFrame();
        at = light();
        check(near(at.x, 10) && near(at.z, 20) && near(at.y, 5), "with the bone's pose: " + at);
        near(at.forward(), -1, 0, 0, "the socket's side stays where the bone's side is");
        // The old light on the same socket has its place only.
        LightStore.INSTANCE.light("v4", "tip").direction(0, -1, 0);
        walker.hidden(arm, true).commit();
        nextFrame();
        check(lights().size() == 1, "a hidden bone still carries what is attached by the V2 rules");
        walker.hidden(arm, false).commit();

        // A model on the bone, a rig instance on the model, a light on that: all in the same frame.
        ModelV2 sword = ModelStore.INSTANCE.modelV2("v4", "sword").mesh(quad()).attachToRig(walker, "tip", null, TransformV2.of(0, 0, 50));
        RigInstanceV2 rider = RigStore.INSTANCE.instanceV2("v4", "rider", rig).attachToModel(sword, null, TransformV2.of(0, 0, 50));
        lamp.attachToRig(rider, "root", null, null);
        nextFrame();
        at = light();
        // The sword's up is the arm's up, which the pitch laid back along the rig's -x: the world's -y (Minecraft's -z).
        check(near(at.x, 10) && near(at.y, 5) && near(at.z, 19), "rig, model, rig, light in one frame: " + at);
        walker.at(1000, 2100, 300);
        nextFrame();
        check(near(light().z, 20), "all follow in the same frame");
        walker.visible(false);
        nextFrame();
        check(parts.isEmpty() && lights().isEmpty(), "the first one hidden: nothing of them is shown");
        lamp.remove();
        sword.remove();
        rider.remove();
        walker.remove();
        rig.remove();
        lights();
    }

    /** Cloth, effects and views. */
    private void rest() {
        entities.put(7, new double[] {10, 64, 20, 90});
        // The first handle decides where a cloth looks at first.
        ClothStore cloths = ClothStore.INSTANCE;
        cloths.clothV2("v4", "flag").mesh(ClothMeshV2.grid(100, 200, 2, 2, 0, 0, 1, 1)).transform(TransformV2.of(100, 200, 300, RotatorV2.ZERO, 2, 2, 2));
        ByteBuffer frame = frame(cloths.frame(0, 0, 0, this::entityPose, n -> 0, t -> true, 1), BridgeProtocol.CLOTH);
        check(frame.getShort() == 1, "one cloth");
        frame.position(frame.position() + 5);
        check(near(frame.getDouble(), 1) && near(frame.getDouble(), 3) && near(frame.getDouble(), 2), "cloth place");
        vector(quaternion(frame).rotate(1, 0, 0), 1, 0, 0, "a V2 cloth looks along x");
        frame.position(frame.position() + 16 + 4 + 1 + 4 + 4 + 24);
        check(frame.getShort() == 9, "vertices");
        float x = frame.getFloat(), y = frame.getFloat(), z = frame.getFloat();
        check(near(x, 0) && near(Math.abs(y), 1) && near(Math.abs(z), 0), "scaled by 2, in blocks: " + x + " " + y + " " + z);
        cloths.clothV2("v4", "flag").transform(TransformV2.of(100, 200, 300, RotatorV2.ZERO, 3, 3, 3));
        frame = frame(cloths.frame(0, 0, 0, this::entityPose, n -> 0, t -> true, 1), BridgeProtocol.CLOTH);
        check((frame.get(6) & ClothStore.FLAG_DEFINITION) != 0, "another scale: the definition again");
        frame = frame(cloths.frame(0, 0, 0, this::entityPose, n -> 0, t -> true, 1), BridgeProtocol.CLOTH);
        check((frame.get(6) & ClothStore.FLAG_DEFINITION) == 0, "the same scale: not again");
        Cloth old = cloths.cloth("v4", "flag").rotation(90, 0, 0);
        frame = frame(cloths.frame(0, 0, 0, this::entityPose, n -> 0, t -> true, 1), BridgeProtocol.CLOTH);
        frame.position(2 + 5 + 24);
        vector(quaternion(frame).rotate(1, 0, 0), -1, 0, 0, "the old rotation: yaw 90 is west");
        old.remove();

        // An effect: the emitters' values in blocks and Minecraft's axes.
        EffectV2 sparks = EffectStore.INSTANCE.effectV2("v4", "sparks").transform(TransformV2.of(100, 200, 300, RotatorV2.of(0, 90, 0), 1, 2, 3));
        sparks.emitter("e").acceleration(100, 200, 300).box(100, 200, 300);
        check(sparks.emitter("e") == sparks.emitter("e"), "one emitter handle");
        Effect same = EffectStore.INSTANCE.effect("v4", "sparks");
        check(same.emitter("e") != null, "the old handle has the emitter");
        frame = frame(EffectStore.INSTANCE.frame(0, 0, 0, this::entityPose, n -> 0, t -> true, 1), BridgeProtocol.EFFECTS);
        check(frame.getShort() == 1, "one effect");
        frame.position(frame.position() + 7);
        check(near(frame.getDouble(), 1) && near(frame.getDouble(), 3) && near(frame.getDouble(), 2), "effect place");
        vector(quaternion(frame).rotate(1, 0, 0), 0, 1, 0, "effect turning");
        check(frame.getFloat() == 1 && frame.getFloat() == 2 && frame.getFloat() == 3, "effect scale in Unreal's axes");
        frame.position(frame.position() + 1 + 4 + 3 + 4 + 2 + 12);
        int values = frame.getShort() * 4;
        float[] ops = new float[values];
        for (int i = 0; i < values; i++) {
            ops[i] = frame.getFloat();
        }
        for (int i = 0; i < values; i += 4 * (1 + (int) ops[i + 2])) {
            if (ops[i] == EffectStore.OP_ACCELERATION || ops[i] == EffectStore.OP_BOX) {
                check(ops[i + 4] == 1 && ops[i + 5] == 3 && ops[i + 6] == 2, "a vector in Minecraft's axes");
            }
        }
        sparks.remove();

        // A view on an entity: sent again only when the entity moves, paused while it is gone.
        ViewStore views = ViewStore.INSTANCE;
        ViewV2 view = views.viewV2("v4", "cam").attachToEntity(7, null, TransformV2.of(0, 0, 160)).rate(20);
        frame = frame(views.frame(this::entityPose, t -> true, 1), BridgeProtocol.VIEWS);
        check(frame.getShort() == 1, "one view");
        frame.position(frame.position() + 8);
        check(frame.getFloat() == 20, "rate");
        check(near(frame.getDouble(), 10) && near(frame.getDouble(), 65.6) && near(frame.getDouble(), 20), "at the entity's eyes");
        vector(quaternion(frame).rotate(1, 0, 0), -1, 0, 0, "looking where it faces");
        check(views.frame(this::entityPose, t -> true, 1) == null, "nothing moved: no frame");
        entities.put(7, new double[] {11, 64, 20, 90});
        check(views.frame(this::entityPose, t -> true, 1) != null, "it moved");
        entities.remove(7);
        frame = frame(views.frame(this::entityPose, t -> true, 1), BridgeProtocol.VIEWS);
        check(frame.getFloat(10) == 0, "gone: paused, not removed");
        check(views.frame(this::entityPose, t -> true, 1) == null, "once");
        // The old camera call looks as Minecraft's angles say.
        view.detach();
        views.view("v4", "cam").camera(1, 2, 3, 90, 0, 0);
        frame = frame(views.frame(this::entityPose, t -> true, 1), BridgeProtocol.VIEWS);
        frame.position(14);
        check(frame.getDouble() == 1 && frame.getDouble() == 2 && frame.getDouble() == 3, "the old camera's place");
        vector(quaternion(frame).rotate(1, 0, 0), -1, 0, 0, "yaw 90 is west");
        view.remove();
        check(views.screenBufferV2("v4", "depth", ScreenBuffer.Kind.DEPTH).far(6400).kind() == ScreenBuffer.Kind.DEPTH, "screen buffer");
        frame = frame(views.frame(this::entityPose, t -> true, 1), BridgeProtocol.VIEWS);
        check(frame.getFloat(frame.limit() - 9) == 64.0f, "far in blocks");
        views.screenBufferV2("v4", "depth", ScreenBuffer.Kind.DEPTH).remove();
    }

    private static MeshV2 quad() {
        return new MeshV2().quad(Mesh.NO_TEXTURE, new float[] {0, 0, 0, 0, 0, 100, 0, 0, 1, 0, 100, 0, 100, 1, 1, 0, 0, 100, 0, 1});
    }

    private void nextFrame() {
        parts.clear();
        ModelStore.INSTANCE.emit(this, this, 0, 0, 0, t -> true);
        RigStore.INSTANCE.emit(this, this, 0, 0, 0, t -> true);
        ModelStore.INSTANCE.emitAttached(this, 0, 0, 0, t -> true);
    }

    private Lamp light() {
        // Each look is a frame of its own.
        nextFrame();
        List<Lamp> lamps = lights();
        check(lamps.size() == 1, "one light, got " + lamps.size());
        return lamps.get(0);
    }

    private List<Lamp> lights() {
        byte[] bytes = LightStore.INSTANCE.frame(0, 0, 0, this::entityPose, t -> t.equals("v4"), 1);
        List<Lamp> lamps = new ArrayList<>();
        if (bytes == null) {
            return lamps;
        }
        ByteBuffer b = frame(bytes, BridgeProtocol.API_LIGHTS);
        int count = b.getShort() & 0xFFFF;
        for (int i = 0; i < count; i++) {
            b.position(b.position() + 6);
            double x = b.getDouble(), y = b.getDouble(), z = b.getDouble();
            Xf turned = quaternion(b);
            b.position(b.position() + 3 + 4);
            float radius = b.getFloat();
            b.position(b.position() + 5 * 4);
            lamps.add(new Lamp(x, y, z, turned, radius));
        }
        check(!b.hasRemaining(), "light records of " + bytes.length);
        return lamps;
    }

    private static Xf quaternion(ByteBuffer b) {
        return new Xf(0, 0, 0, b.getFloat(), b.getFloat(), b.getFloat(), b.getFloat(), 1, 1, 1);
    }

    private static ByteBuffer frame(byte[] bytes, int type) {
        check(bytes != null, "a frame of type " + type);
        ByteBuffer b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        check(b.getInt() == bytes.length - 4 && (b.get() & 0xFF) == type, "frame head");
        return b.slice().order(ByteOrder.LITTLE_ENDIAN);
    }

    private static RotatorV2 rotator(Random random) {
        return RotatorV2.of(random.nextDouble() * 170 - 85, random.nextDouble() * 360 - 180, random.nextDouble() * 360 - 180);
    }

    private static TransformV2 transform(Random random, int side) {
        double s = 0.5 + random.nextDouble() * 2;
        return TransformV2.of(random.nextGaussian() * 1000, random.nextGaussian() * 1000, random.nextGaussian() * 1000, rotator(random), s * side, 0.5 + random.nextDouble(), s);
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 1e-4;
    }

    private static void near(double[] v, double x, double y, double z, String what) {
        vector(v, x, y, z, what);
    }

    private static void near(double[] v, double[] w, String what) {
        vector(v, w[0], w[1], w[2], what);
    }

    private static void vector(double[] v, double[] w, String what) {
        vector(v, w[0], w[1], w[2], what);
    }

    private static void vector(double[] v, double x, double y, double z, String what) {
        double size = 1 + Math.abs(x) + Math.abs(y) + Math.abs(z);
        check(Math.abs(v[0] - x) + Math.abs(v[1] - y) + Math.abs(v[2] - z) < 1e-5 * size, what + ": " + v[0] + " " + v[1] + " " + v[2] + ", expected " + x + " " + y + " " + z);
    }

    private static void check(boolean ok, String what) {
        if (!ok) {
            throw new AssertionError(what);
        }
    }

    @Override
    public int texture(String name) {
        return -1;
    }

    @Override
    public int frames(int texture) {
        return 1;
    }

    @Override
    public int defineShape(int existing, int quads, float[] data, int[] colors, int shapeFlags, float cx, float cy, float cz) {
        return 1;
    }

    @Override
    public void beginObject(int id) {
        object = id;
    }

    @Override
    public void part(long source, int shape, int texture, int flags, int color, float[] matrix) {
        parts.add(new Part(object, flags, matrix.clone()));
    }

    @Override
    public void part(long source, int shape, int texture, int flags, int color, int overlay, float[] matrix) {
        part(source, shape, texture, flags, color, matrix);
    }

    @Override
    public double[] entityPosition(int entityId) {
        return entities.get(entityId);
    }

    @Override
    public double[] entityPose(int entityId) {
        return entities.get(entityId);
    }

    @Override
    public boolean firstPersonBody(int entityId) {
        return entityId == firstPerson;
    }
}
