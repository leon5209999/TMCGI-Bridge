package dev.leon.tmcgiue.core;

import dev.leon.tmcgiue.api.Mesh;
import dev.leon.tmcgiue.api.MeshV2;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntSupplier;
import java.util.function.IntUnaryOperator;

/**
 * Turns a translator's mesh into the renderer's shapes (version free; used by ModelStore and RigStore): one shape per texture (split past MAX_QUADS_PER_SHAPE), and
 * the lines in shapes of their own.
 *
 * <p>A line segment becomes a quad whose corners are its two ends, twice (a hair apart, so that it is not degenerate): the normal is the segment's direction and u
 * says the side (0 or 1), and the renderer's line master spreads the two sides apart facing the camera, to the line's width on screen.
 */
final class MeshShapes {
    /** At most this many quads in one shape (the CUBE frame counts them in 16 bits); a bigger texture group is split. */
    static final int MAX_QUADS_PER_SHAPE = 16384;

    /**
     * The shapes made, in parallel arrays: shape id, the renderer's texture id (-1 for none), a line shape, quad count, a group of quads without a texture
     * (Mesh.NO_TEXTURE, shown untextured).
     */
    record Built(int[] shapes, int[] textures, boolean[] lines, int[] quads, boolean[] untextured) {
    }

    private MeshShapes() {
    }

    /** A V2 mesh (centimetres, Unreal's axes) as one in blocks and Minecraft's axes. The corners keep their order: it is the same quad, seen the same way. */
    static Mesh fromV2(MeshV2 mesh) {
        if (mesh == null) {
            return null;
        }
        Mesh out = new Mesh();
        float[] c = new float[20];
        for (int quad = 0; quad < mesh.quadCount(); quad++) {
            for (int corner = 0; corner < 4; corner++) {
                c[corner * 5] = mesh.corner(quad, corner, 0) / 100.0f;
                c[corner * 5 + 1] = mesh.corner(quad, corner, 2) / 100.0f;
                c[corner * 5 + 2] = mesh.corner(quad, corner, 1) / 100.0f;
                c[corner * 5 + 3] = mesh.corner(quad, corner, 3);
                c[corner * 5 + 4] = mesh.corner(quad, corner, 4);
            }
            out.quad(mesh.texture(quad), c, mesh.cornerColor(quad, 0), mesh.cornerColor(quad, 1), mesh.cornerColor(quad, 2), mesh.cornerColor(quad, 3));
        }
        for (int line = 0; line < mesh.lineCount(); line++) {
            out.line(mesh.lineEnd(line, 0, 0) / 100.0f, mesh.lineEnd(line, 0, 2) / 100.0f, mesh.lineEnd(line, 0, 1) / 100.0f,
                mesh.lineEnd(line, 1, 0) / 100.0f, mesh.lineEnd(line, 1, 2) / 100.0f, mesh.lineEnd(line, 1, 1) / 100.0f,
                mesh.lineColor(line, 0), mesh.lineColor(line, 1));
        }
        return out;
    }

    /** resolve: a texture handle to the renderer's texture id (or -1). nextShape: a shape id to define again, or -1 for a new one. */
    static Built build(ModelStore.Host host, Mesh mesh, IntUnaryOperator resolve, IntSupplier nextShape) {
        Map<Integer, List<Integer>> groups = new LinkedHashMap<>();
        for (int quad = 0; quad < mesh.quadCount(); quad++) {
            groups.computeIfAbsent(mesh.texture(quad), k -> new ArrayList<>()).add(quad);
        }
        List<int[]> made = new ArrayList<>();
        boolean colored = mesh.hasCornerColors();
        for (Map.Entry<Integer, List<Integer>> group : groups.entrySet()) {
            int texture = group.getKey() == Mesh.NO_TEXTURE ? -1 : resolve.applyAsInt(group.getKey());
            int frames = texture >= 0 ? Math.max(1, host.frames(texture)) : 1;
            List<Integer> quads = group.getValue();
            for (int from = 0; from < quads.size(); from += MAX_QUADS_PER_SHAPE) {
                int to = Math.min(quads.size(), from + MAX_QUADS_PER_SHAPE);
                float[] data = new float[(to - from) * 23];
                int[] colors = colored ? new int[(to - from) * 4] : null;
                float cx = 0, cy = 0, cz = 0;
                int at = 0;
                for (int q = from; q < to; q++) {
                    int quad = quads.get(q);
                    float ax = mesh.corner(quad, 1, 0) - mesh.corner(quad, 0, 0), ay = mesh.corner(quad, 1, 1) - mesh.corner(quad, 0, 1), az = mesh.corner(quad, 1, 2) - mesh.corner(quad, 0, 2);
                    float bx = mesh.corner(quad, 2, 0) - mesh.corner(quad, 0, 0), by = mesh.corner(quad, 2, 1) - mesh.corner(quad, 0, 1), bz = mesh.corner(quad, 2, 2) - mesh.corner(quad, 0, 2);
                    float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx;
                    float length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                    if (length < 1.0e-12f) {
                        nx = 0;
                        ny = 1;
                        nz = 0;
                    } else {
                        nx /= length;
                        ny /= length;
                        nz /= length;
                    }
                    data[at++] = nx;
                    data[at++] = ny;
                    data[at++] = nz;
                    for (int corner = 0; corner < 4; corner++) {
                        float x = mesh.corner(quad, corner, 0), y = mesh.corner(quad, corner, 1), z = mesh.corner(quad, corner, 2);
                        data[at++] = x;
                        data[at++] = y;
                        data[at++] = z;
                        data[at++] = mesh.corner(quad, corner, 3);
                        data[at++] = mesh.corner(quad, corner, 4) / frames;
                        cx += x;
                        cy += y;
                        cz += z;
                        if (colors != null) {
                            colors[(q - from) * 4 + corner] = mesh.cornerColor(quad, corner);
                        }
                    }
                }
                float n = (to - from) * 4.0f;
                int shape = host.defineShape(nextShape.getAsInt(), to - from, data, colors, colors != null ? ModelStore.SHAPE_COLORS : 0, cx / n, cy / n, cz / n);
                made.add(new int[]{shape, texture, 0, to - from, group.getKey() == Mesh.NO_TEXTURE ? 1 : 0});
            }
        }
        for (int from = 0; from < mesh.lineCount(); from += MAX_QUADS_PER_SHAPE) {
            int to = Math.min(mesh.lineCount(), from + MAX_QUADS_PER_SHAPE);
            float[] data = new float[(to - from) * 23];
            int[] colors = new int[(to - from) * 4];
            float cx = 0, cy = 0, cz = 0;
            int at = 0;
            for (int line = from; line < to; line++) {
                float x0 = mesh.lineEnd(line, 0, 0), y0 = mesh.lineEnd(line, 0, 1), z0 = mesh.lineEnd(line, 0, 2);
                float x1 = mesh.lineEnd(line, 1, 0), y1 = mesh.lineEnd(line, 1, 1), z1 = mesh.lineEnd(line, 1, 2);
                float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
                float length = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (length < 1.0e-9f) {
                    dx = 0;
                    dy = 1;
                    dz = 0;
                } else {
                    dx /= length;
                    dy /= length;
                    dz /= length;
                }
                // A hair to the side (any direction across the segment), so that the quad has an area.
                float px = Math.abs(dy) < 0.9f ? -dz : 0.0f, py = Math.abs(dy) < 0.9f ? 0.0f : dz, pz = Math.abs(dy) < 0.9f ? dx : -dy;
                float pl = (float) Math.sqrt(px * px + py * py + pz * pz);
                float hair = 0.0005f / Math.max(pl, 1.0e-6f);
                px *= hair;
                py *= hair;
                pz *= hair;
                data[at++] = dx;
                data[at++] = dy;
                data[at++] = dz;
                float[][] corners = {
                    {x0 - px, y0 - py, z0 - pz, 0, 0}, {x0 + px, y0 + py, z0 + pz, 1, 0}, {x1 + px, y1 + py, z1 + pz, 1, 1}, {x1 - px, y1 - py, z1 - pz, 0, 1}};
                for (float[] corner : corners) {
                    System.arraycopy(corner, 0, data, at, 5);
                    at += 5;
                }
                cx += (x0 + x1) * 2.0f;
                cy += (y0 + y1) * 2.0f;
                cz += (z0 + z1) * 2.0f;
                int c0 = mesh.lineColor(line, 0), c1 = mesh.lineColor(line, 1);
                int base = (line - from) * 4;
                colors[base] = c0;
                colors[base + 1] = c0;
                colors[base + 2] = c1;
                colors[base + 3] = c1;
            }
            float n = (to - from) * 4.0f;
            int shape = host.defineShape(nextShape.getAsInt(), to - from, data, colors, ModelStore.SHAPE_COLORS | ModelStore.SHAPE_LINES, cx / n, cy / n, cz / n);
            made.add(new int[]{shape, -1, 1, to - from, 0});
        }
        int[] shapes = new int[made.size()];
        int[] textures = new int[made.size()];
        boolean[] lines = new boolean[made.size()];
        int[] quadCounts = new int[made.size()];
        boolean[] untextured = new boolean[made.size()];
        for (int i = 0; i < made.size(); i++) {
            shapes[i] = made.get(i)[0];
            textures[i] = made.get(i)[1];
            lines[i] = made.get(i)[2] != 0;
            quadCounts[i] = made.get(i)[3];
            untextured[i] = made.get(i)[4] != 0;
        }
        return new Built(shapes, textures, lines, quadCounts, untextured);
    }
}
