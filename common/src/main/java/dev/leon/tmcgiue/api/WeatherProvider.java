package dev.leon.tmcgiue.api;

/**
 * Gives the weather where the camera is (see {@link Translator#weather}). TMCGI asks every provider about ten times a second, on the client's main thread, starting
 * from Minecraft's own weather; per value, providers are applied from the lowest priority to the highest, each mixing its value in by its strength. The renderer
 * changes its sky to the result smoothly.
 */
@FunctionalInterface
public interface WeatherProvider {
    /**
     * Fills out (cleared before each call) for the camera's position (blocks) in the dimension (its id, "minecraft:overworld") and biome (its id) there.
     */
    void weather(double x, double y, double z, String dimension, String biome, Weather out);
}
