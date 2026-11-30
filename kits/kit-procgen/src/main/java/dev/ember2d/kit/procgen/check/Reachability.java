package dev.ember2d.kit.procgen.check;

import com.badlogic.gdx.math.GridPoint2;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.grid.CellKinds;
import dev.ember2d.kit.procgen.grid.IntGrid;

/**
 * Where a player can get to (F-040): walking for top-down games ({@link WalkReachability}), jumping for platformers
 * ({@code JumpReachability} in kit-platformer). Registered by name on the step registry for {@code check} and
 * {@code place}.
 */
@PublicApi
public interface Reachability {

    /**
     * Fills {@code out} (one int per cell, row by row from the bottom) with the moves from (fromX, fromY) to each
     * cell, or -1 where it cannot get.
     */
    void distances(IntGrid grid, CellKinds kinds, int fromX, int fromY, int[] out);

    default boolean reachable(IntGrid grid, CellKinds kinds, GridPoint2 from, GridPoint2 to) {
        int[] d = new int[grid.width() * grid.height()];
        distances(grid, kinds, from.x, from.y, d);
        return d[to.y * grid.width() + to.x] >= 0;
    }
}
