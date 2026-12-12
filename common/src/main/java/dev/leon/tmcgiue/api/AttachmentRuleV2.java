package dev.leon.tmcgiue.api;

/**
 * How one part of a transform (location, rotation or scale) is taken when something is attached (API v4), as Unreal's {@code EAttachmentRule}. See
 * {@link AttachmentRulesV2}.
 *
 * @since API v4 (declare "v4+")
 */
public enum AttachmentRuleV2 {
    /** The relative transform given is relative to the attach point. */
    KEEP_RELATIVE,
    /** The part stays where it is in the world at the moment of attaching; from then on it follows the attach point. */
    KEEP_WORLD,
    /** The part is snapped to the attach point: the relative one is cleared (location 0, no rotation, scale 1). */
    SNAP_TO_TARGET
}
