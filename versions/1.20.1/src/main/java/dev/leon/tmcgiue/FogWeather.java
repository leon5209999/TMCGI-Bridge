package dev.leon.tmcgiue;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Fog weather in the overworld, decided from what Minecraft's client knows (the overworld clock, the rain, the biome where the player stands) and sent to the renderer
 * with the weather (BridgeProtocol.weather), which shows UDS's foggy weather. Modes (TmcgiSettings.fogMode):
 * <ul>
 * <li>off: never;</li>
 * <li>simple: when the rain stops (rain or snow turns to clear weather), fog follows with the chance TmcgiSettings.fogChance, anywhere;</li>
 * <li>realistic: the same, but only where it rained (snow does not count) and in a biome where fog is allowed; the fog clears for good when the player walks into a
 * biome where it clears (going back does not bring it back);</li>
 * <li>debug: fog always: any time, any weather, any biome, no chance.</li>
 * </ul>
 * In simple and realistic mode no fog starts between clock DAY_START and DAY_END (10:00 to 16:00), fog that is there ends at DAY_START, when it rains again, or after
 * MAX_TICKS game ticks at most.
 * <p>
 * Biomes are told apart by tags and by what the biome data says, not by a list of biome ids, so that new versions and modded biomes fall into place (see classify).
 */
final class FogWeather {
    static final int MODE_OFF = 0, MODE_SIMPLE = 1, MODE_REALISTIC = 2, MODE_DEBUG = 3;

    /** What the renderer is told (a byte of the WEATHER frame): no fog, fog while the weather is clear, fog in any weather. */
    static final int FOG_NONE = 0, FOG_CLEAR = 1, FOG_FORCED = 2;

    /** Overworld clock in a day (0 is sunrise): no fog starts from DAY_START until DAY_END, and fog ends at DAY_START. */
    private static final long DAY = 24000L, DAY_START = 4000L, DAY_END = 10000L;
    /** The longest one fog lasts, in game ticks (sleeping does not count them: the clock jumps, the game time does not). */
    private static final long MAX_TICKS = 4000L;

    enum Category {
        /** Fog may start here, and stays. */
        ALLOWED,
        /** Fog clears here: dry land (desert, badlands, savanna) and snowy or icy land except mountains. */
        CLEARS,
        /** Underground: the fog is left as it is. */
        NEUTRAL
    }

    // The common tags that Fabric API (and NeoForge) give the biomes; a server without them leaves them empty, and the biome data decides alone.
    // 1.20.1 PORT: Fabric API's convention tags v1 names (26.3 uses v2: is_cave, is_dry/overworld, ...). climate_dry also holds the nether, which has no fog weather.
    private static final TagKey<Biome> CAVE = tag("c", "caves");
    private static final TagKey<Biome> UNDERGROUND = tag("c", "underground");
    private static final TagKey<Biome> DRY_OVERWORLD = tag("c", "climate_dry");
    private static final TagKey<Biome> MOUNTAIN = tag("c", "mountain");
    private static final TagKey<Biome> VANILLA_MOUNTAIN = tag("minecraft", "is_mountain");
    private static final TagKey<Biome> SNOWY = tag("c", "snowy");
    private static final TagKey<Biome> ICY = tag("c", "icy");
    private static final TagKey<Biome> AQUATIC_ICY = tag("c", "aquatic_icy");
    /** Below this base temperature Minecraft lets snow fall at sea level: snowy land for biomes without the tags. */
    private static final float SNOW_TEMPERATURE = 0.15f;

    private static boolean active;
    /** The game time (Level.getGameTime) when the fog started. */
    private static long startTick;
    /** Whether it rained when last seen in the overworld; null when there is nothing to compare with (just joined, or just back in the overworld). */
    private static Boolean wasRaining;
    /** During this rain, rain (not snow) fell where the player was. */
    private static boolean rainFellHere;
    private static boolean inWorld;

    private FogWeather() {
    }

    private static TagKey<Biome> tag(String namespace, String path) {
        return TagKey.create(Registries.BIOME, new ResourceLocation(namespace, path));
    }

    /** What the renderer should show now (FOG_*): only in the overworld, whose sky has the weather. */
    static int state(ClientLevel level) {
        if (level.dimension() != Level.OVERWORLD) {
            return FOG_NONE;
        }
        if (TmcgiSettings.fogMode == MODE_DEBUG) {
            return FOG_FORCED;
        }
        return active && TmcgiSettings.fogMode != MODE_OFF ? FOG_CLEAR : FOG_NONE;
    }

    static Category classify(Holder<Biome> holder) {
        if (holder.is(CAVE) || holder.is(UNDERGROUND)) {
            return Category.NEUTRAL;
        }
        Biome biome = holder.value();
        if (holder.is(DRY_OVERWORLD) || !biome.hasPrecipitation()) {
            return Category.CLEARS;
        }
        // Mountains keep the fog, snowy ones too.
        if (holder.is(MOUNTAIN) || holder.is(VANILLA_MOUNTAIN)) {
            return Category.ALLOWED;
        }
        if (holder.is(SNOWY) || holder.is(ICY) || holder.is(AQUATIC_ICY) || biome.getBaseTemperature() < SNOW_TEMPERATURE) {
            return Category.CLEARS;
        }
        return Category.ALLOWED;
    }

    /** Every client tick. */
    static void tick(Minecraft minecraft) {
        ClientLevel level = minecraft.level;
        if (level == null || minecraft.player == null) {
            // Out of the world: what was seen there means nothing for the next one.
            if (inWorld) {
                inWorld = false;
                active = false;
                wasRaining = null;
                rainFellHere = false;
            }
            return;
        }
        inWorld = true;
        int mode = TmcgiSettings.fogMode;
        if (mode == MODE_OFF || mode == MODE_DEBUG) {
            // Debug needs no state: state() forces the fog.
            end(mode == MODE_OFF ? "fog weather switched off" : "debug mode forces fog");
            wasRaining = null;
            return;
        }
        if (level.dimension() != Level.OVERWORLD) {
            // The other dimensions say nothing about the overworld's rain: compare afresh when back.
            wasRaining = null;
            return;
        }
        long time = Math.floorMod(level.getDayTime(), DAY);
        boolean daytime = time >= DAY_START && time < DAY_END;
        boolean raining = level.isRaining();
        BlockPos pos = minecraft.player.blockPosition();
        Category here = classify(level.getBiome(pos));

        if (raining && level.getBiome(pos).value().getPrecipitationAt(pos) == Biome.Precipitation.RAIN) {
            rainFellHere = true;
        }
        if (active) {
            if (raining) {
                end("rain");
            } else if (daytime) {
                end("daytime");
            } else if (level.getGameTime() - startTick >= MAX_TICKS) {
                end(MAX_TICKS + " ticks");
            } else if (mode == MODE_REALISTIC && here == Category.CLEARS) {
                end("biome where fog clears");
            }
        }
        // The rain stopped (sleeping through it stops it too).
        if (Boolean.TRUE.equals(wasRaining) && !raining) {
            boolean rainedHere = rainFellHere;
            rainFellHere = false;
            if (daytime) {
                TmcgiUeBridgeClient.LOGGER.info("Rain stopped at clock {}: no fog in the daytime", time);
            } else if (mode == MODE_REALISTIC && (!rainedHere || here == Category.CLEARS)) {
                TmcgiUeBridgeClient.LOGGER.info("Rain stopped: no fog here ({})", !rainedHere ? "no rain fell here" : "biome where fog clears");
            } else if (ThreadLocalRandom.current().nextInt(100) < TmcgiSettings.fogChance) {
                start(level.getGameTime(), "rain stopped at clock " + time);
            } else {
                TmcgiUeBridgeClient.LOGGER.info("Rain stopped: no fog this time ({}% chance)", TmcgiSettings.fogChance);
            }
        }
        if (!raining) {
            rainFellHere = false;
        }
        wasRaining = raining;
    }

    private static void start(long gameTime, String why) {
        if (!active) {
            TmcgiUeBridgeClient.LOGGER.info("Fog weather starts ({})", why);
            startTick = gameTime;
        }
        active = true;
    }

    private static void end(String why) {
        if (active) {
            TmcgiUeBridgeClient.LOGGER.info("Fog weather ends ({})", why);
        }
        active = false;
    }
}
