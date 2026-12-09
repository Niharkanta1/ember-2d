package dev.ember2d.tilemap;

import dev.ember2d.core.PublicApi;

/**
 * Where a room's edge touches another room (F-079): leaving {@code from} through {@code side} between {@code start}
 * and {@code end} (local world units along the edge: from the left for UP and DOWN, from the bottom for LEFT and
 * RIGHT) enters {@code to}.
 */
@PublicApi
public record WorldExit(WorldRoom from, Side side, float start, float end, WorldRoom to) {

    /** A room edge. */
    public enum Side { LEFT, RIGHT, UP, DOWN }

    /** Whether a position along the edge is inside this exit. */
    public boolean covers(float along) {
        return along >= start && along < end;
    }
}
