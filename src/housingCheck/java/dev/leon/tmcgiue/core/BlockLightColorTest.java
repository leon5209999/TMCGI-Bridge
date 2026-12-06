package dev.leon.tmcgiue.core;

import dev.leon.tmcgiue.api.Translator;
import java.util.Map;

/** Core regression for the snapshot used by emitter metadata and client caches. */
public final class BlockLightColorTest {
    private static final String TORCH = "minecraft:torch";
    private static final TranslatorRegistry registry = TranslatorRegistry.INSTANCE;

    public static void main(String[] args) {
        Translator first = registry.register("fixture", "test:first", 1);
        Translator second = registry.register("fixture", "test:second", 1);
        registry.register("fixture", "test:future", Integer.MAX_VALUE).priority(100).blockLightColor(TORCH, 99);
        first.blockLightColor(TORCH, 0);
        second.blockLightColor(TORCH, 0xFFFFFF);
        expect(0);
        Map<String, Integer> old = registry.blockColors();
        second.blockLightColor(TORCH, 42);
        expect(0);
        if (registry.blockColors() != old) throw new AssertionError("losing rule invalidated caches");
        second.priority(2);
        expect(42);
        registry.setEnabled(second.id(), false);
        expect(0);
        registry.setEnabled(second.id(), true);
        expect(42);
        second.blockLightColor(TORCH, -1);
        expect(0);
        first.blockLightColor(TORCH, -1);
        expect(null);
        if (!Integer.valueOf(0).equals(old.get(TORCH))) throw new AssertionError("old snapshot mutated");
        reject(first, "torch", 1);
        reject(first, TORCH, 0x1000000);
        reject(first, TORCH, -2);
    }

    private static void expect(Integer expected) {
        registry.refreshBlockColors();
        if (!java.util.Objects.equals(expected, registry.blockColors().get(TORCH))) {
            throw new AssertionError("expected " + expected + ", got " + registry.blockColors());
        }
    }

    private static void reject(Translator t, String id, int rgb) {
        try {
            t.blockLightColor(id, rgb);
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("accepted invalid rule");
    }
}
