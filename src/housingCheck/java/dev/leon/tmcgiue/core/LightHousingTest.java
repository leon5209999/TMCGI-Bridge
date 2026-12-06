package dev.leon.tmcgiue.core;

import dev.leon.tmcgiue.api.Light;
import dev.leon.tmcgiue.api.Material;
import dev.leon.tmcgiue.api.Mesh;
import dev.leon.tmcgiue.api.Model;
import java.io.StringWriter;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.WriterAppender;
import org.apache.logging.log4j.core.layout.PatternLayout;

/** Standalone core regression check; exercises the records consumed by the renderer. */
public final class LightHousingTest implements ModelStore.Host {
    private final List<Integer> parts = new ArrayList<>();

    public static void main(String[] args) {
        new LightHousingTest().run();
    }

    private void run() {
        Mesh mesh = new Mesh().quad(Mesh.NO_TEXTURE, new float[20]).line(0, 0, 0, 1, 1, 1, -1);
        Model shade = ModelStore.INSTANCE.model("fixture", "shade").mesh(mesh).at(10, 20, 30);
        Light lamp = LightStore.INSTANCE.light("fixture", "lamp").at(2, 3, 4);
        opaqueShadow(true);
        lamp.attachToModel(shade, 1, -2, 3);
        position(11, 18, 33);
        opaqueShadow(false);
        shade.at(-5, 4, 8);
        position(-4, 2, 11);
        shade.visible(false);
        frame(0);
        shade.visible(true);
        position(-4, 2, 11);

        Light spare = LightStore.INSTANCE.light("fixture", "spare").attachToModel(shade, 0, 0, 0).visible(false);
        lamp.attachToEntity(42);
        position(102, 203, 304);
        opaqueShadow(false);
        spare.remove();
        opaqueShadow(true);
        spare.attachToModel(shade, 0, 0, 0); // A stale light cannot claim a housing.
        opaqueShadow(true);
        lamp.attachToModel(shade, 0, 0, 0);
        try {
            lamp.attachToModel(ModelStore.INSTANCE.model("other", "shade"), 0, 0, 0);
            throw new AssertionError("foreign model accepted");
        } catch (IllegalArgumentException expected) {
            position(-5, 4, 8);
        }

        StringWriter messages = new StringWriter();
        Logger logger = (Logger) LogManager.getLogger(Log.LOGGER.getName());
        var sink = WriterAppender.newBuilder().setName("housingTest").setTarget(messages)
            .setLayout(PatternLayout.newBuilder().withPattern("%level %msg%n").build()).build();
        sink.start();
        var previousLevel = logger.getLevel();
        org.apache.logging.log4j.core.config.Configurator.setLevel(logger.getName(), org.apache.logging.log4j.Level.WARN);
        logger.addAppender(sink);
        try {
            shade.castShadow(true);
            opaqueShadow(true);
            shade.material(Material.GUIDE);
            opaqueShadow(false);
            shade.material(Material.OPAQUE);
            lamp.attachToModel(null, 99, 99, 99);
            position(2, 3, 4);
            lamp.attachToModel(shade, 0, 0, 0);
            shade.castShadow(true);
            opaqueShadow(true);
            long warnings = messages.toString().lines().filter(s -> s.contains(
                "WARN [TMCGI API] event=light_housing_shadow translator=fixture model=shade")).count();
            check(warnings == 1, "expected one warning, got " + warnings + ": " + messages + " via " + Log.LOGGER.getClass());
        } finally {
            logger.removeAppender(sink);
            org.apache.logging.log4j.core.config.Configurator.setLevel(logger.getName(), previousLevel);
            sink.stop();
        }
        shade.remove();
        frame(0);
        Model replacement = ModelStore.INSTANCE.model("fixture", "shade").mesh(mesh).at(7, 8, 9);
        frame(0);
        opaqueShadow(true);
        lamp.attachToModel(replacement, 1, 1, 1);
        position(8, 9, 10);
        lamp.attachToModel(null, 0, 0, 0);
        opaqueShadow(true);
        replacement.castShadow(false);
        lamp.attachToModel(replacement, 0, 0, 0).remove();
        opaqueShadow(false);
    }

    private ByteBuffer frame(int count) {
        byte[] bytes = LightStore.INSTANCE.frame(0, 0, 0, id -> id == 42 ? new double[]{100, 200, 300} : null, t -> true, 1);
        if (bytes == null) {
            check(count == 0, "missing lights frame");
            return null;
        }
        ByteBuffer b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        check(b.getInt() == bytes.length - 4 && b.get() == BridgeProtocol.API_LIGHTS, "frame header");
        check(b.getShort() == count, "light count");
        return b;
    }

    private void position(double x, double y, double z) {
        ByteBuffer b = frame(1);
        b.position(b.position() + 6); // id, kind, shadow flags
        check(b.getDouble() == x && b.getDouble() == y && b.getDouble() == z, "light coordinates");
    }

    private void opaqueShadow(boolean expected) {
        parts.clear();
        ModelStore.INSTANCE.emit(this, this, 0, 0, 0, t -> true);
        check(parts.size() == 2, "expected quad and line");
        check(((parts.get(0) & 0x200) == 0) == expected, "quad shadow flag");
        check((parts.get(1) & (0x200 | ModelStore.FLAG_LINE)) == (0x200 | ModelStore.FLAG_LINE), "line shadow flag");
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    public int texture(String name) { return -1; }
    public int frames(int texture) { return 1; }
    public int defineShape(int existing, int quads, float[] data, int[] colors, int flags, float x, float y, float z) { return 1; }
    public void beginObject(int id) {}
    public void part(long source, int shape, int texture, int flags, int color, float[] matrix) { parts.add(flags); }
}
