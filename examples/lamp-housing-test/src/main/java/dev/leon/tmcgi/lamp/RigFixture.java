package dev.leon.tmcgi.lamp;

import dev.leon.tmcgiue.api.Light;
import dev.leon.tmcgiue.api.Mesh;
import dev.leon.tmcgiue.api.Model;
import dev.leon.tmcgiue.api.Rig;
import dev.leon.tmcgiue.api.RigInstance;
import dev.leon.tmcgiue.api.Translator;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/**
 * /tmcgitest rig: a small animated rig of the translator's own, to test what GeckoLib does not use. A base, an arm that swings about its foot and a head that
 * turns; a point light on the head's "lamp" socket (Light.attachToRig) and a stick held at its "hand" socket (Model.attachToRig). Both must move with the pose
 * in the same frame, go off with the instance (hide) and with a hidden bone (head).
 */
final class RigFixture {
    private final Translator api;
    private Rig rig;
    private RigInstance instance;
    private Light lamp;
    private Model stick;
    private int arm, head;
    private float time;
    private boolean headHidden;

    RigFixture(Translator api) {
        this.api = api;
    }

    String action(Minecraft mc, String action) {
        switch (action) {
            case "show" -> {
                remove();
                rig = api.rig("fixture/arm");
                int base = rig.bone("base", -1);
                arm = rig.bone("arm", base);
                head = rig.bone("head", arm);
                rig.mesh(base, 0, box(-0.4f, 0, -0.4f, 0.4f, 0.3f, 0.4f));
                rig.mesh(arm, 0, box(-0.1f, 0.3f, -0.1f, 0.1f, 1.8f, 0.1f)).pivot(arm, 0, 0.3f, 0);
                rig.mesh(head, 0, box(-0.25f, 1.8f, -0.25f, 0.25f, 2.2f, 0.25f)).pivot(head, 0, 1.8f, 0);
                rig.socket("lamp", head, 0, 2.45f, 0).socket("hand", head, 0.25f, 2.0f, 0);
                Vec3 look = mc.player.getLookAngle();
                Vec3 at = mc.player.position().add(look.x * 4, 0, look.z * 4);
                instance = api.rigInstance("fixture/arm", rig).at(Math.floor(at.x) + 0.5, Math.floor(at.y), Math.floor(at.z) + 0.5).color(0xFFB0B0B8);
                lamp = api.light("fixture/rig-lamp").kind(Light.Kind.POINT).color(0xFFAA55).radius(8).shadows(true).attachToRig(instance, "lamp", 0, 0, 0);
                stick = api.model("fixture/rig-stick").mesh(box(0, -0.05f, -0.05f, 0.9f, 0.05f, 0.05f)).color(0xFF8B5A2B).attachToRig(instance, "hand", null);
                headHidden = false;
                return "Test rig placed 4 blocks ahead: arms swing, head turns; a light above the head and a stick on its side. Both should follow.";
            }
            case "hide" -> {
                if (instance == null) return "Run /tmcgitest rig show first.";
                instance.visible(false);
                return "Rig hidden: the light and the stick should vanish with it.";
            }
            case "unhide" -> {
                if (instance == null) return "Run /tmcgitest rig show first.";
                instance.visible(true);
                return "Rig shown: the light and the stick should come back.";
            }
            case "headoff" -> {
                if (instance == null) return "Run /tmcgitest rig show first.";
                headHidden = !headHidden;
                return headHidden ? "Head hidden: the stick should vanish and the light go out." : "Head restored: the stick and the light should come back.";
            }
            default -> {
                remove();
                return "Test rig, light and stick removed.";
            }
        }
    }

    /** Client tick: the pose (a swing of the arm about z, a turn of the head about y). */
    void tick() {
        if (instance == null) return;
        time += 0.05f;
        instance.pose(arm, 0, 0, 0, 0, 0, (float) Math.sin(time) * 0.6f, 1, 1, 1)
            .pose(head, 0, 0, 0, 0, time * 1.5f, 0, 1, 1, 1)
            .hidden(head, headHidden)
            .commit();
    }

    void remove() {
        if (stick != null) stick.remove();
        if (lamp != null) lamp.remove();
        if (instance != null) instance.remove();
        if (rig != null) rig.remove();
        stick = null;
        lamp = null;
        instance = null;
        rig = null;
    }

    /** An untextured box with outward faces (x0..x1, y0..y1, z0..z1, blocks). */
    private static Mesh box(float x0, float y0, float z0, float x1, float y1, float z1) {
        Mesh mesh = new Mesh();
        int[][] faces = {{0, 4, 6, 2}, {1, 3, 7, 5}, {0, 1, 5, 4}, {2, 6, 7, 3}, {0, 2, 3, 1}, {4, 5, 7, 6}};
        for (int[] face : faces) {
            float[] v = new float[20];
            for (int i = 0; i < 4; i++) {
                int c = face[i];
                v[i * 5] = (c & 1) == 0 ? x0 : x1;
                v[i * 5 + 1] = ((c >> 1) & 1) == 0 ? y0 : y1;
                v[i * 5 + 2] = ((c >> 2) & 1) == 0 ? z0 : z1;
                v[i * 5 + 3] = i == 1 || i == 2 ? 1 : 0;
                v[i * 5 + 4] = i >= 2 ? 1 : 0;
            }
            mesh.quad(Mesh.NO_TEXTURE, v);
        }
        return mesh;
    }
}
