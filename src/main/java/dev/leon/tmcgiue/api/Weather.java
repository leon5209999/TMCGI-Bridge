package dev.leon.tmcgiue.api;

/**
 * What a {@link WeatherProvider} wants the weather to be. Each value is NaN until the provider sets it: a value it does not set is left to lower priority providers and
 * Minecraft. Levels are 0 to 1. strength says how much of this provider's values is taken over what is below it (1, the default: all of it; 0.5 halfway), so that a
 * provider can fade its weather in and out.
 */
public final class Weather {
    /** Rain (or snow where it is cold) as Minecraft's rain level. */
    public float rain = Float.NaN;
    /** Thunderstorm, as Minecraft's thunder level. */
    public float thunder = Float.NaN;
    /** 1: what falls is snow, 0: rain. */
    public float snow = Float.NaN;
    /** Fog. */
    public float fog = Float.NaN;
    /** How much of the sky is cloud. */
    public float clouds = Float.NaN;
    /** Wind strength. */
    public float wind = Float.NaN;
    /** Where the wind blows to, degrees clockwise from north (Minecraft's -z). */
    public float windDirection = Float.NaN;
    /** Dust in the air (sandstorm). */
    public float dust = Float.NaN;
    public float strength = 1.0f;

    /** Sets every value back to NaN and strength to 1. */
    public void clear() {
        rain = thunder = snow = fog = clouds = wind = windDirection = dust = Float.NaN;
        strength = 1.0f;
    }
}
