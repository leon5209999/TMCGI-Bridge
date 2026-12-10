package dev.leon.tmcgiue.ui;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The texts of the mod's own interface, from its own files (/assets/tmcgi_ue_bridge/ui/<language>.properties, UTF-8), not from Minecraft's language system: only the
 * language's code comes from the game (UiHost.language). A text missing in the language is taken from en_us, then the key itself is shown.
 */
public final class UiText {
    private static final String FALLBACK = "en_us";
    private static final Map<String, Properties> LOADED = new ConcurrentHashMap<>();

    private UiText() {
    }

    public static String get(String language, String key) {
        String text = load(language == null ? FALLBACK : language.toLowerCase(java.util.Locale.ROOT)).getProperty(key);
        if (text == null) {
            text = load(FALLBACK).getProperty(key);
        }
        return text != null ? text : key;
    }

    /** The text, or null when no language has it. */
    public static String find(String language, String key) {
        String text = get(language, key);
        return text.equals(key) ? null : text;
    }

    private static Properties load(String language) {
        return LOADED.computeIfAbsent(language, code -> {
            Properties texts = new Properties();
            try (InputStream in = UiText.class.getResourceAsStream("/assets/tmcgi_ue_bridge/ui/" + code + ".properties")) {
                if (in != null) {
                    texts.load(new InputStreamReader(in, StandardCharsets.UTF_8));
                }
            } catch (IOException e) {
                // No texts of that language: the fallback's are used.
            }
            return texts;
        });
    }
}
