package dev.leon.tmcgiue.api;

/**
 * A scene query under way (API v4).
 *
 * @since API v4 (declare "v4+")
 */
public interface QueryTicketV2 {
    /**
     * Gives the query up. Its callback still runs, once, with {@link QueryStatusV2#PARTIAL} and no results (unless the result is already there). Does nothing once
     * the query is done.
     */
    void cancel();

    /** True once the callback has run. */
    boolean done();
}
