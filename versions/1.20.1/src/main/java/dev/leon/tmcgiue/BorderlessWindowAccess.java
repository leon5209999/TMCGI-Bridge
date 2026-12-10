package dev.leon.tmcgiue;

/**
 * 1.20.1 PORT: what BorderlessWindowMixin adds to Window, for RendererWindow. Outside the mixin package: Mixin refuses to load a class from that package that is
 * not a mixin (IllegalClassLoadError).
 */
public interface BorderlessWindowAccess {
    boolean tmcgiue$isBorderless();
}
