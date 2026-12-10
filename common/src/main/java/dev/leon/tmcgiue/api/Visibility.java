package dev.leon.tmcgiue.api;

/** Whether one thing (an entity, a block entity) is shown, set by a translator for that one thing (see {@link Translator#entityVisibility}). */
public enum Visibility {
    /** As TMCGI would show it (removes what was set). */
    SHOWN,
    /** Not in TMCGI's renderer; Minecraft's own picture (when the renderer is off) still has it. */
    HIDDEN_IN_RENDERER,
    /** Only in TMCGI's renderer: Minecraft's own picture does not draw it. */
    HIDDEN_IN_MINECRAFT,
    /** Nowhere. */
    HIDDEN
}
