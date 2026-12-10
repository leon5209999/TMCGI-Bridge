package dev.leon.tmcgiue.core;

import dev.leon.tmcgiue.api.Weather;

/**
 * Mixes the translators' weather (WeatherProvider) over Minecraft's (version free). Per value, from the lowest priority provider to the highest, each one that set it
 * mixes it in by its strength: value = lerp(below, its value, strength). The result's rain, thunder and snow replace Minecraft's in the WEATHER frame; the rest go
 * as overrides (BridgeProtocol.weather), indexed by the constants here.
 */
public final class WeatherBlend {
    /** Override indices of the WEATHER frame. */
    public static final int FOG = 0, CLOUDS = 1, WIND = 2, WIND_DIRECTION = 3, DUST = 4, COUNT = 5;

    public float rain;
    public float thunder;
    public float snow;
    /** NaN where no provider set it. */
    public final float[] overrides = new float[COUNT];

    /** Starts from Minecraft's weather. */
    public void start(float rain, float thunder, boolean snow) {
        this.rain = rain;
        this.thunder = thunder;
        this.snow = snow ? 1.0f : 0.0f;
        java.util.Arrays.fill(overrides, Float.NaN);
    }

    /** Mixes one provider's answer in (call in order of priority, lowest first). */
    public void mix(Weather weather) {
        float s = Float.isNaN(weather.strength) ? 1.0f : Math.max(0.0f, Math.min(1.0f, weather.strength));
        rain = lerp(rain, level(weather.rain), s);
        thunder = lerp(thunder, level(weather.thunder), s);
        snow = lerp(snow, level(weather.snow), s);
        overrides[FOG] = lerpOver(overrides[FOG], level(weather.fog), s);
        overrides[CLOUDS] = lerpOver(overrides[CLOUDS], level(weather.clouds), s);
        overrides[WIND] = lerpOver(overrides[WIND], level(weather.wind), s);
        overrides[DUST] = lerpOver(overrides[DUST], level(weather.dust), s);
        if (!Float.isNaN(weather.windDirection) && s > 0.0f) {
            // An angle: the stronger one wins instead of a mix that could turn the wrong way round.
            overrides[WIND_DIRECTION] = Float.isNaN(overrides[WIND_DIRECTION]) || s >= 0.5f ? ((weather.windDirection % 360.0f) + 360.0f) % 360.0f : overrides[WIND_DIRECTION];
        }
    }

    /** True when any provider set anything beyond Minecraft's own values. */
    public boolean hasOverrides() {
        for (float value : overrides) {
            if (!Float.isNaN(value)) {
                return true;
            }
        }
        return false;
    }

    private static float level(float value) {
        return Float.isNaN(value) ? Float.NaN : Math.max(0.0f, Math.min(1.0f, value));
    }

    private static float lerp(float below, float value, float s) {
        return Float.isNaN(value) ? below : below + (value - below) * s;
    }

    /** Over a value nobody set, Minecraft's is not known here: the provider's value at its strength over nothing (0). */
    private static float lerpOver(float below, float value, float s) {
        if (Float.isNaN(value)) {
            return below;
        }
        return lerp(Float.isNaN(below) ? 0.0f : below, value, s);
    }
}
