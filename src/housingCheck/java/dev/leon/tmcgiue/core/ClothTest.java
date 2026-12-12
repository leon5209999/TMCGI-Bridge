package dev.leon.tmcgiue.core;

import dev.leon.tmcgiue.api.Cloth;
import dev.leon.tmcgiue.api.ClothMesh;
import dev.leon.tmcgiue.api.Material;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Cloth (API v3): the grid mesh, the CLOTH frame's layout, the axes of an attached cloth, and that a definition is sent only when needed. */
public final class ClothTest {
    public static void main(String[] args) {
        ClothMesh grid = ClothMesh.grid(1, 2, 2, 4, 0, 0, 1, 1).pinAbove(0);
        check(grid.vertexCount() == 15 && grid.triangleCount() == 16, "grid size");
        float[] vertices = grid.vertexData();
        check(vertices[0] == -0.5f && vertices[1] == 0 && vertices[5] == 0, "top left pinned");
        check(vertices[3 * 6 + 1] == -0.5f && vertices[3 * 6 + 5] == ClothMesh.FREE, "second row free");
        check(vertices[14 * 6 + 3] == 1 && vertices[14 * 6 + 4] == 1, "bottom right uv");
        int[] triangles = grid.triangleData();
        // The first triangle, top left, below it, right of it: counter-clockwise seen from +z.
        check(triangles[0] == 0 && triangles[1] == 3 && triangles[2] == 1, "winding");

        ClothStore store = ClothStore.INSTANCE;
        Cloth cape = store.cloth("fixture", "cape").mesh(grid).material(Material.GLASS).color(0x80FF0000).fabric(Cloth.Fabric.SILK)
            .attachToEntity(5, 0, 1.4, -0.2).capsule(0, 0, 0, 0, -1, 0, 0.3f);
        // Entity 5 at (10, 64, 20), body yaw 90 (facing west): its forward (cloth +z) is -x, its left (cloth +x) is +z.
        ByteBuffer frame = read(store.frame(0, 0, 0, id -> id == 5 ? new double[]{10, 64, 20, 90} : null, name -> 3, name -> true, 1));
        check(frame.getShort() == 1, "one cloth");
        frame.getInt();
        int flags = frame.get();
        check(flags == (ClothStore.FLAG_VISIBLE | ClothStore.FLAG_SHADOW | ClothStore.FLAG_DEFINITION), "shown with definition " + flags);
        double x = frame.getDouble(), y = frame.getDouble(), z = frame.getDouble();
        // The offset 0.2 back (-z of the body) is +x in the world.
        check(near(x, 10.2) && near(y, 65.4) && near(z, 20), "attached place " + x + " " + y + " " + z);
        Xf turned = new Xf(0, 0, 0, frame.getFloat(), frame.getFloat(), frame.getFloat(), frame.getFloat(), 1, 1, 1);
        // In the frame's axes (Unreal's): x forward, y right, z up; west is -x, north is -y.
        double[] forward = turned.rotate(1, 0, 0), right = turned.rotate(0, 1, 0), up = turned.rotate(0, 0, 1);
        check(near(forward[0], -1) && near(forward[1], 0), "forward is west");
        check(near(right[0], 0) && near(right[1], -1), "right is north");
        check(near(up[2], 1), "up");
        check(frame.getFloat() == 0 && frame.getFloat() == 0 && frame.getFloat() == 0 && frame.getFloat() == 1, "no wind of its own, all the weather's");
        check(frame.getInt() == -1, "no texture");
        check(frame.get() == ClothStore.MATERIAL_GLASS, "glass");
        check(frame.getInt() == 0x80FF0000, "colour");
        check(near(frame.getFloat(), 2.0 / 16), "glass thickness");
        check(frame.getFloat() == Cloth.Fabric.SILK.density, "silk density");
        frame.position(frame.position() + 5 * 4);
        check(frame.getShort() == 15, "vertex count");
        // The top left vertex (-0.5, 0, 0: x left): half a block to the right, which is +y.
        check(frame.getFloat() == 0 && frame.getFloat() == 0.5f && frame.getFloat() == 0, "vertex in the frame's axes");
        frame.position(frame.position() + 15 * 6 * 4 - 12);
        check(frame.getInt() == 16, "triangle count");
        frame.position(frame.position() + 16 * 3 * 2);
        check(frame.get() == 1, "one collider");
        check(frame.get() == ClothStore.COLLIDER_CAPSULE, "capsule");
        check(frame.getFloat() == 0 && frame.getFloat() == 0 && frame.getFloat() == 0 && frame.getFloat() == 0 && frame.getFloat() == 0 && frame.getFloat() == -1, "capsule down");
        check(frame.getFloat() == 0.3f, "capsule radius");
        check(!frame.hasRemaining(), "nothing after the cloth");

        ByteBuffer again = read(store.frame(0, 0, 0, id -> id == 5 ? new double[]{10, 64, 20, 90} : null, name -> 3, name -> true, 1));
        again.getShort();
        again.getInt();
        check(again.get() == (ClothStore.FLAG_VISIBLE | ClothStore.FLAG_SHADOW), "no definition when nothing changed");

        cape.reset().wind(1, 0, 0);
        ByteBuffer reset = read(store.frame(0, 0, 0, id -> id == 5 ? new double[]{10, 64, 20, 90} : null, name -> 3, name -> true, 1));
        reset.getShort();
        reset.getInt();
        check((reset.get() & ClothStore.FLAG_RESET) != 0, "reset sent once");
        reset.position(reset.position() + 24 + 16);
        check(reset.getFloat() == 1, "wind");

        ByteBuffer gone = read(store.frame(0, 0, 0, id -> null, name -> 3, name -> true, 1));
        check(gone.getShort() == 0, "entity gone: an empty frame");
        cape.remove();
        check(store.frame(0, 0, 0, id -> null, name -> 3, name -> true, 1) == null, "then nothing");
        System.out.println("ClothTest passed");
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 1e-5;
    }

    private static ByteBuffer read(byte[] frame) {
        check(frame != null, "a frame");
        ByteBuffer buffer = ByteBuffer.wrap(frame).order(ByteOrder.LITTLE_ENDIAN);
        buffer.getInt();
        check(buffer.get() == BridgeProtocol.CLOTH, "CLOTH frame");
        return buffer;
    }

    private static void check(boolean ok, String what) {
        if (!ok) {
            throw new AssertionError(what);
        }
    }
}
