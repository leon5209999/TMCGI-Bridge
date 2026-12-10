package dev.leon.tmcgiue.core;

/**
 * The bridge's (this mod's) version and the renderer versions it works with, all as x.x.x. Sent in HELLO; the renderer checks both ways and answers with
 * RENDERER_HELLO (it closes the connection when they do not work together). The renderer has its own pair. Change these with a release.
 * The release label (mod_version in gradle.properties, "Beta0.3.0-patch2") is separate. The translator API has its own version, see api.TmcgiApi.
 *
 * A patch release of the bridge alone (Beta0.3.0-patch2, 26.3 and the 1.20.1 port) keeps VERSION 0.3.0: it speaks the 0.3.0 protocol and works with the released
 * renderer 0.3.0 only, which takes bridges [0.3.0, 0.3.1) (the maintainer's decision, 2026-12-09). Raise VERSION with the next renderer release.
 */
public final class BridgeVersion {
    public static final String VERSION = "0.3.0";
    /**
     * Renderer versions in [RENDERER_MIN, RENDERER_BELOW). Normally exactly this mod's version (a bridge goes with the renderer of the same version); a wider range
     * only in a special case, when a release is known to work with another.
     */
    public static final String RENDERER_MIN = "0.3.0";
    public static final String RENDERER_BELOW = "0.3.1";

    private BridgeVersion() {
    }

    /** "x.x.x" as three numbers, or null. */
    public static int[] parse(String text) {
        if (text == null) {
            return null;
        }
        String[] parts = text.trim().split("\\.", -1);
        if (parts.length != 3) {
            return null;
        }
        int[] out = new int[3];
        for (int i = 0; i < 3; i++) {
            if (parts[i].isEmpty() || !parts[i].chars().allMatch(Character::isDigit) || parts[i].length() > 9) {
                return null;
            }
            out[i] = Integer.parseInt(parts[i]);
        }
        return out;
    }

    /** -1 below min (or not x.x.x), 1 at or above below, 0 in range. */
    public static int where(String version, String min, String below) {
        int[] v = parse(version), l = parse(min), h = parse(below);
        if (v == null || l == null || h == null) {
            return -1;
        }
        return compare(v, l) < 0 ? -1 : compare(v, h) >= 0 ? 1 : 0;
    }

    private static int compare(int[] a, int[] b) {
        for (int i = 0; i < 3; i++) {
            if (a[i] != b[i]) {
                return Integer.compare(a[i], b[i]);
            }
        }
        return 0;
    }
}
