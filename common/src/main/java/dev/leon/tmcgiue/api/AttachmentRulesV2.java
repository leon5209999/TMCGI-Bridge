package dev.leon.tmcgiue.api;

/**
 * The rules of an attachment (API v4), one for the location, one for the rotation, one for the scale, as Unreal's {@code FAttachmentTransformRules}. What is
 * attached follows the whole transform of the attach point (its location, rotation and scale), combined with the relative transform these rules give.
 *
 * <p>Attach points: an entity (its interpolated position and its body's yaw, scale 1), a model (its transform, scale included), a bone or socket of a rig instance
 * (that bone's final transform this frame; a socket's own transform on top).
 *
 * @since API v4 (declare "v4+")
 */
public final class AttachmentRulesV2 {
    /** The relative transform is relative to the attach point (the default). */
    public static final AttachmentRulesV2 KEEP_RELATIVE = new AttachmentRulesV2(AttachmentRuleV2.KEEP_RELATIVE, AttachmentRuleV2.KEEP_RELATIVE, AttachmentRuleV2.KEEP_RELATIVE);
    /** Stays where it is in the world at the moment of attaching, then follows. */
    public static final AttachmentRulesV2 KEEP_WORLD = new AttachmentRulesV2(AttachmentRuleV2.KEEP_WORLD, AttachmentRuleV2.KEEP_WORLD, AttachmentRuleV2.KEEP_WORLD);
    /** Snaps location and rotation to the attach point, keeps the world scale. */
    public static final AttachmentRulesV2 SNAP_TO_TARGET_NOT_INCLUDING_SCALE = new AttachmentRulesV2(AttachmentRuleV2.SNAP_TO_TARGET, AttachmentRuleV2.SNAP_TO_TARGET, AttachmentRuleV2.KEEP_WORLD);
    /** Snaps location, rotation and scale to the attach point. */
    public static final AttachmentRulesV2 SNAP_TO_TARGET_INCLUDING_SCALE = new AttachmentRulesV2(AttachmentRuleV2.SNAP_TO_TARGET, AttachmentRuleV2.SNAP_TO_TARGET, AttachmentRuleV2.SNAP_TO_TARGET);

    private final AttachmentRuleV2 location;
    private final AttachmentRuleV2 rotation;
    private final AttachmentRuleV2 scale;

    private AttachmentRulesV2(AttachmentRuleV2 location, AttachmentRuleV2 rotation, AttachmentRuleV2 scale) {
        this.location = location;
        this.rotation = rotation;
        this.scale = scale;
    }

    /**
     * Rules of their own for location, rotation and scale.
     *
     * @throws IllegalArgumentException for a null rule
     */
    public static AttachmentRulesV2 of(AttachmentRuleV2 location, AttachmentRuleV2 rotation, AttachmentRuleV2 scale) {
        if (location == null || rotation == null || scale == null) {
            throw new IllegalArgumentException("TMCGI: attachment rules need a rule for location, rotation and scale");
        }
        return new AttachmentRulesV2(location, rotation, scale);
    }

    public AttachmentRuleV2 location() {
        return location;
    }

    public AttachmentRuleV2 rotation() {
        return rotation;
    }

    public AttachmentRuleV2 scale() {
        return scale;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof AttachmentRulesV2 r && r.location == location && r.rotation == rotation && r.scale == scale;
    }

    @Override
    public int hashCode() {
        return (location.ordinal() * 3 + rotation.ordinal()) * 3 + scale.ordinal();
    }

    @Override
    public String toString() {
        return "AttachmentRulesV2(" + location + ", " + rotation + ", " + scale + ")";
    }
}
