package dev.leon.tmcgiue.core;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Gives every source of a mesh (an entity's own drawing, told apart by the caller's key) a shape of its own, and sends the shape again only when the mesh changed:
 * a mesh that is the same as in the last frame costs nothing, a mesh that is different every frame (a beam that turns, a texture that scrolls) is sent in place of
 * its shape, under the same id, every frame. The shape of a source that is not seen for a frame is given up and its id is used again. A mesh is moved to its own first
 * vertex before it is compared, so that a mesh that only moves is not a change (its place goes in the record, not in the shape).
 */
public final class MeshCache {
    /** What the platform does with a shape. */
    public interface Host {
        /**
         * Define a shape of quads: a new one when id is negative, else the shape with that id is replaced. Returns the id. data holds, per quad, 23 floats: the normal (3),
         * then four corners of x, y, z, u, v. (cx, cy, cz) is the middle of the shape. shapeFlags: ModelStore.SHAPE_*, 0 for a surface; colors: four ARGB per quad with
         * SHAPE_COLORS, else null.
         */
        int defineShape(int id, int quads, float[] data, int[] colors, int shapeFlags, float cx, float cy, float cz);
    }

    /**
     * A shape and where it stands: origin is the mesh's first vertex, color the average ARGB of its vertices (white for lines: their shape has the colours). rotation (row major 3 x 3) turns the shape about its origin; it is
     * the identity unless the mesh is the shape as it was defined, turned (a part that a mod turns by turning its vertices, like Create's gears).
     */
    public record Placed(int shape, float ox, float oy, float oz, int color, float[] rotation) {
    }

    private static final float[] IDENTITY = {1, 0, 0, 0, 1, 0, 0, 0, 1};
    /** How far (in blocks) a vertex may be from where the turned shape puts it. */
    private static final float RIGID_TOLERANCE = 1.0e-3f;

    private static final class Source {
        int id;
        long hash;
        long seen;
        /** The mesh the shape was defined from: its vertices relative to its first one, the hash of its uv, and two vertices that span it with the first (see rigid). */
        float[] reference;
        long uvHash;
        boolean triangles;
        int spanB;
        int spanC;
    }

    /** The most shapes that exist at once (sources that are drawn at the same time). */
    public static final int MAX_SHAPES = 2048;
    /** The most shapes that are defined or replaced in one frame; past it a changed mesh keeps its old shape for the frame, a new source is not shown. */
    public static final int MAX_UPDATES_PER_FRAME = 64;
    /** The same for leashes (small meshes, two of each leash, that change while an end moves), counted apart so that neither keeps the other waiting. */
    public static final int MAX_LEASH_UPDATES_PER_FRAME = 128;
    /** The most vertices of one mesh (8192 quads; a shape's quad count is a uint16). Create's large water wheel alone has 1068 quads. */
    public static final int MAX_VERTICES = 32768;

    private final Host host;
    private final Map<Long, Source> sources = new HashMap<>();
    private final ArrayDeque<Integer> free = new ArrayDeque<>();
    private int shapeCount;
    private long frame;
    private int updatesThisFrame;
    private int leashUpdatesThisFrame;
    private boolean full;
    private boolean reportedFull;

    public MeshCache(Host host) {
        this.host = host;
    }

    public void beginFrame() {
        frame++;
        updatesThisFrame = 0;
        leashUpdatesThisFrame = 0;
    }

    private boolean mayUpdate(NeutralMesh mesh) {
        return mesh.kind == NeutralMesh.Kind.LEASH ? leashUpdatesThisFrame < MAX_LEASH_UPDATES_PER_FRAME : updatesThisFrame < MAX_UPDATES_PER_FRAME;
    }

    /** Gives up the shapes of the sources that were not drawn in this frame. */
    public void endFrame() {
        for (Iterator<Source> it = sources.values().iterator(); it.hasNext(); ) {
            Source source = it.next();
            if (source.seen != frame) {
                free.add(source.id);
                it.remove();
            }
        }
    }

    /** True once, the first time a mesh had to be dropped because all the shapes are in use (for one log line). */
    public boolean takeFullReport() {
        boolean first = full && !reportedFull;
        if (first) {
            reportedFull = true;
        }
        return first;
    }

    /** The shape of a source for this frame's mesh, or null when it is not shown (all shapes in use, or too many changes this frame). */
    public Placed place(long sourceKey, NeutralMesh mesh) {
        float ox = mesh.positions[0];
        float oy = mesh.positions[1];
        float oz = mesh.positions[2];
        long hash = hash(mesh, ox, oy, oz);
        Source source = sources.get(sourceKey);
        if (source == null) {
            Integer reused = free.poll();
            if (reused == null && shapeCount >= MAX_SHAPES) {
                full = true;
                return null;
            }
            if (!mayUpdate(mesh)) {
                if (reused != null) {
                    free.addFirst(reused);
                }
                return null;
            }
            source = new Source();
            source.id = define(reused == null ? -1 : reused, mesh, ox, oy, oz);
            if (reused == null) {
                shapeCount++;
            }
            remember(source, mesh, hash, ox, oy, oz);
            sources.put(sourceKey, source);
        } else if (source.hash != hash) {
            // A mesh that is its shape turned keeps the shape: the turn goes in the record. Sent again every frame, a turning shape would give the renderer no motion
            // to work with (its temporal filters left copies of the gear behind at the angles of the frames before).
            float[] rotation = rigid(source, mesh, ox, oy, oz);
            if (rotation != null) {
                source.seen = frame;
                return new Placed(source.id, ox, oy, oz, color(mesh), rotation);
            }
            if (mayUpdate(mesh)) {
                define(source.id, mesh, ox, oy, oz);
                remember(source, mesh, hash, ox, oy, oz);
            }
        }
        source.seen = frame;
        return new Placed(source.id, ox, oy, oz, color(mesh), IDENTITY);
    }

    /** Keeps the mesh a shape was defined from, for rigid: its vertices relative to the first, and the two vertices that span it best with the first. */
    private static void remember(Source source, NeutralMesh mesh, long hash, float ox, float oy, float oz) {
        source.hash = hash;
        source.uvHash = uvHash(mesh);
        source.triangles = mesh.triangles;
        int n = mesh.vertexCount;
        float[] reference = new float[3 * n];
        for (int i = 0; i < n; i++) {
            reference[3 * i] = mesh.positions[3 * i] - ox;
            reference[3 * i + 1] = mesh.positions[3 * i + 1] - oy;
            reference[3 * i + 2] = mesh.positions[3 * i + 2] - oz;
        }
        source.reference = reference;
        int b = 0;
        float far = 0.0f;
        for (int i = 1; i < n; i++) {
            float d = reference[3 * i] * reference[3 * i] + reference[3 * i + 1] * reference[3 * i + 1] + reference[3 * i + 2] * reference[3 * i + 2];
            if (d > far) {
                far = d;
                b = i;
            }
        }
        int c = 0;
        float area = 0.0f;
        for (int i = 1; i < n; i++) {
            float cx = reference[3 * b + 1] * reference[3 * i + 2] - reference[3 * b + 2] * reference[3 * i + 1];
            float cy = reference[3 * b + 2] * reference[3 * i] - reference[3 * b] * reference[3 * i + 2];
            float cz = reference[3 * b] * reference[3 * i + 1] - reference[3 * b + 1] * reference[3 * i];
            float a = cx * cx + cy * cy + cz * cz;
            if (a > area) {
                area = a;
                c = i;
            }
        }
        source.spanB = b;
        source.spanC = area > 1.0e-8f ? c : 0;
    }

    /**
     * The rotation that turns the source's shape into the mesh about the first vertex, or null when the mesh is not the shape turned (other vertices, other uv, a
     * different form). Found from the two spanning vertices, then checked on every vertex.
     */
    private static float[] rigid(Source source, NeutralMesh mesh, float ox, float oy, float oz) {
        float[] reference = source.reference;
        if (mesh.kind == NeutralMesh.Kind.LINES || reference == null || source.spanC == 0 || mesh.triangles != source.triangles || 3 * mesh.vertexCount != reference.length || uvHash(mesh) != source.uvHash) {
            return null;
        }
        float[] from = frame(reference[3 * source.spanB], reference[3 * source.spanB + 1], reference[3 * source.spanB + 2],
            reference[3 * source.spanC], reference[3 * source.spanC + 1], reference[3 * source.spanC + 2]);
        int b = source.spanB;
        int c = source.spanC;
        float[] to = frame(mesh.positions[3 * b] - ox, mesh.positions[3 * b + 1] - oy, mesh.positions[3 * b + 2] - oz,
            mesh.positions[3 * c] - ox, mesh.positions[3 * c + 1] - oy, mesh.positions[3 * c + 2] - oz);
        if (from == null || to == null) {
            return null;
        }
        // R = To * From^T: the frames' axes are the columns.
        float[] r = new float[9];
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) {
                r[3 * row + col] = to[row] * from[col] + to[3 + row] * from[3 + col] + to[6 + row] * from[6 + col];
            }
        }
        for (int i = 0; i < mesh.vertexCount; i++) {
            float x = reference[3 * i];
            float y = reference[3 * i + 1];
            float z = reference[3 * i + 2];
            if (Math.abs(r[0] * x + r[1] * y + r[2] * z - (mesh.positions[3 * i] - ox)) > RIGID_TOLERANCE
                || Math.abs(r[3] * x + r[4] * y + r[5] * z - (mesh.positions[3 * i + 1] - oy)) > RIGID_TOLERANCE
                || Math.abs(r[6] * x + r[7] * y + r[8] * z - (mesh.positions[3 * i + 2] - oz)) > RIGID_TOLERANCE) {
                return null;
            }
        }
        return r;
    }

    /** An orthonormal frame from two vectors (Gram-Schmidt), as three axes of three floats; null when they are (nearly) parallel. */
    private static float[] frame(float ax, float ay, float az, float bx, float by, float bz) {
        float la = (float) Math.sqrt(ax * ax + ay * ay + az * az);
        if (la < 1.0e-6f) {
            return null;
        }
        ax /= la;
        ay /= la;
        az /= la;
        float dot = ax * bx + ay * by + az * bz;
        bx -= dot * ax;
        by -= dot * ay;
        bz -= dot * az;
        float lb = (float) Math.sqrt(bx * bx + by * by + bz * bz);
        if (lb < 1.0e-6f) {
            return null;
        }
        bx /= lb;
        by /= lb;
        bz /= lb;
        return new float[]{ax, ay, az, bx, by, bz, ay * bz - az * by, az * bx - ax * bz, ax * by - ay * bx};
    }

    private static long uvHash(NeutralMesh mesh) {
        long h = 0xcbf29ce484222325L;
        for (int i = 0; i < 2 * mesh.vertexCount; i++) {
            h = (h ^ Math.round(mesh.uvs[i] * 4096.0f)) * 0x100000001b3L;
        }
        return h;
    }

    private int define(int id, NeutralMesh mesh, float ox, float oy, float oz) {
        if (mesh.kind == NeutralMesh.Kind.LEASH) {
            leashUpdatesThisFrame++;
        } else {
            updatesThisFrame++;
        }
        if (mesh.kind == NeutralMesh.Kind.LINES) {
            return defineLines(id, mesh, ox, oy, oz);
        }
        int quads = mesh.triangles ? mesh.vertexCount / 3 : mesh.vertexCount / 4;
        float[] data = new float[quads * 23];
        float cx = 0.0f;
        float cy = 0.0f;
        float cz = 0.0f;
        int out = 0;
        for (int quad = 0; quad < quads; quad++) {
            int[] corner = new int[4];
            for (int i = 0; i < 4; i++) {
                // A triangle becomes a quad whose last corner repeats.
                corner[i] = mesh.triangles ? quad * 3 + Math.min(i, 2) : quad * 4 + i;
            }
            float ax = mesh.positions[3 * corner[1]] - mesh.positions[3 * corner[0]];
            float ay = mesh.positions[3 * corner[1] + 1] - mesh.positions[3 * corner[0] + 1];
            float az = mesh.positions[3 * corner[1] + 2] - mesh.positions[3 * corner[0] + 2];
            float bx = mesh.positions[3 * corner[2]] - mesh.positions[3 * corner[0]];
            float by = mesh.positions[3 * corner[2] + 1] - mesh.positions[3 * corner[0] + 1];
            float bz = mesh.positions[3 * corner[2] + 2] - mesh.positions[3 * corner[0] + 2];
            float nx = ay * bz - az * by;
            float ny = az * bx - ax * bz;
            float nz = ax * by - ay * bx;
            float length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (length < 1.0e-6f) {
                nx = 0.0f;
                ny = 1.0f;
                nz = 0.0f;
            } else {
                nx /= length;
                ny /= length;
                nz /= length;
            }
            data[out++] = nx;
            data[out++] = ny;
            data[out++] = nz;
            for (int i = 0; i < 4; i++) {
                float x = mesh.positions[3 * corner[i]] - ox;
                float y = mesh.positions[3 * corner[i] + 1] - oy;
                float z = mesh.positions[3 * corner[i] + 2] - oz;
                data[out++] = x;
                data[out++] = y;
                data[out++] = z;
                data[out++] = mesh.uvs[2 * corner[i]];
                data[out++] = mesh.uvs[2 * corner[i] + 1];
                cx += x;
                cy += y;
                cz += z;
            }
        }
        float n = quads * 4.0f;
        return host.defineShape(id, quads, data, null, 0, cx / n, cy / n, cz / n);
    }

    /** Line segments, laid out as MeshShapes lays out a translator's: the normal is the direction, u the side, a hair wide (the renderer makes the width). */
    private int defineLines(int id, NeutralMesh mesh, float ox, float oy, float oz) {
        int lines = mesh.vertexCount / 2;
        float[] data = new float[lines * 23];
        int[] colors = new int[lines * 4];
        float cx = 0.0f;
        float cy = 0.0f;
        float cz = 0.0f;
        int out = 0;
        for (int line = 0; line < lines; line++) {
            float x0 = mesh.positions[6 * line] - ox;
            float y0 = mesh.positions[6 * line + 1] - oy;
            float z0 = mesh.positions[6 * line + 2] - oz;
            float x1 = mesh.positions[6 * line + 3] - ox;
            float y1 = mesh.positions[6 * line + 4] - oy;
            float z1 = mesh.positions[6 * line + 5] - oz;
            float dx = x1 - x0;
            float dy = y1 - y0;
            float dz = z1 - z0;
            float length = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (length < 1.0e-9f) {
                dx = 0.0f;
                dy = 1.0f;
                dz = 0.0f;
            } else {
                dx /= length;
                dy /= length;
                dz /= length;
            }
            boolean steep = Math.abs(dy) >= 0.9f;
            float px = steep ? 0.0f : -dz;
            float py = steep ? dz : 0.0f;
            float pz = steep ? -dy : dx;
            float hair = 0.0005f / Math.max((float) Math.sqrt(px * px + py * py + pz * pz), 1.0e-6f);
            px *= hair;
            py *= hair;
            pz *= hair;
            float[] quad = {dx, dy, dz, x0 - px, y0 - py, z0 - pz, 0, 0, x0 + px, y0 + py, z0 + pz, 1, 0, x1 + px, y1 + py, z1 + pz, 1, 1, x1 - px, y1 - py, z1 - pz, 0, 1};
            System.arraycopy(quad, 0, data, out, quad.length);
            out += quad.length;
            colors[4 * line] = colors[4 * line + 1] = mesh.colors[2 * line];
            colors[4 * line + 2] = colors[4 * line + 3] = mesh.colors[2 * line + 1];
            cx += (x0 + x1) / 2.0f;
            cy += (y0 + y1) / 2.0f;
            cz += (z0 + z1) / 2.0f;
        }
        return host.defineShape(id, lines, data, colors, ModelStore.SHAPE_COLORS | ModelStore.SHAPE_LINES, cx / lines, cy / lines, cz / lines);
    }

    private static int color(NeutralMesh mesh) {
        return mesh.kind == NeutralMesh.Kind.LINES ? -1 : average(mesh.colors);
    }

    private static long hash(NeutralMesh mesh, float ox, float oy, float oz) {
        long h = 0xcbf29ce484222325L ^ (mesh.triangles ? 1 : 0);
        h = (h ^ mesh.vertexCount) * 0x100000001b3L;
        for (int i = 0; i < mesh.vertexCount; i++) {
            h = (h ^ Math.round((mesh.positions[3 * i] - ox) * 1024.0f)) * 0x100000001b3L;
            h = (h ^ Math.round((mesh.positions[3 * i + 1] - oy) * 1024.0f)) * 0x100000001b3L;
            h = (h ^ Math.round((mesh.positions[3 * i + 2] - oz) * 1024.0f)) * 0x100000001b3L;
            h = (h ^ Math.round(mesh.uvs[2 * i] * 4096.0f)) * 0x100000001b3L;
            h = (h ^ Math.round(mesh.uvs[2 * i + 1] * 4096.0f)) * 0x100000001b3L;
            if (mesh.kind == NeutralMesh.Kind.LINES) {
                h = (h ^ mesh.colors[i]) * 0x100000001b3L;
            }
        }
        return h;
    }

    private static int average(int[] colors) {
        long a = 0;
        long r = 0;
        long g = 0;
        long b = 0;
        for (int c : colors) {
            a += c >>> 24;
            r += (c >> 16) & 0xFF;
            g += (c >> 8) & 0xFF;
            b += c & 0xFF;
        }
        int n = colors.length;
        return (int) (a / n) << 24 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
    }
}
