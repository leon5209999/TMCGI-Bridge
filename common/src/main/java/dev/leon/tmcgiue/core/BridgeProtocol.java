package dev.leon.tmcgiue.core;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.Deflater;

/**
 * The frames sent to the renderer. Everything is little endian. A frame is an int32 length (of the type byte and the payload),
 * a type byte and the payload.
 *
 * HELLO 1: int32 version (frozen at 4), uint16 length + UTF-8 text, then three strings (uint16 length + UTF-8): this mod's version, the lowest renderer version it
 *   works with, and the renderer version from which on it does not (x.x.x, see BridgeVersion).
 * SECTION 2: int32 chunk x, int32 section y, int32 chunk z, int32 revision, uint16 palette size, the palette as uint16 length + UTF-8
 *   block state strings, uint32 compressed size, and the zlib compressed indices: 18 x 18 x 18 uint16, a block section with a one block
 *   border from its neighbours, index ((y + 1) * 18 + (z + 1)) * 18 + (x + 1) for x, y, z in -1..16 (Minecraft axes). Palette entry 0 is air.
 *   Then the colours the world gives its blocks (the biome's grass, leaves, water): uint32 count, uint32 compressed size and, zlib compressed, per entry uint16 block
 *   index x + 16 z + 256 y (0..15 inside the section), uint8 tint index and the colour as R G B bytes. Only blocks whose model has quads with such a tint.
 * SECTION_REMOVE 3: int32 chunk x, int32 section y, int32 chunk z. Then (left out by an older bridge) uint8 why it is not sent: 0 not said, EMPTY_AIR nothing but air,
 *   EMPTY_BURIED all of it and every block touching its sides from outside full opaque cubes.
 * POSE 4: double x, y, z (camera), float forward x, y, z, float up x, y, z, float vertical field of view in degrees,
 *   int64 world clock ticks, uint32 frame number. Minecraft axes: x east, y up, z south. Then the camera's bobbing, in the camera's own axes the renderer's way
 *   (x forward, y right, z up): float forward x, y, z, float up x, y, z, float offset x, y, z (blocks); none is 1 0 0, 0 0 1, 0 0 0.
 *   Then double the time the camera was sampled (seconds), and float the water surface over the camera (Minecraft's y; NaN for none).
 * CHUNK_REMOVE 5: int32 chunk x, int32 chunk z.
 * CLEAR 6: no payload. Forget everything.
 */
public final class BridgeProtocol {
    /**
     * 2: ENTITIES records carry a part key. 3: later 0.3.0 frames. 4, frozen: which mod works with which renderer is decided by the
     * x.x.x version ranges in HELLO (BridgeVersion); 4 only keeps renderers from before that, which want exactly 3, from taking a mod they cannot check.
     */
    public static final int VERSION = 4;
    public static final int GRID = 18;
    public static final int HELLO = 1;
    public static final int SECTION = 2;
    public static final int SECTION_REMOVE = 3;
    public static final int EMPTY_AIR = 1;
    public static final int EMPTY_BURIED = 2;
    public static final int POSE = 4;
    public static final int CHUNK_REMOVE = 5;
    public static final int CLEAR = 6;
    /** UI 7: int32 width, int32 height, width * height * 4 bytes of straight alpha RGBA, top row first: the interface without the world. */
    public static final int UI = 7;
    public static final int CURSOR = 8;
    public static final int RESOLUTION = 9;
    /** CUBE 10: an entity model cube's shape, sent once, see EntityCapture. */
    public static final int CUBE = 10;
    /** TEXTURE 11: an entity texture with its _n and _s images, sent once, see EntityCapture. */
    public static final int TEXTURE = 11;
    /**
     * ENTITIES 12: double camera x, y, z, int32 count, per cube (76 bytes, see core.EntityRecords): int32 entity id, part key (what the part is: the renderer keeps
     * one component per entity and part key), cube id, texture id (-1 none), flags, ARGB colour, overlay
     * (Minecraft's packed overlay coordinates: low 16 bits u, high 16 bits v; hurt is v 3, white flash progress is u), then 12 floats, the cube's transform relative to the camera (3 x 4 matrix, column major: three columns, then translation).
     */
    public static final int ENTITIES = 12;
    /**
     * WEATHER 13: float rain level, float thunder level, both 0 to 1 as Minecraft draws them (thunder is already scaled by rain), a byte that is 1 when what falls at the
     * camera is snow, and a byte for fog weather (FogWeather.FOG_*): 0 none, 1 fog while the weather is clear, 2 fog in any weather (debug).
     */
    public static final int WEATHER = 13;
    /** LIGHTNING 14: double x, y, z where a bolt struck (Minecraft coordinates), int64 seed (the bolt entity's id). */
    public static final int LIGHTNING = 14;
    /**
     * EMISSION 15: uint16 count, per block state that gives light: uint16 length + UTF-8 block state string (as in SECTION), uint8 light level
     * (1 to 15, Minecraft's own), uint8 flags (bit 0: a full opaque cube, bit 1: the colour below is meaningful), uint8 red, green, blue: the colour of the
     * light, from the block's texture (see EmitterColor). Sent before the first SECTION that has the state.
     */
    public static final int EMISSION = 15;
    /** BLOCK_LIGHT 16: float red, green, blue: the tint Minecraft gives the light of blocks in the dimension the camera is in. */
    public static final int BLOCK_LIGHT = 16;
    /**
     * HEIGHTMAP 17: int32 chunk x, int32 chunk z, int32 the lowest block y of the world, then 16 x 16 int16: the height of each column (index z * 16 + x),
     * Minecraft's MOTION_BLOCKING height map (y of the first free block above the highest block that stops motion). What the rain hits. Then (left out by an older
     * bridge) 16 x 16 int16 the same without fluids: y of the first free block above the highest block that stops motion, going down through water (and lava) that
     * fills the column, so the rock over an underwater cave or under an overhang shows where the first height map has the water's surface.
     */
    public static final int HEIGHTMAP = 17;
    /**
     * BLOCK_TEXTURE 18: uint16 length + UTF-8 texture name ("block/stone", or "mymod:block/thing" for the namespaces other than minecraft), uint32 size + the png
     * file as the resource packs have it, uint32 size + its .mcmeta text (0 when there is none), uint32 size + the png of its labPBR normal map (_n, 0 when there
     * is none), uint32 size + the png of its specular map (_s). Sent once, ahead of the first BLOCK_MODEL that uses it.
     */
    public static final int BLOCK_TEXTURE = 18;
    /**
     * BLOCK_MODEL 19: a block state's baked model from Minecraft: uint16 length + UTF-8 block state string (as in SECTION), uint8 occlusion (bit per face in
     * Minecraft's order down, up, north, south, west, east: the state hides the neighbour's face there), uint16 box count and per box 6 float (min x y z, max
     * x y z; the shape, blocks 0..1), uint16 texture count and per texture uint16 length + UTF-8 name, uint16 quad count and per quad: int8 cull face (-1 none,
     * else a face as above), int8 tint index (-1 none), uint8 flags (bit 0: translucent), uint16 texture index, then 4 corners of 5 float: x y z (blocks 0..1,
     * Minecraft axes) and u v (0..1 inside the texture's first frame, v downwards). Sent once per state, ahead of the first SECTION that has it.
     */
    public static final int BLOCK_MODEL = 19;

    /**
     * PARTICLES 20: float64 camera x y z, int32 group count, per group: uint16 length + UTF-8 atlas name, uint8 translucent, int32 quad count, per quad
     * 4 corners of float x y z (blocks, relative to the camera) u v (in the atlas), int32 ARGB colour, float emission 0..1 (how much brighter than the world where it is the
     * particle makes itself: 0 for a particle that only takes the light around it, which the renderer's own lighting gives it). Latest only, see ParticleCapture.
     */
    public static final int PARTICLES = 20;

    /** ATLAS 21: uint16 length + UTF-8 atlas name, int32 width, int32 height, uint32 size + png. Sent once per atlas, ahead of the particles that use it. */
    public static final int ATLAS = 21;
    /** BLOCK_BREAK 23: int16 count, then per block int32 x, y, z of the block and a byte with the stage of the cracks (0 to 9): the blocks that are being broken. */
    public static final int BLOCK_BREAK = 23;
    /** SETTINGS 22: int16 count, then that many pairs of strings (int16 length, UTF-8 bytes): the key and the value of a renderer setting. */
    public static final int SETTINGS = 22;
    /**
     * LOD_PALETTE 24: uint16 count, per entry uint16 id, uint8 flags (bit 0: water), uint8 red, green, blue: the colour that a block state of the far terrain is drawn in.
     * Sent ahead of the first LOD_TILE that uses an entry (and again, all of it, after a new connection).
     */
    public static final int LOD_PALETTE = 24;
    /**
     * LOD_TILE 25: a square of far terrain, in cells: int32 cell size in blocks, int32 x, int32 z of its minimum corner (blocks), uint8 cells per side, uint8 flags (bit 0:
     * remove the tile, nothing follows), uint32 compressed size, then the zlib compressed cells, row by row (z, then x), each int16 ground y (the height of the top face of
     * the highest solid block, -32768 when there is no data), uint16 palette id of that block, int16 water y (the height of the water surface above it, -32768 when there is none).
     */
    public static final int LOD_TILE = 25;
    /**
     * LOD_VIEW 26: where the far terrain begins and ends: uint8 enabled (0 forgets all tiles), int32 chunk x, int32 chunk z of the camera, int32 radius in chunks of the world that
     * is sent as sections (the far terrain starts outside it), int32 radius in chunks that the far terrain reaches.
     */
    public static final int LOD_VIEW = 26;
    /**
     * LOD_TEXTURES 27: uint16 count, per entry uint16 palette id, uint8 red, green, blue of the tint of the top, the same for the sides, uint16 length + UTF-8 texture name of
     * the top (0 length: none), the same for the sides. The textures are sent before (BLOCK_TEXTURE). The near part of the far terrain is drawn with them.
     */
    public static final int LOD_TEXTURES = 27;
    /**
     * DYNAMIC_LIGHTS 28: the lights that move (DynamicLights): uint16 count, per light int32 entity id, float64 x, y, z (Minecraft's coordinates), uint8 light level (1 to 15),
     * uint8 flags (bit 0: the colour is given, else the renderer uses the dimension's tint), uint8 red, green, blue. Sent every frame while there are any, once empty after.
     */
    public static final int DYNAMIC_LIGHTS = 28;
    /**
     * TEXT_INPUT 29: int32 1 while one of Minecraft's text fields has the focus, then float x, y, width, height of the field as parts of the window. The renderer's window
     * turns the system's input method on for it (and opens its candidates there): what it composes and commits comes back as UeInput's PREEDIT and TEXT.
     */
    public static final int TEXT_INPUT = 29;
    /** WINDOW_MODE 30: int32 1 for fullscreen, 0 for a window. Minecraft's fullscreen key, for the renderer's window while that is the one the player uses. */
    public static final int WINDOW_MODE = 30;
    /**
     * WINDOW_FRONT 31: int32 1 when the player entered a world: the renderer's window comes to the front and takes the keyboard. 0 when the player left it, or the
     * renderer's window has just opened: it goes out of the way (minimized), so that Minecraft's own window shows the menus.
     */
    public static final int WINDOW_FRONT = 31;
    /** PERF 32: uint8 step of the performance recording (see PerfRecording), uint16 length + UTF-8 the folder the renderer writes its files to. */
    public static final int PERF = 32;
    /**
     * DIMENSION 33: uint16 length + UTF-8 the id of the dimension the camera is in (minecraft:overworld, minecraft:the_nether, minecraft:the_end, or another mod's). The
     * renderer shows that dimension's level, and drives the sky only in the overworld's. Sent when it changes, and once on each connection.
     */
    public static final int DIMENSION = 33;
    /**
     * OVERLAY 34 (the renderer's window as an overlay, RendererWindow): int32 flags (OVERLAY_SHOWN, OVERLAY_FOCUSED, OVERLAY_MINIMIZED), int64 Minecraft's window (its HWND on
     * Windows, its window number on macOS, 0 when not known), int32 x, y, width, height of its content area in SDL's window coordinates (points on macOS, top left of the
     * main screen as origin). The renderer's window lies over it. Sent when any of it changes, and once on each connection.
     */
    public static final int OVERLAY = 34;
    public static final int OVERLAY_SHOWN = 1;
    public static final int OVERLAY_FOCUSED = 2;
    public static final int OVERLAY_MINIMIZED = 4;
    /**
     * FAR_LIGHTS 35: the lights of the saved world, far away (FarLights). uint8 0: forget all of them, nothing follows. uint8 1: the lights of one region file (32 x 32 chunks),
     * in place of what it had: int32 region x, int32 region z, uint32 count, per light int32 x, int16 y, int32 z (the block, Minecraft's coordinates), uint8 light level (6 to 15),
     * uint8 flags (bit 0: a full opaque cube, bit 1: the colour is given, else the renderer uses the dimension's tint), uint8 red, green, blue.
     */
    public static final int FAR_LIGHTS = 35;
    /**
     * LOD_NAMES 36: answer to LOOK_REQUEST (the renderer's own far terrain): uint16 count, per block state uint16 length + UTF-8 its text as it was asked for,
     * int32 its LOD_PALETTE id (-1 for none: air, or a text that is no block state), uint8 kind (0 air, 1 solid, 2 water, 3 loose: plants and the like, which are not
     * ground), uint8 the light level it gives (0 to 15). The LOD_PALETTE and LOD_TEXTURES entries of the ids go first.
     */
    public static final int LOD_NAMES = 36;
    /**
     * FAR_WORLD 37: where the renderer reads the far terrain from: uint8 enabled, uint16 length + UTF-8 the dimension, uint16 length + UTF-8 the absolute path of
     * its folder of region files (r.x.z.mca), int32 the lowest block y, int32 the height of the world. Only a world of this computer (the integrated server) has one.
     */
    public static final int FAR_WORLD = 37;
    /** Sent by the renderer: LOOK_REQUEST 0x98: uint16 count, per block state uint16 length + UTF-8 (name[key=value,...]). Answered with LOD_NAMES. */
    public static final int LOOK_REQUEST = 0x98;
    /**
     * Sent by the renderer: GEN_REQUEST 0x99 ("allow terrain preloading"): the chunks the far terrain lacks, which Minecraft's own chunk system is to generate (ChunkPreloader).
     * uint16 length + UTF-8 the dimension, uint32 count, per chunk int32 x, int32 z (chunk coordinates), the most wanted first. It replaces the chunks that were asked for before and
     * not started yet (count 0: forget them); chunks that are being generated go on. Answered with GEN_STATE.
     */
    public static final int GEN_REQUEST = 0x99;
    /**
     * GEN_STATE 38: what became of the chunks of a GEN_REQUEST: uint16 length + UTF-8 the dimension, uint8 kind, uint32 count, per chunk int32 x, int32 z.
     * Kind 0: generated and written to the region file (the renderer reads it again), 1: could not be (outside the world border, or it failed), 2: it is loaded in the game at the moment
     * and not in the file yet (the renderer asks again later), 3: the mod does not generate (not a world of this computer, or the setting is off; count 0, no more requests until the world changes).
     */
    public static final int GEN_STATE = 38;
    public static final int GEN_DONE = 0, GEN_FAILED = 1, GEN_LOADED = 2, GEN_UNAVAILABLE = 3;
    /** Sent by the renderer: BIOME_REQUEST 0x9A: uint16 count, per biome uint16 length + UTF-8 its id (minecraft:plains). Answered with BIOME_COLORS. */
    public static final int BIOME_REQUEST = 0x9A;
    /**
     * BIOME_COLORS 39: answer to BIOME_REQUEST: uint16 count, per biome uint16 length + UTF-8 its id as it was asked for, uint8 known (0: this game has no such biome, the
     * colours are the plains'), then the colours Minecraft multiplies into grass, foliage (leaves, vines) and water there, as the near terrain gets them (BiomeColors' resolvers),
     * each uint8 red, green, blue.
     */
    public static final int BIOME_COLORS = 39;
    /**
     * SAVE_FORMAT 47 (SaveFormat): how the chunks in the region files are written, before the first FAR_WORLD of a connection. uint8 count of layouts, the oldest first (the first from 0),
     * per layout int32 the data version it starts at, uint8 biome bits (0 to 4: a section has 2^bits biomes along each axis), uint8 flags (1: a packed index goes on into the next
     * long); then uint16 count of names, per name uint16 length + UTF-8 the name in the file, uint16 length + UTF-8 the one the renderer knows. A renderer without it reads the
     * layouts it has built in, and one that gets none does too.
     */
    public static final int SAVE_FORMAT = 47;
    /**
     * Where a frame (40, 41, 43, 45; since 0.3.1) says "quaternion", it is float32 x, y, z, w of a unit quaternion in Unreal's axes (x forward, y right, z up; Minecraft's x, z
     * and y): an FQuat as it is. What it turns points along +x when it is the identity.
     *
     * <p>API_LIGHTS 40: the translators' lights (core.LightStore), the nearest first: uint16 count, per light int32 id, uint8 kind (0 point, 1 spot, 2 area), uint8 flags (1 shadows),
     * float64 x, y, z (Minecraft's coordinates), float32 x 4 its turning (quaternion), uint8 red, green, blue (sRGB), float32 brightness (1 is a
     * level 15 block light), radius (blocks), inner and outer cone angle (degrees), width, height (blocks), flicker (0 to 1). Sent every frame while there are any,
     * once empty after.
     */
    public static final int API_LIGHTS = 40;
    /**
     * VIEWS 41: the translators' extra views (core.ViewStore), all of them every time one changes: uint16 count, per view int32 id, uint16 width, height, float32
     * rate (pictures a second, 0 paused), float64 x, y, z (Minecraft's coordinates), float32 x 4 the camera's turning (quaternion, see API_LIGHTS), float32 vertical field of view
     * (degrees), uint16 count of show flags, per flag a string (uint16 UTF-8 length and bytes) and uint8 on. A view that is no longer in the list is removed.
     * Then (0.3.0, after all views) per view in the same order its filter: uint8 mode (0 everything, 1 hide the listed, 2 only the listed), uint32 layer bits
     * (api.ViewFilter.Layer ordinals: 0 blocks, 1 far terrain, 2 entities, 3 block entities, 4 models and rig instances, 5 particles, 6 first-person hand), uint32
     * count + int32 entity ids (Minecraft's, block entities', translators' stand-in ids of models and rig instances).
     * Then (API v2, after the filters) per view in the same order: uint8 source (0 its own camera; a screen buffer, api.ScreenBuffer, read from the main picture:
     * 1 depth in 24 bits, 2 depth as grey, 3 mask), float32 far (blocks, the depth that maps to 1), uint8 through walls (mask), uint32 count + per mark int32 entity
     * id (as in the filter) and uint8 value 1 to 255. A screen buffer has no camera: its position, angles, field of view, show flags and filter are not used.
     */
    public static final int VIEWS = 41;
    /**
     * BLOCK_INFO 42 (0.3.0): what Minecraft says about a block state, so that the renderer need not guess from its name. Sent for every state the export deals with
     * (also those without a model: fluids), ahead of its BLOCK_MODEL and of the first SECTION that has it, and again for all of them when the translators' looks change.
     * uint16 length + UTF-8 block state string (as in SECTION), uint8 flags (INFO_*), uint8 light level it gives (0 to 15), uint8 block look (0 auto, 1 plain, 2 glass,
     * 3 hidden: api.BlockLook), uint8 glow level of the look (0 to 15, 255 the block's own), uint8 fluid kind (0 none, 1 water, 2 lava, 3 plain, 4 hidden: already
     * resolved from the fluid's tags and the translators' looks). With a fluid: uint16 length + UTF-8 the fluid's id (its still form, "minecraft:water"), uint8 level
     * (as the block's level property: 0 source, 1 to 7 flowing, 8 and up falling), uint8 fluid flags (FLUID_*), uint32 ARGB tint (when it does not depend on the world),
     * uint8 glow level (0 to 15), uint16 length + UTF-8 still texture, the same for the flowing texture (names as BLOCK_TEXTURE has them, sent before).
     */
    public static final int BLOCK_INFO = 42;
    public static final int INFO_CAN_OCCLUDE = 1, INFO_SOLID_RENDER = 2, INFO_SKYLIGHT_THROUGH = 4, INFO_LEAVES = 8, INFO_ICE = 16, INFO_GLASS = 32, INFO_CLIMBABLE = 64;
    /** FLUID_WORLD_TINT: the colour comes from the world (the biome): the SECTION's colours carry it with tint index FLUID_TINT_INDEX. */
    public static final int FLUID_TRANSLUCENT = 1, FLUID_WORLD_TINT = 2, FLUID_TAG_WATER = 4, FLUID_TAG_LAVA = 8;
    public static final int FLUID_TINT_INDEX = 127;
    public static final int FLUID_NONE = 0, FLUID_WATER = 1, FLUID_LAVA = 2, FLUID_PLAIN = 3, FLUID_HIDDEN = 4;
    /**
     * EFFECTS 43 (API v2): the translators' particle effects (core.EffectStore): uint16 count, per effect int32 id, uint8 flags (1 active: its emitters spawn,
     * 2 its definition follows), uint16 trigger count (when it changes the effect starts again), float64 x, y, z (Minecraft's coordinates), float32 x 4 its
     * turning (quaternion, see API_LIGHTS), float32 x 3 its scale (along its own Unreal axes). The definition replaces
     * the effect's emitters: uint8 count, per emitter int32 id (stable while the emitter lives: an emitter with the same id is changed in place, its particles stay),
     * uint8 blend (0 translucent, 1 additive), uint8 render type (0 sprites, 1 a ribbon), uint8 flags (1 simulated in world space), int32 texture (the renderer's
     * entity texture id, as TEXTURE sent it; -1 a soft dot; -2 the renderer's smoke flipbook, Effect.SMOKE), uint8 flipbook columns, uint8 rows (1, 1 one
     * picture), float32 spawn rate (a second), int32 burst (at each start), float32 soft edge (blocks, 0 off; API v3), uint16 float4 count, then the float4s: the interpreter's modules (header opcode, stage, parameter count, 0, then the parameters) in Minecraft's
     * units (blocks, seconds) and axes; the renderer converts them (see TMCGIEffectOps.hlsl). After the emitters the effect's light: uint8 0 none, or 1 and float32
     * r, g, b (0 to 1), brightness (1 a light level 15 block), radius (blocks), flash (seconds to fade out after each start, 0 steady), flicker (0 to 1), uint8
     * shadows; then float32 the reach: the effect's culling box goes this many blocks each way from its place (1 to 512, Effect.reach). Sent every frame while
     * there are any, once empty after.
     * An effect that is no longer listed is removed. The renderer forgets an effect's definition when it is removed; the mod sends it again whenever the effect was not
     * in the previous frame.
     */
    public static final int EFFECTS = 43;
    /**
     * CLOTH 45 (API v3): the translators' cloths (core.ClothStore), simulated by the renderer: uint16 count, per cloth int32 id, uint8 flags (1 shown, 2 casts a
     * shadow, 4 its definition follows, 8 start the simulation again from rest), float64 x, y, z (Minecraft's coordinates of its origin), float32 x 4 its
     * turning (quaternion, see API_LIGHTS), float32 wind x, y, z (blocks a second, Minecraft's axes), float32
     * the share of the renderer's weather wind. The definition (see ClothStore.ClothImpl.definition): texture, material (0 OPAQUE, 1 GUIDE, 2 GLASS), colour, glass
     * thickness, physics, the mesh (vertices in blocks in the cloth's own axes, Unreal's: x forward, y right, z up, its scale already in them; with u, v and freedom; triangles counter-clockwise seen from the
     * front) and the colliders. Sent every frame while there are any, once empty after. A cloth that is no longer listed is removed; the mod sends the definition
     * again whenever the cloth was not in the previous frame.
     */
    public static final int CLOTH = 45;

    /**
     * SCENE_QUERY 46 (API v4): a translator asks for the renderer's geometry (core.SceneQueryStore). Places are in Unreal's axes and centimetres from Minecraft's
     * world origin (x, z, y times 100). int32 query id, uint8 kind: 0 rays, 1 points, 2 cancel (nothing follows). Then uint32 options (1 entities are hit). For
     * rays: uint8 method (0 hardware ray tracing, 1 distance field and voxels), uint8 primary (0 the first hit, 1 penetrate), uint8 its most hits (0 not limited),
     * uint8 reflection (0 none, 1 specular, 2 diffuse), uint8 the most bounces, uint8 the reflections' method, uint8 snap entries to the block's face, uint8 the
     * most segments a ray returns (1 to 64), int64 seed. Then float64 x 3 an origin, int32 count, and per ray float32 x 3 its start (from the origin), x 3 its
     * direction (unit length) and its distance, or per point float32 x 3 (from the origin).
     */
    public static final int SCENE_QUERY = 46;
    /**
     * Sent by the renderer: SCENE_RESULT 0x9E: the answer to a SCENE_QUERY, in parts (each below the 1 MiB that the mod takes), in the order of the rays or points:
     * int32 query id, uint8 state (0 more parts follow; the last one: 1 done, 2 only these have results, 3 unavailable, 4 unsupported, 5 dropped), int32 the
     * renderer's frame number, int32 the index of the first result here, int32 count. Per ray uint8 its segments (0 to 64; 128 set: stopped by the most segments
     * or the budget), per segment uint8 bits (0 to 1 via: 0 origin, 1 through, 2 specular, 3 diffuse; 2 traced with the distance field; 3 entering; 4 snapped; 5 to
     * 7 kind: 0 nothing, 1 block, 2 fluid, 3 entity, 4 block entity, 5 far terrain, 6 other), uint8 the segment whose hit it starts at plus 1 (0 the ray's start),
     * float32 x 3 direction; unless the kind is 0: float32 distance, float32 x 3 the hit (from the query's origin), int16 x 3 the normal (times 32767), and for 1, 2
     * and 4 int32 x 3 the block's coordinates (Minecraft's x, y, z), for 3 int32 the entity's id. Per point uint8 valid, then if so float32 distance and int16 x 3 the
     * gradient (times 32767).
     */
    public static final int SCENE_RESULT = 0x9E;

    /** A SCENE_QUERY frame with room for size bytes behind the kind. */
    static ByteBuffer sceneQuery(int id, int kind, int size) {
        return frame(SCENE_QUERY, 5 + size).putInt(id).put((byte) kind);
    }

    static byte[] sceneQueryCancel(int id) {
        return sceneQuery(id, SceneQueryStore.KIND_CANCEL, 0).array();
    }

    /**
     * The translators' dynamic textures (TMCGI API v2, core.DynamicTextureStore): DYNAMIC_TEXTURE 44, uint8 kind, int32 the renderer's entity texture id (an id
     * of the TEXTURE frames, whose own frame for it carries no image and is to be ignored), then by kind:
     * 0 define: uint16 width, uint16 height, uint8 flags (1 linear filtering); the texture starts transparent black, and replaces what the id had (another size too);
     * 1 pixels: uint16 x, y, width, height, then width * height pixels row by row from the top, 4 bytes each, B G R A (sRGB, straight alpha);
     * 2 remove: the renderer lets go of the texture.
     * Urgent (ahead of the sections), and in order among themselves; the renderer takes a define for an id it has not seen a TEXTURE frame of yet.
     */
    public static final int DYNAMIC_TEXTURE = 44;
    public static final int DYN_DEFINE = 0, DYN_PIXELS = 1, DYN_REMOVE = 2, DYN_LINEAR = 1;

    /** Sent by the renderer: VIEW_MEMORY 0x9C, when it made a view's shared memory: int32 view id, int64 size, string (int32 UTF-8 length and bytes) its name, empty when it could not. */
    public static final int VIEW_MEMORY = 0x9C;
    /** Sent by the renderer: WINDOW 0x80: int32 width, int32 height of its window in pixels. */
    public static final int WINDOW = 0x80;
    /** Sent by the renderer: STATUS 0x91: int32 flags, see TmcgiSettings.STATUS_*. (0x81 to 0x87 are the input of the renderer's window, UeInput.) */
    public static final int STATUS = 0x91;
    /** Sent by the renderer: SECTIONS_HANDLED 0x92: int64 the SECTION frames of this connection it has taken in (handled or dropped as out of date). */
    public static final int SECTIONS_HANDLED = 0x92;
    /** Sent by the renderer: FRAME_RATES 0x93, twice a second: float32 the rate it draws at, float32 the rate with frame generation (0 without). */
    public static final int FRAME_RATES = 0x93;
    /** Sent by the renderer: FRAME_MEMORY 0x94, once per connection: int64 size, string the name of the shared memory its frames are in (see FrameShare), empty when it has none. */
    public static final int FRAME_MEMORY = 0x94;
    /** Sent by the renderer: PERF_STATE 0x95: uint8 the step of the performance recording it has done, uint8 flags, int32 length + UTF-8 text (see PerfRecording). */
    public static final int PERF_STATE = 0x95;
    /**
     * Sent by the renderer: LUTS 0x96, once per connection: the picture filters it has (TmcgiSettings.Lut). int32 count, per filter three strings (int32 UTF-8 length and
     * the bytes): its id, which the setting post.lut takes, its group and its name.
     */
    public static final int LUTS = 0x96;
    /**
     * Sent by the renderer's own window: PRESENTED 0x97, for each frame the GPU is done with: uint32 the frame number of the pose it was drawn with, float32 the milliseconds
     * from that pose's arrival to then (LatencyProbe).
     */
    public static final int PRESENTED = 0x97;
    /**
     * Sent by the renderer's own window while frame sync is on: POSE_TAKEN 0x9B, when its game thread has taken a pose of Minecraft's: uint32 the number of
     * that pose (the frame field of POSE; poses it skipped because a newer one was there count as taken). Minecraft's main thread waits for it before it starts
     * a frame (TmcgiUeBridgeClient.waitForRendererPose): the two threads are tied in a pipeline, the renderer's render thread and GPU are not.
     */
    public static final int POSE_TAKEN = 0x9B;
    /**
     * Sent by the renderer: CAPABILITIES 0x90 (0x81 to 0x85 are also UeInput's frames): the upscalers it can use here (TmcgiSettings.Upscaler). int32 count, per upscaler a string id and name, int32 count of its
     * quality modes and per mode a string id and name, the same for its frame generation multipliers. Then (left out by an older renderer) a string, its command line
     * arguments without frame generation, and per upscaler a string, those for its frame generation. Then (0.3.1) uint8 what scene queries can use (1 hardware ray
     * tracing, 2 the distance field and voxels); sent again when that changes. A string is an int32 UTF-8 byte length and the bytes.
     */
    public static final int CAPABILITIES = 0x90;

    private BridgeProtocol() {
    }

    /** A frame of this type with room for the payload: length and type written, the buffer at the payload's start (little endian). */
    public static ByteBuffer frame(int type, int payloadSize) {
        ByteBuffer buffer = ByteBuffer.allocate(4 + 1 + payloadSize).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putInt(1 + payloadSize);
        buffer.put((byte) type);
        return buffer;
    }

    public static byte[] hello(String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        int size = 4 + 2 + bytes.length;
        for (byte[] version : versions) {
            size += 2 + version.length;
        }
        ByteBuffer buffer = frame(HELLO, size);
        buffer.putInt(VERSION);
        buffer.putShort((short) bytes.length);
        buffer.put(bytes);
        for (byte[] version : versions) {
            buffer.putShort((short) version.length).put(version);
        }
        return buffer.array();
    }

    private static final byte[][] versions = {
        BridgeVersion.VERSION.getBytes(StandardCharsets.UTF_8), BridgeVersion.RENDERER_MIN.getBytes(StandardCharsets.UTF_8),
        BridgeVersion.RENDERER_BELOW.getBytes(StandardCharsets.UTF_8)};

    /**
     * Sent by the renderer: RENDERER_HELLO 0x9D, its answer to HELLO, before anything else: three strings (uint16 length + UTF-8) its version and the mod versions it
     * takes ([min, below)), then uint8 verdict: 0 they work together, 1 this mod is too old for the renderer, 2 too new, 3 the renderer is too old for this mod,
     * 4 too new. With a verdict other than 0 the renderer closes the connection.
     */
    public static final int RENDERER_HELLO = 0x9D;

    /** RESOLUTION 9: int32 width, int32 height that Minecraft draws at, which the frames it is shown should have. */
    public static byte[] resolution(int width, int height) {
        ByteBuffer buffer = frame(RESOLUTION, 8);
        buffer.putInt(width).putInt(height);
        return buffer.array();
    }

    /** CURSOR 8: int32, 1 when Minecraft holds the mouse (looking around in the world), 0 when it shows a pointer (a screen is open). */
    public static byte[] cursor(boolean grabbed) {
        ByteBuffer buffer = frame(CURSOR, 4);
        buffer.putInt(grabbed ? 1 : 0);
        return buffer.array();
    }

    public static byte[] ui(int width, int height, byte[] rgba) {
        ByteBuffer buffer = frame(UI, 8 + rgba.length);
        buffer.putInt(width).putInt(height);
        buffer.put(rgba);
        return buffer.array();
    }

    public static byte[] settings(java.util.Map<String, String> values) {
        java.io.ByteArrayOutputStream body = new java.io.ByteArrayOutputStream();
        ByteBuffer count = ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN);
        count.putShort((short) values.size());
        body.writeBytes(count.array());
        for (java.util.Map.Entry<String, String> entry : values.entrySet()) {
            for (String text : new String[] {entry.getKey(), entry.getValue()}) {
                byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
                ByteBuffer length = ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN);
                length.putShort((short) bytes.length);
                body.writeBytes(length.array());
                body.writeBytes(bytes);
            }
        }
        byte[] payload = body.toByteArray();
        ByteBuffer buffer = frame(SETTINGS, payload.length);
        buffer.put(payload);
        return buffer.array();
    }

    public static byte[] textInput(boolean on, float x, float y, float width, float height) {
        ByteBuffer buffer = frame(TEXT_INPUT, 4 + 16);
        buffer.putInt(on ? 1 : 0).putFloat(x).putFloat(y).putFloat(width).putFloat(height);
        return buffer.array();
    }

    public static byte[] windowMode(boolean fullscreen) {
        ByteBuffer buffer = frame(WINDOW_MODE, 4);
        buffer.putInt(fullscreen ? 1 : 0);
        return buffer.array();
    }

    public static byte[] perf(int step, String folder) {
        byte[] bytes = folder.getBytes(StandardCharsets.UTF_8);
        ByteBuffer buffer = frame(PERF, 1 + 2 + bytes.length);
        buffer.put((byte) step);
        buffer.putShort((short) bytes.length);
        buffer.put(bytes);
        return buffer.array();
    }

    public static byte[] dimension(String id) {
        byte[] bytes = id.getBytes(StandardCharsets.UTF_8);
        ByteBuffer buffer = frame(DIMENSION, 2 + bytes.length);
        buffer.putShort((short) bytes.length);
        buffer.put(bytes);
        return buffer.array();
    }

    public static byte[] overlay(int flags, long handle, int x, int y, int width, int height) {
        ByteBuffer buffer = frame(OVERLAY, 4 + 8 + 16);
        buffer.putInt(flags).putLong(handle).putInt(x).putInt(y).putInt(width).putInt(height);
        return buffer.array();
    }

    public static byte[] windowFront(boolean front) {
        ByteBuffer buffer = frame(WINDOW_FRONT, 4);
        buffer.putInt(front ? 1 : 0);
        return buffer.array();
    }

    public static byte[] dynamicLights(int[] ids, double[] positions, int[] levels, int[] colors, int count) {
        ByteBuffer buffer = frame(DYNAMIC_LIGHTS, 2 + count * 33);
        buffer.putShort((short) count);
        for (int i = 0; i < count; i++) {
            int color = colors[i];
            buffer.putInt(ids[i]).putDouble(positions[i * 3]).putDouble(positions[i * 3 + 1]).putDouble(positions[i * 3 + 2]).put((byte) levels[i]).put((byte) (color >= 0 ? 1 : 0))
                .put((byte) (color >> 16)).put((byte) (color >> 8)).put((byte) color);
        }
        return buffer.array();
    }

    public static byte[] blockBreak(int[] blocks, int count) {
        ByteBuffer buffer = frame(BLOCK_BREAK, 2 + count * 13);
        buffer.putShort((short) count);
        for (int i = 0; i < count; i++) {
            buffer.putInt(blocks[i * 4]).putInt(blocks[i * 4 + 1]).putInt(blocks[i * 4 + 2]).put((byte) blocks[i * 4 + 3]);
        }
        return buffer.array();
    }

    public static byte[] weather(float rain, float thunder, boolean snow, int fog) {
        return weather(rain, thunder, snow, fog, null);
    }

    /**
     * The WEATHER frame with the translators' overrides after the fog byte (left out when there are none): uint8 count, per value uint8 which (WeatherBlend.FOG ...)
     * and float32 the value (levels 0 to 1, the wind's direction in degrees).
     */
    public static byte[] weather(float rain, float thunder, boolean snow, int fog, float[] overrides) {
        int count = 0;
        if (overrides != null) {
            for (float value : overrides) {
                count += Float.isNaN(value) ? 0 : 1;
            }
        }
        ByteBuffer buffer = frame(WEATHER, 10 + (count > 0 ? 1 + count * 5 : 0));
        buffer.putFloat(rain).putFloat(thunder);
        buffer.put((byte) (snow ? 1 : 0));
        buffer.put((byte) fog);
        if (count > 0) {
            buffer.put((byte) count);
            for (int i = 0; i < overrides.length; i++) {
                if (!Float.isNaN(overrides[i])) {
                    buffer.put((byte) i).putFloat(overrides[i]);
                }
            }
        }
        return buffer.array();
    }

    public static byte[] dynamicTextureDefine(int id, int width, int height, boolean linear) {
        ByteBuffer buffer = frame(DYNAMIC_TEXTURE, 1 + 4 + 2 + 2 + 1);
        buffer.put((byte) DYN_DEFINE).putInt(id).putShort((short) width).putShort((short) height).put((byte) (linear ? DYN_LINEAR : 0));
        return buffer.array();
    }

    /** argb: the texture's pixels, row by row, textureWidth a row; the rectangle x, y, width, height goes out as BGRA. */
    public static byte[] dynamicTexturePixels(int id, int[] argb, int textureWidth, int x, int y, int width, int height) {
        ByteBuffer buffer = frame(DYNAMIC_TEXTURE, 1 + 4 + 8 + width * height * 4);
        buffer.put((byte) DYN_PIXELS).putInt(id).putShort((short) x).putShort((short) y).putShort((short) width).putShort((short) height);
        // Little endian: an ARGB int is written as the bytes B G R A.
        for (int row = 0; row < height; row++) {
            int start = (y + row) * textureWidth + x;
            for (int column = 0; column < width; column++) {
                buffer.putInt(argb[start + column]);
            }
        }
        return buffer.array();
    }

    public static byte[] dynamicTextureRemove(int id) {
        ByteBuffer buffer = frame(DYNAMIC_TEXTURE, 1 + 4);
        buffer.put((byte) DYN_REMOVE).putInt(id);
        return buffer.array();
    }

    public static byte[] lightning(double x, double y, double z, long seed) {
        ByteBuffer buffer = frame(LIGHTNING, 32);
        buffer.putDouble(x).putDouble(y).putDouble(z).putLong(seed);
        return buffer.array();
    }

    public static byte[] farLightsClear() {
        ByteBuffer buffer = frame(FAR_LIGHTS, 1);
        buffer.put((byte) 0);
        return buffer.array();
    }

    public static byte[] farLights(int regionX, int regionZ, int[] positions, int[] levels, int[] flags, int[] colors, int count) {
        ByteBuffer buffer = frame(FAR_LIGHTS, 1 + 12 + count * 15);
        buffer.put((byte) 1).putInt(regionX).putInt(regionZ).putInt(count);
        for (int i = 0; i < count; i++) {
            int color = colors[i];
            buffer.putInt(positions[i * 3]).putShort((short) positions[i * 3 + 1]).putInt(positions[i * 3 + 2]).put((byte) levels[i]).put((byte) flags[i])
                .put((byte) (color >> 16)).put((byte) (color >> 8)).put((byte) color);
        }
        return buffer.array();
    }

    public static byte[] emission(List<String> names, List<int[]> infos) {
        byte[][] encoded = new byte[names.size()][];
        int size = 2;
        for (int i = 0; i < encoded.length; i++) {
            encoded[i] = names.get(i).getBytes(StandardCharsets.UTF_8);
            size += 2 + encoded[i].length + 5;
        }
        ByteBuffer buffer = frame(EMISSION, size);
        buffer.putShort((short) encoded.length);
        for (int i = 0; i < encoded.length; i++) {
            buffer.putShort((short) encoded[i].length);
            buffer.put(encoded[i]);
            int[] info = infos.get(i);
            buffer.put((byte) info[0]).put((byte) info[1]).put((byte) (info[2] >> 16)).put((byte) (info[2] >> 8)).put((byte) info[2]);
        }
        return buffer.array();
    }

    public static byte[] blockTexture(String name, byte[] png, byte[] meta, byte[] normal, byte[] specular) {
        byte[] encoded = name.getBytes(StandardCharsets.UTF_8);
        ByteBuffer buffer = frame(BLOCK_TEXTURE, 2 + encoded.length + 4 + png.length + 4 + meta.length + 4 + normal.length + 4 + specular.length);
        buffer.putShort((short) encoded.length).put(encoded);
        buffer.putInt(png.length).put(png);
        buffer.putInt(meta.length).put(meta);
        // The labPBR maps of the texture (<name>_n.png, <name>_s.png as the resource packs have them), 0 bytes when there are none.
        buffer.putInt(normal.length).put(normal);
        buffer.putInt(specular.length).put(specular);
        return buffer.array();
    }

    /** Each quad is {cull, tint, flags, texture index, tint colour (ARGB, 0 when the biome decides it), then 4 x (x, y, z, u, v)}, each box {min x y z, max x y z}. */
    public static byte[] blockModel(String state, int occlusion, List<float[]> boxes, List<String> textures, List<float[]> quads) {
        byte[] name = state.getBytes(StandardCharsets.UTF_8);
        byte[][] encoded = new byte[textures.size()][];
        int size = 2 + name.length + 1 + 2 + boxes.size() * 24 + 2;
        for (int i = 0; i < encoded.length; i++) {
            encoded[i] = textures.get(i).getBytes(StandardCharsets.UTF_8);
            size += 2 + encoded[i].length;
        }
        int quadCount = Math.min(quads.size(), 0xFFFF);
        size += 2 + quadCount * (1 + 1 + 1 + 2 + 4 + 80);
        ByteBuffer buffer = frame(BLOCK_MODEL, size);
        buffer.putShort((short) name.length).put(name);
        buffer.put((byte) occlusion);
        buffer.putShort((short) boxes.size());
        for (float[] box : boxes) {
            for (float value : box) {
                buffer.putFloat(value);
            }
        }
        buffer.putShort((short) encoded.length);
        for (byte[] texture : encoded) {
            buffer.putShort((short) texture.length).put(texture);
        }
        buffer.putShort((short) quadCount);
        for (int i = 0; i < quadCount; i++) {
            float[] quad = quads.get(i);
            buffer.put((byte) quad[0]).put((byte) quad[1]).put((byte) quad[2]).putShort((short) quad[3]).putInt(quad[24] != 0 ? 0xFF000000 | (int) quad[25] : 0);
            for (int j = 4; j < 24; j++) {
                buffer.putFloat(quad[j]);
            }
        }
        return buffer.array();
    }

    /** The fluid part of BLOCK_INFO, null for a state without one. */
    public record FluidInfo(int kind, String id, int level, int flags, int tint, int glow, String still, String flowing) {
    }

    public static byte[] blockInfo(String state, int flags, int light, int look, int lookGlow, FluidInfo fluid) {
        byte[] name = state.getBytes(StandardCharsets.UTF_8);
        byte[] id = fluid == null ? null : fluid.id().getBytes(StandardCharsets.UTF_8);
        byte[] still = fluid == null ? null : fluid.still().getBytes(StandardCharsets.UTF_8);
        byte[] flowing = fluid == null ? null : fluid.flowing().getBytes(StandardCharsets.UTF_8);
        int size = 2 + name.length + 5 + (fluid == null ? 0 : 2 + id.length + 1 + 1 + 4 + 1 + 2 + still.length + 2 + flowing.length);
        ByteBuffer buffer = frame(BLOCK_INFO, size);
        buffer.putShort((short) name.length).put(name);
        buffer.put((byte) flags).put((byte) light).put((byte) look).put((byte) (lookGlow < 0 ? 255 : lookGlow)).put((byte) (fluid == null ? 0 : fluid.kind()));
        if (fluid != null) {
            buffer.putShort((short) id.length).put(id);
            buffer.put((byte) fluid.level()).put((byte) fluid.flags()).putInt(fluid.tint()).put((byte) fluid.glow());
            buffer.putShort((short) still.length).put(still);
            buffer.putShort((short) flowing.length).put(flowing);
        }
        return buffer.array();
    }

    public static byte[] blockLight(float red, float green, float blue) {
        ByteBuffer buffer = frame(BLOCK_LIGHT, 12);
        buffer.putFloat(red).putFloat(green).putFloat(blue);
        return buffer.array();
    }

    public static byte[] heightmap(int chunkX, int chunkZ, int minY, short[] heights) {
        ByteBuffer buffer = frame(HEIGHTMAP, 12 + heights.length * 2);
        buffer.putInt(chunkX).putInt(chunkZ).putInt(minY);
        for (short height : heights) {
            buffer.putShort(height);
        }
        return buffer.array();
    }

    /**
     * The cells of a tile, row by row: per cell uint8 segment count, int16 water y, then per segment (from the top down) int16 top y, int16 bottom y (-32768: it goes down as far
     * as what is next to it, always so for the last), uint16 palette id. The tile has flag bit 1 set and the size of the cells before compression in its header (see LOD_TILE).
     */
    public static byte[] lodTile(int cell, int x, int z, int cells, byte[] segs, short[] water, short[] top, short[] bottom, short[] id, int stride) {
        int rawSize = 0;
        for (int i = 0; i < cells * cells; i++) {
            rawSize += 3 + segs[i] * 6;
        }
        ByteBuffer raw = ByteBuffer.allocate(rawSize).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < cells * cells; i++) {
            raw.put(segs[i]).putShort(water[i]);
            for (int k = 0; k < segs[i]; k++) {
                raw.putShort(top[i * stride + k]).putShort(bottom[i * stride + k]).putShort(id[i * stride + k]);
            }
        }
        Deflater deflater = new Deflater(Deflater.BEST_SPEED);
        deflater.setInput(raw.array());
        deflater.finish();
        byte[] compressed = new byte[rawSize + 64];
        int compressedSize = deflater.deflate(compressed);
        deflater.end();
        ByteBuffer buffer = frame(LOD_TILE, 12 + 2 + 4 + 4 + compressedSize);
        buffer.putInt(cell).putInt(x).putInt(z).put((byte) cells).put((byte) 2).putInt(compressedSize).putInt(rawSize);
        buffer.put(compressed, 0, compressedSize);
        return buffer.array();
    }

    public static byte[] lodTileRemove(int cell, int x, int z, int cells) {
        ByteBuffer buffer = frame(LOD_TILE, 12 + 2 + 4);
        buffer.putInt(cell).putInt(x).putInt(z).put((byte) cells).put((byte) 1).putInt(0);
        return buffer.array();
    }

    public static byte[] farWorld(boolean enabled, String dimension, String folder, int minY, int height) {
        byte[] dim = dimension.getBytes(StandardCharsets.UTF_8);
        byte[] path = folder.getBytes(StandardCharsets.UTF_8);
        ByteBuffer buffer = frame(FAR_WORLD, 1 + 2 + dim.length + 2 + path.length + 8);
        buffer.put((byte) (enabled ? 1 : 0)).putShort((short) dim.length).put(dim).putShort((short) path.length).put(path).putInt(minY).putInt(height);
        return buffer.array();
    }

    /**
     * LOD_NAMES of names[from, to), each info {palette id, kind, light level, far light level (0: not a far light), flags (1 hides what is behind it, 2 has a colour),
     * 0xRRGGBB}. Per entry: uint16 length + UTF-8 name, int32 id, uint8 kind, uint8 light, uint8 far light, uint8 flags, uint8 r, g, b.
     */
    public static byte[] lodNames(List<String> names, List<int[]> infos, int from, int to) {
        byte[][] encoded = new byte[to - from][];
        int size = 2;
        for (int i = from; i < to; i++) {
            encoded[i - from] = names.get(i).getBytes(StandardCharsets.UTF_8);
            size += 2 + encoded[i - from].length + 11;
        }
        ByteBuffer buffer = frame(LOD_NAMES, size);
        buffer.putShort((short) (to - from));
        for (int i = from; i < to; i++) {
            byte[] name = encoded[i - from];
            int[] info = infos.get(i);
            int color = info.length > 5 ? info[5] : 0;
            buffer.putShort((short) name.length).put(name).putInt(info[0]).put((byte) info[1]).put((byte) info[2]).put((byte) (info.length > 3 ? info[3] : 0))
                .put((byte) (info.length > 4 ? info[4] : 0)).put((byte) (color >> 16)).put((byte) (color >> 8)).put((byte) color);
        }
        return buffer.array();
    }

    /** BIOME_COLORS of names[from, to), each colours {known (0 or 1), grass, foliage, water} (0xRRGGBB). */
    public static byte[] biomeColors(List<String> names, List<int[]> colors, int from, int to) {
        byte[][] encoded = new byte[to - from][];
        int size = 2;
        for (int i = from; i < to; i++) {
            encoded[i - from] = names.get(i).getBytes(StandardCharsets.UTF_8);
            size += 2 + encoded[i - from].length + 1 + 9;
        }
        ByteBuffer buffer = frame(BIOME_COLORS, size);
        buffer.putShort((short) (to - from));
        for (int i = from; i < to; i++) {
            byte[] name = encoded[i - from];
            int[] c = colors.get(i);
            buffer.putShort((short) name.length).put(name).put((byte) c[0]);
            for (int k = 1; k <= 3; k++) {
                buffer.put((byte) (c[k] >> 16)).put((byte) (c[k] >> 8)).put((byte) c[k]);
            }
        }
        return buffer.array();
    }

    /** SAVE_FORMAT of a table (SaveFormat). */
    public static byte[] saveFormat(List<SaveFormat.Layout> layouts, java.util.Map<String, String> names) {
        List<byte[]> texts = new java.util.ArrayList<>();
        int size = 1 + layouts.size() * 6 + 2;
        for (java.util.Map.Entry<String, String> name : names.entrySet()) {
            for (String text : List.of(name.getKey(), name.getValue())) {
                byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
                texts.add(bytes);
                size += 2 + bytes.length;
            }
        }
        ByteBuffer buffer = frame(SAVE_FORMAT, size);
        buffer.put((byte) layouts.size());
        for (SaveFormat.Layout layout : layouts) {
            buffer.putInt(layout.fromDataVersion()).put((byte) layout.biomeBits()).put((byte) (layout.spanning() ? 1 : 0));
        }
        buffer.putShort((short) names.size());
        for (byte[] text : texts) {
            buffer.putShort((short) text.length).put(text);
        }
        return buffer.array();
    }

    /** GEN_STATE of the chunks longs[from, to) (packed chunk positions: x in the low 32 bits, z in the high 32, as ChunkPos.pack does). */
    public static byte[] genState(String dimension, int kind, long[] chunks, int from, int to) {
        byte[] dim = dimension.getBytes(StandardCharsets.UTF_8);
        ByteBuffer buffer = frame(GEN_STATE, 2 + dim.length + 1 + 4 + (to - from) * 8);
        buffer.putShort((short) dim.length).put(dim).put((byte) kind).putInt(to - from);
        for (int i = from; i < to; i++) {
            buffer.putInt((int) chunks[i]).putInt((int) (chunks[i] >>> 32));
        }
        return buffer.array();
    }

    public static byte[] lodView(boolean enabled, int chunkX, int chunkZ, int sectionRadius, int lodRadius) {
        ByteBuffer buffer = frame(LOD_VIEW, 17);
        buffer.put((byte) (enabled ? 1 : 0)).putInt(chunkX).putInt(chunkZ).putInt(sectionRadius).putInt(lodRadius);
        return buffer.array();
    }

    public static byte[] clear() {
        return frame(CLEAR, 0).array();
    }

    public static byte[] sectionRemove(int chunkX, int sectionY, int chunkZ, int why) {
        ByteBuffer buffer = frame(SECTION_REMOVE, 13);
        buffer.putInt(chunkX).putInt(sectionY).putInt(chunkZ).put((byte) why);
        return buffer.array();
    }

    public static byte[] chunkRemove(int chunkX, int chunkZ) {
        ByteBuffer buffer = frame(CHUNK_REMOVE, 8);
        buffer.putInt(chunkX).putInt(chunkZ);
        return buffer.array();
    }

    public static byte[] pose(double x, double y, double z, float forwardX, float forwardY, float forwardZ,
                       float upX, float upY, float upZ, float fov, long clock, int frame, double sampleSeconds, float[] bobbing, float waterSurface) {
        ByteBuffer buffer = frame(POSE, 24 + 24 + 4 + 8 + 4 + 36 + 8 + 4);
        buffer.putDouble(x).putDouble(y).putDouble(z);
        buffer.putFloat(forwardX).putFloat(forwardY).putFloat(forwardZ);
        buffer.putFloat(upX).putFloat(upY).putFloat(upZ);
        buffer.putFloat(fov);
        buffer.putLong(clock);
        buffer.putInt(frame);
        for (float value : bobbing) {
            buffer.putFloat(value);
        }
        // When the camera was sampled, in seconds of a clock of Minecraft's own: the renderer's motion blur goes by the time between two poses' samples.
        buffer.putDouble(sampleSeconds);
        // The water surface over the camera (Minecraft's y, from its own fluid heights), NaN where the camera's column has no water at the eye or right below it.
        buffer.putFloat(waterSurface);
        return buffer.array();
    }

    public static byte[] section(int chunkX, int sectionY, int chunkZ, int revision, List<String> palette, short[] indices, int[] worldTints) {
        ByteBuffer raw = ByteBuffer.allocate(indices.length * 2).order(ByteOrder.LITTLE_ENDIAN);
        for (short index : indices) {
            raw.putShort(index);
        }
        Deflater deflater = new Deflater(Deflater.BEST_SPEED);
        deflater.setInput(raw.array());
        deflater.finish();
        byte[] compressed = new byte[raw.capacity() + 64];
        int compressedSize = deflater.deflate(compressed);
        deflater.end();

        byte[][] names = new byte[palette.size()][];
        int paletteBytes = 0;
        for (int i = 0; i < names.length; i++) {
            names[i] = palette.get(i).getBytes(StandardCharsets.UTF_8);
            paletteBytes += 2 + names[i].length;
        }
        // The world's tints: count, then per entry uint16 cell, uint8 tint index and the colour as three bytes R G B, zlib compressed.
        int tintCount = worldTints.length / 2;
        byte[] tintsCompressed = new byte[0];
        int tintsSize = 0;
        if (tintCount > 0) {
            ByteBuffer tints = ByteBuffer.allocate(tintCount * 6).order(ByteOrder.LITTLE_ENDIAN);
            for (int i = 0; i < tintCount; i++) {
                int key = worldTints[i * 2];
                int color = worldTints[i * 2 + 1];
                tints.putShort((short) (key >>> 8)).put((byte) key).put((byte) (color >> 16)).put((byte) (color >> 8)).put((byte) color);
            }
            Deflater tintDeflater = new Deflater(Deflater.BEST_SPEED);
            tintDeflater.setInput(tints.array());
            tintDeflater.finish();
            tintsCompressed = new byte[tints.capacity() + 64];
            tintsSize = tintDeflater.deflate(tintsCompressed);
            tintDeflater.end();
        }
        ByteBuffer buffer = frame(SECTION, 16 + 2 + paletteBytes + 4 + compressedSize + 8 + tintsSize);
        buffer.putInt(chunkX).putInt(sectionY).putInt(chunkZ).putInt(revision);
        buffer.putShort((short) names.length);
        for (byte[] name : names) {
            buffer.putShort((short) name.length);
            buffer.put(name);
        }
        buffer.putInt(compressedSize);
        buffer.put(compressed, 0, compressedSize);
        buffer.putInt(tintCount).putInt(tintsSize);
        buffer.put(tintsCompressed, 0, tintsSize);
        return buffer.array();
    }
}
