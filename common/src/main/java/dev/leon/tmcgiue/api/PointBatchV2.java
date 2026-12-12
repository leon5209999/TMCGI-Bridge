package dev.leon.tmcgiue.api;

/**
 * Points to sample the distance field at (API v4), from {@link SceneQueryV2#points}. {@link SceneQueryV2#sampleDistance} copies it.
 *
 * @since API v4 (declare "v4+")
 */
public interface PointBatchV2 {
    /**
     * Adds a point of the V2 space ({@link SpaceV2}, centimetres) and returns its index.
     *
     * @throws IllegalArgumentException for a value that is not finite
     * @throws IllegalStateException    when the batch is full ({@link #capacity})
     */
    int add(double x, double y, double z);

    int size();

    int capacity();

    /** Takes all points out. */
    PointBatchV2 clear();
}
