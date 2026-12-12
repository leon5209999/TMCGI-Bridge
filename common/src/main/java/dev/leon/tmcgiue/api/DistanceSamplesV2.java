package dev.leon.tmcgiue.api;

/**
 * The distances at the points of a scene query (API v4, {@link SceneQueryV2#sampleDistance}). Kept by the caller it stays as it is.
 *
 * @since API v4 (declare "v4+")
 */
public interface DistanceSamplesV2 {
    QueryStatusV2 status();

    /** The renderer's frame they were sampled in, -1 when nothing was sampled. */
    int frame();

    int size();

    /** False where the renderer has no distance field (too far from the camera), or the point has no result. The other values are then NaN. */
    boolean valid(int i);

    /**
     * To the nearest surface in centimetres (below 0 just inside one). As exact as the field's cells: some centimetres near the camera, metres far from it.
     * Within about a block of a surface it is that exact; farther away it is a lower bound, never more than the true distance and sometimes tens of centimetres
     * less (the field keeps far cells coarsely and errs on the near side). For an exact distance far from surfaces, trace a ray.
     */
    double distance(int i);

    /** The direction away from the nearest surface (unit length, Unreal's axes); 0, 0, 0 where the field knows of none near enough to have one: the distance is then only "at least". */
    double gradX(int i);

    double gradY(int i);

    double gradZ(int i);
}
