package dev.leon.tmcgiue.core;

import dev.leon.tmcgiue.api.ApiRange;
import dev.leon.tmcgiue.api.TmcgiApi;

/** API ranges: parsing, printing, overlap with what TMCGI provides, and the registry's verdict. */
public final class ApiRangeTest {
    public static void main(String[] args) {
        check(ApiRange.parse("v1+").toString().equals("v1+"), "v1+");
        check(ApiRange.parse("V1 - V3").toString().equals("v1-v3"), "v1-v3");
        check(ApiRange.parse("2").toString().equals("v2"), "v2");
        check(ApiRange.parse("v2-3").equals(ApiRange.of(2, 3)), "v2-3");
        for (String bad : new String[] {"", "v", "v0+", "v3-v1", "x1", "v1-", "+"}) {
            boolean threw = false;
            try {
                ApiRange.parse(bad);
            } catch (IllegalArgumentException e) {
                threw = true;
            }
            check(threw, "rejects \"" + bad + "\"");
        }
        check(ApiRange.parse("v1+").overlaps(TmcgiApi.SUPPORTED), "v1+ fits");
        check(ApiRange.parse("v1-v3").overlaps(TmcgiApi.SUPPORTED), "v1-v3 fits");
        check(!ApiRange.parse("v2+").overlaps(ApiRange.of(1, 1)), "v2+ needs newer");
        check(!ApiRange.parse("v1-v2").overlaps(ApiRange.of(3, 5)), "v1-v2 dropped by v3-v5");
        TranslatorRegistry registry = TranslatorRegistry.INSTANCE;
        check(registry.register("fixture", "test:open", ApiRange.parse("v1+")).active(), "open range active");
        check(!registry.register("fixture", "test:future", ApiRange.parse("v99+")).active(), "future range inactive");
        System.out.println("ApiRangeTest passed");
    }

    private static void check(boolean ok, String what) {
        if (!ok) {
            throw new AssertionError(what);
        }
    }
}
