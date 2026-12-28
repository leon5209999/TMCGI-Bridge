package dev.leon.tmcgiue;

/**
 * Whether one of Minecraft's text fields takes text, and where it is: what TextInputManagerMixin adds to TextInputManager, for RendererWindow. Outside the mixin
 * package: Mixin refuses to load a class from that package that is not a mixin.
 */
public interface TextInputArea {
    boolean tmcgiue$textInputEnabled();

    /** x, y, width and height in pixels of Minecraft's picture, or null. */
    float[] tmcgiue$textInputArea();
}
