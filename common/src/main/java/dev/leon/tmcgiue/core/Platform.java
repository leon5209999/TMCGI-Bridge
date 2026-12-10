package dev.leon.tmcgiue.core;

import java.nio.file.Path;
import java.util.Locale;

/** The operating system the game runs on, and what depends on it. */
public enum Platform {
    MAC, WINDOWS, LINUX;

    private static final Platform CURRENT = detect();

    private static Platform detect() {
        String name = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (name.contains("win")) {
            return WINDOWS;
        }
        if (name.contains("mac") || name.contains("darwin")) {
            return MAC;
        }
        return LINUX;
    }

    public static Platform current() {
        return CURRENT;
    }

    /**
     * The file the frames went through before they went through shared memory: only for removing what is left of it. /tmp on macOS and Linux, where
     * the renderer has always used it; the temporary folder of the user on Windows, or the public folder when that has a space in its name (the path goes to the
     * renderer on its command line).
     */
    public static Path frameFile() {
        if (CURRENT != WINDOWS) {
            return Path.of("/tmp/tmcgi_frame.bin");
        }
        String temp = System.getProperty("java.io.tmpdir", "");
        if (temp.isBlank() || temp.contains(" ")) {
            String publicFolder = System.getenv("PUBLIC");
            temp = publicFolder != null && !publicFolder.isBlank() ? publicFolder : "C:\\Users\\Public";
        }
        return Path.of(temp, "tmcgi_frame.bin");
    }
}
