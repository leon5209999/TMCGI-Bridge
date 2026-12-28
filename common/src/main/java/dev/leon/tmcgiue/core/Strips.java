package dev.leon.tmcgiue.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What Minecraft draws as a strip or as lines, as meshes the renderer has a form for: a leash (a triangle strip of vertex pairs, each step in one of two shades) as
 * quads, one mesh per shade, as the renderer gives a mesh one colour; and a fishing line as line segments, whose width the renderer keeps on screen.
 */
public final class Strips {
    /** Minecraft's leash: 24 steps, 0.05 blocks wide, two bands that cross. */
    private static final int LEASH_STEPS = 24;
    private static final float LEASH_WIDTH = 0.05f;

    private Strips() {
    }

    /**
     * The vertices of a leash as Minecraft 26.x makes them (1.20.1 and 1.21.1 hand them out themselves), a strip for ribbon: from the leashed entity (the origin of
     * pose, column major 4 x 4) to its holder at (dx, dy, dz). slack: it hangs down.
     */
    public static NeutralMesh leash(float[] pose, float dx, float dy, float dz, boolean slack) {
        MeshBuilder builder = new MeshBuilder(4 * (LEASH_STEPS + 1));
        builder.beginVertices();
        float flat = (float) Math.sqrt(dx * dx + dz * dz);
        float across = flat < 1.0e-6f ? 0.0f : LEASH_WIDTH / 2.0f / flat;
        float sideX = dz * across;
        float sideZ = dx * across;
        for (int i = 0; i <= LEASH_STEPS; i++) {
            leashPair(builder, pose, dx, dy, dz, LEASH_WIDTH, sideX, sideZ, i, false, slack);
        }
        for (int i = LEASH_STEPS; i >= 0; i--) {
            leashPair(builder, pose, dx, dy, dz, 0.0f, sideX, sideZ, i, true, slack);
        }
        return builder.build();
    }

    private static void leashPair(MeshBuilder builder, float[] pose, float dx, float dy, float dz, float lift, float sideX, float sideZ, int step, boolean back, boolean slack) {
        float t = step / (float) LEASH_STEPS;
        float shade = step % 2 == (back ? 1 : 0) ? 0.7f : 1.0f;
        int color = 0xFF000000 | Math.round(0.5f * shade * 255.0f) << 16 | Math.round(0.4f * shade * 255.0f) << 8 | Math.round(0.3f * shade * 255.0f);
        float x = dx * t;
        float y = !slack ? dy * t : dy > 0.0f ? dy * t * t : dy - dy * (1.0f - t) * (1.0f - t);
        float z = dz * t;
        vertex(builder, pose, x - sideX, y + lift, z + sideZ, color);
        vertex(builder, pose, x + sideX, y + LEASH_WIDTH - lift, z - sideZ, color);
    }

    private static void vertex(MeshBuilder builder, float[] m, float x, float y, float z, int color) {
        builder.vertex(m[0] * x + m[4] * y + m[8] * z + m[12], m[1] * x + m[5] * y + m[9] * z + m[13], m[2] * x + m[6] * y + m[10] * z + m[14]);
        builder.color(color);
    }

    /**
     * A triangle strip of vertex pairs as quads, one mesh per colour. Minecraft's leash shader does not blend colours: a triangle has the colour of its last vertex, so the
     * quad between two pairs has the colour of the second pair.
     */
    public static List<NeutralMesh> ribbon(NeutralMesh strip) {
        List<NeutralMesh> out = new ArrayList<>();
        if (strip == null) {
            return out;
        }
        Map<Integer, List<Integer>> byColor = new LinkedHashMap<>();
        for (int pair = 0; 2 * pair + 3 < strip.vertexCount; pair++) {
            boolean finite = true;
            for (int i = 6 * pair; i < 6 * pair + 12; i++) {
                finite &= Float.isFinite(strip.positions[i]);
            }
            if (finite) {
                byColor.computeIfAbsent(strip.colors[2 * pair + 3], key -> new ArrayList<>()).add(pair);
            }
        }
        for (Map.Entry<Integer, List<Integer>> entry : byColor.entrySet()) {
            int count = 4 * entry.getValue().size();
            float[] positions = new float[3 * count];
            int[] colors = new int[count];
            int at = 0;
            for (int pair : entry.getValue()) {
                // Around the quad: the first pair one way, the second pair back.
                for (int vertex : new int[]{2 * pair, 2 * pair + 1, 2 * pair + 3, 2 * pair + 2}) {
                    System.arraycopy(strip.positions, 3 * vertex, positions, 3 * at, 3);
                    colors[at++] = entry.getKey();
                }
            }
            out.add(new NeutralMesh(positions, new float[2 * count], colors, count, false, NeutralMesh.Kind.LEASH));
        }
        return out;
    }

    /** Vertices as line segments: each two are one, or, for a line strip, each and the next. Null when there is none. */
    public static NeutralMesh lines(NeutralMesh vertices, boolean strip) {
        if (vertices == null) {
            return null;
        }
        int segments = strip ? vertices.vertexCount - 1 : vertices.vertexCount / 2;
        float[] positions = new float[6 * Math.max(segments, 0)];
        int[] colors = new int[2 * Math.max(segments, 0)];
        int kept = 0;
        for (int segment = 0; segment < segments; segment++) {
            int from = strip ? segment : 2 * segment;
            boolean finite = true;
            for (int i = 3 * from; i < 3 * from + 6; i++) {
                finite &= Float.isFinite(vertices.positions[i]);
            }
            if (finite) {
                System.arraycopy(vertices.positions, 3 * from, positions, 6 * kept, 6);
                System.arraycopy(vertices.colors, from, colors, 2 * kept, 2);
                kept++;
            }
        }
        return kept == 0 ? null : new NeutralMesh(java.util.Arrays.copyOf(positions, 6 * kept), new float[4 * kept], java.util.Arrays.copyOf(colors, 2 * kept), 2 * kept, false,
            NeutralMesh.Kind.LINES);
    }

    /**
     * The record flags of a mesh of lines (see ModelStore.FLAG_LINE): translucent, no shadow, Minecraft's width for a window this wide (2.5 pixels, more on one wider than
     * 1920) in quarter pixels. renderScale: the share of the window's resolution the renderer draws at before it is scaled up; the width is in pixels of that picture.
     */
    public static int lineFlags(int windowWidth, float renderScale) {
        float pixels = Math.max(2.5f, windowWidth / 1920.0f * 2.5f) * Math.max(0.1f, Math.min(renderScale, 1.0f));
        return 1 | 0x200 | ModelStore.FLAG_LINE | Math.max(4, Math.min(255, Math.round(pixels * 4.0f))) << 16;
    }
}
