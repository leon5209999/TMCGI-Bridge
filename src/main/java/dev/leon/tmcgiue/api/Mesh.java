package dev.leon.tmcgiue.api;

import java.util.Arrays;

/**
 * Geometry for a {@link Model}: quads and line segments.
 *
 * <p>A quad has a texture (from {@link Translator#texture}, or {@link #NO_TEXTURE}) and four corners (x, y, z in blocks relative to the model's origin, u, v from 0 to 1
 * over the texture or sprite). The normal is the corners' winding (counter-clockwise seen from the front, as Minecraft's quads). A quad may give each corner a colour
 * (ARGB), which multiplies the texture and the model's colour and is blended across the quad; without, its corners are white.
 *
 * <p>A line segment goes from one point to another with a colour at each end (ARGB, blended along it). It has no texture and no lighting: it is drawn in its colour,
 * always the same width on screen ({@link Model#lineWidth}), facing the camera, like Minecraft's outlines and debug lines. Lines and quads may be in one mesh; the
 * renderer draws the lines of a model as their own part.
 *
 * <p>Not thread safe; hand it to a model when done, then do not change it.
 */
public final class Mesh {
    /** A quad without a texture: its colour alone (corner colours times the model's colour). */
    public static final int NO_TEXTURE = -1;

    private static final int WHITE = 0xFFFFFFFF;

    private int[] textures = new int[64];
    private float[] corners = new float[64 * 20];
    /** Per quad four ARGB colours; null until a quad has colours. */
    private int[] colors;
    private int quads;

    private float[] lines = new float[0];
    private int[] lineColors = new int[0];
    private int lineCount;

    /** Adds a quad: c holds 20 floats, x y z u v of each corner in order. */
    public Mesh quad(int texture, float[] c) {
        return quad(texture, c, WHITE, WHITE, WHITE, WHITE);
    }

    /** Adds a quad of one colour (ARGB) on all corners. */
    public Mesh quad(int texture, float[] c, int argb) {
        return quad(texture, c, argb, argb, argb, argb);
    }

    /** Adds a quad with a colour per corner (ARGB, in the order of the corners). */
    public Mesh quad(int texture, float[] c, int argb0, int argb1, int argb2, int argb3) {
        if (c.length < 20) {
            throw new IllegalArgumentException("a quad needs 20 floats (x y z u v per corner)");
        }
        if (quads == textures.length) {
            textures = Arrays.copyOf(textures, quads * 2);
            corners = Arrays.copyOf(corners, quads * 2 * 20);
            if (colors != null) {
                colors = Arrays.copyOf(colors, quads * 2 * 4);
            }
        }
        if (colors == null && (argb0 & argb1 & argb2 & argb3) != WHITE) {
            colors = new int[textures.length * 4];
            Arrays.fill(colors, 0, quads * 4, WHITE);
        }
        textures[quads] = texture;
        System.arraycopy(c, 0, corners, quads * 20, 20);
        if (colors != null) {
            colors[quads * 4] = argb0;
            colors[quads * 4 + 1] = argb1;
            colors[quads * 4 + 2] = argb2;
            colors[quads * 4 + 3] = argb3;
        }
        quads++;
        return this;
    }

    /** Adds a line segment of one colour (ARGB). */
    public Mesh line(float x0, float y0, float z0, float x1, float y1, float z1, int argb) {
        return line(x0, y0, z0, x1, y1, z1, argb, argb);
    }

    /** Adds a line segment with a colour at each end (ARGB). */
    public Mesh line(float x0, float y0, float z0, float x1, float y1, float z1, int argb0, int argb1) {
        if (lineCount * 6 == lines.length) {
            int size = Math.max(16, lineCount * 2);
            lines = Arrays.copyOf(lines, size * 6);
            lineColors = Arrays.copyOf(lineColors, size * 2);
        }
        float[] l = lines;
        int at = lineCount * 6;
        l[at] = x0;
        l[at + 1] = y0;
        l[at + 2] = z0;
        l[at + 3] = x1;
        l[at + 4] = y1;
        l[at + 5] = z1;
        lineColors[lineCount * 2] = argb0;
        lineColors[lineCount * 2 + 1] = argb1;
        lineCount++;
        return this;
    }

    /** The twelve edges of a box (blocks, relative to the origin) in one colour: a selection outline. */
    public Mesh box(float x0, float y0, float z0, float x1, float y1, float z1, int argb) {
        line(x0, y0, z0, x1, y0, z0, argb).line(x1, y0, z0, x1, y0, z1, argb).line(x1, y0, z1, x0, y0, z1, argb).line(x0, y0, z1, x0, y0, z0, argb);
        line(x0, y1, z0, x1, y1, z0, argb).line(x1, y1, z0, x1, y1, z1, argb).line(x1, y1, z1, x0, y1, z1, argb).line(x0, y1, z1, x0, y1, z0, argb);
        return line(x0, y0, z0, x0, y1, z0, argb).line(x1, y0, z0, x1, y1, z0, argb).line(x1, y0, z1, x1, y1, z1, argb).line(x0, y0, z1, x0, y1, z1, argb);
    }

    public int quadCount() {
        return quads;
    }

    /** The texture of a quad. */
    public int texture(int quad) {
        return textures[quad];
    }

    /** Corner value: quad, corner 0 to 3, value 0 to 4 (x y z u v). */
    public float corner(int quad, int corner, int value) {
        return corners[quad * 20 + corner * 5 + value];
    }

    /** True when some quad has corner colours other than white. */
    public boolean hasCornerColors() {
        return colors != null;
    }

    /** The ARGB colour of a quad's corner (white when none was given). */
    public int cornerColor(int quad, int corner) {
        return colors == null ? WHITE : colors[quad * 4 + corner];
    }

    public int lineCount() {
        return lineCount;
    }

    /** Line value: line, end 0 or 1, value 0 to 2 (x y z). */
    public float lineEnd(int line, int end, int value) {
        return lines[line * 6 + end * 3 + value];
    }

    /** The ARGB colour of a line's end. */
    public int lineColor(int line, int end) {
        return lineColors[line * 2 + end];
    }
}
