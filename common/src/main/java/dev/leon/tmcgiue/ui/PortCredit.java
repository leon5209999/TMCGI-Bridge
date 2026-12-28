package dev.leon.tmcgiue.ui;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

/**
 * Who made this port of the Bridge, for the first page of the setup wizard: "author" in the port's own file assets/tmcgi_ue_bridge/port.properties (UTF-8), under the
 * Bridge's author. Without the file or the name there is no such line, as in the main Bridge.
 */
final class PortCredit {
    private static final String FILE = "/assets/tmcgi_ue_bridge/port.properties";
    private static final String AUTHOR = read();

    private PortCredit() {
    }

    /** The name as the port wrote it, empty when it names nobody. */
    static String author() {
        return AUTHOR;
    }

    private static String read() {
        Properties port = new Properties();
        try (InputStream in = PortCredit.class.getResourceAsStream(FILE)) {
            if (in != null) {
                port.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            }
        } catch (IOException | IllegalArgumentException e) {
            // A file that cannot be read names nobody.
        }
        return port.getProperty("author", "").strip();
    }
}
