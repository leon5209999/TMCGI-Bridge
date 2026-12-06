package dev.leon.tmcgi.litematica;

import dev.leon.tmcgiue.api.Mesh;
import dev.leon.tmcgiue.api.Translator;
import net.minecraft.core.BlockPos;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Mirrors Litematica's world-space boxes even while its own overlay pass is hidden. */
final class SelectionOutlines {
    private final List<Outline> displayed = new ArrayList<>();
    private Access access;
    private boolean incompatible;

    void update(Translator translator, boolean visible) {
        List<Outline> wanted = new ArrayList<>();
        if (visible && !incompatible) {
            try {
                if (access == null) access = new Access();
                access.collect(wanted);
            } catch (ReflectiveOperationException | RuntimeException e) {
                incompatible = true;
                wanted.clear();
                LitematicaTranslator.warnOnce("outlines", "Cannot read Litematica's selection outlines", e);
            }
        }
        for (int i = 0; i < wanted.size(); i++) {
            Outline box = wanted.get(i);
            if (i < displayed.size() && box.equals(displayed.get(i))) continue;
            translator.model("outline/" + i).mesh(box.mesh()).at(box.minX, box.minY, box.minZ);
            if (i == displayed.size()) displayed.add(box);
            else displayed.set(i, box);
        }
        while (displayed.size() > wanted.size()) {
            int last = displayed.size() - 1;
            translator.model("outline/" + last).remove();
            displayed.remove(last);
        }
    }

    private record Outline(int minX, int minY, int minZ, int dx, int dy, int dz, int color, boolean axes) {
        Mesh mesh() {
            if (!axes) return new Mesh().box(0, 0, 0, dx, dy, dz, color);
            Mesh mesh = new Mesh();
            for (int i = 0; i <= 1; i++) {
                for (int j = 0; j <= 1; j++) {
                    mesh.line(0, i * dy, j * dz, dx, i * dy, j * dz, 0xFFFF4040);
                    mesh.line(i * dx, 0, j * dz, i * dx, dy, j * dz, 0xFF40FF40);
                    mesh.line(i * dx, j * dy, 0, i * dx, j * dy, dz, 0xFF4040FF);
                }
            }
            return mesh;
        }
    }

    private static final class Access {
        private static Class<?> type(String path) throws ClassNotFoundException {
            return Class.forName("fi.dy.masa.litematica." + path);
        }

        private final Class<?> visuals = type("config.Configs$Visuals");
        private final Class<?> data = type("data.DataManager");
        private final Class<?> placement = type("schematic.placement.SchematicPlacement");
        private final Class<?> area = type("selection.AreaSelection");
        private final Method first = type("selection.Box").getMethod("getPos1");
        private final Method second = type("selection.Box").getMethod("getPos2");
        private final Object overlay = type("render.OverlayRenderer").getMethod("getInstance").invoke(null);
        private final Field placements = overlay.getClass().getDeclaredField("placements");
        private final Object areaOption = option("ENABLE_AREA_SELECTION_RENDERING");
        private final Object placementOption = option("ENABLE_PLACEMENT_BOXES_RENDERING");
        private final Object enclosingOption = option("RENDER_PLACEMENT_ENCLOSING_BOX");
        private final Method enabled = Class.forName("fi.dy.masa.malilib.config.options.ConfigBoolean").getMethod("getBooleanValue");
        private final Method selectionManager = data.getMethod("getSelectionManager");
        private final Method current = selectionManager.getReturnType().getMethod("getCurrentSelection");
        private final Method selectedBox = area.getMethod("getSelectedSubRegionBox");
        private final Method areaBoxes = area.getMethod("getAllSubRegionBoxes");
        private final Method manager = data.getMethod("getSchematicPlacementManager");
        private final Method selected = manager.getReturnType().getMethod("getSelectedSchematicPlacement");
        private final Method region = placement.getMethod("getSelectedSubRegionName");
        private final Method selectedRegion = placement.getMethod("getSelectedSubRegionPlacement");
        private final Method tint = placement.getMethod("getBoxesBBColor");
        private final Method argb = tint.getReturnType().getMethod("toVanillaArgb");
        private final Method showEnclosing = placement.getMethod("shouldRenderEnclosingBox");
        private final Method enclosing = placement.getMethod("getEclosingBox");

        Access() throws ReflectiveOperationException {
            placements.setAccessible(true);
        }

        private Object option(String name) throws ReflectiveOperationException {
            return visuals.getField(name).get(null);
        }

        void collect(List<Outline> boxes) throws ReflectiveOperationException {
            if ((boolean) enabled.invoke(areaOption)) {
                Object selection = current.invoke(selectionManager.invoke(null));
                if (selection != null) {
                    Object active = selectedBox.invoke(selection);
                    for (Object box : (List<?>) areaBoxes.invoke(selection)) {
                        add(boxes, box, 0xFFFFFFFF, box == active);
                    }
                }
            }
            if (!(boolean) enabled.invoke(placementOption)) return;
            Object active = selected.invoke(manager.invoke(null));
            boolean includeEnclosing = (boolean) enabled.invoke(enclosingOption);
            for (var entry : ((Map<?, ?>) placements.get(overlay)).entrySet()) {
                Object owner = entry.getKey();
                int color = (int) argb.invoke(tint.invoke(owner));
                Object activeName = region.invoke(owner);
                boolean allSelected = selectedRegion.invoke(owner) == null;
                for (var sub : ((Map<?, ?>) entry.getValue()).entrySet()) {
                    boolean highlight = owner == active && (allSelected || sub.getKey().equals(activeName));
                    add(boxes, sub.getValue(), highlight ? 0xFF16FFFF : color, false);
                }
                if (includeEnclosing && (boolean) showEnclosing.invoke(owner)) {
                    add(boxes, enclosing.invoke(owner), color, false);
                }
            }
        }

        private void add(List<Outline> boxes, Object box, int color, boolean axes) throws ReflectiveOperationException {
            if (box == null) return;
            BlockPos a = (BlockPos) first.invoke(box);
            BlockPos b = (BlockPos) second.invoke(box);
            if (a == null) a = b;
            if (a == null) return;
            if (b == null) b = a;
            int x = Math.min(a.getX(), b.getX());
            int y = Math.min(a.getY(), b.getY());
            int z = Math.min(a.getZ(), b.getZ());
            boxes.add(new Outline(x, y, z, Math.max(a.getX(), b.getX()) - x + 1,
                Math.max(a.getY(), b.getY()) - y + 1, Math.max(a.getZ(), b.getZ()) - z + 1, color, axes));
        }
    }
}
