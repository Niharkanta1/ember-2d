package dev.ember2d.kit.ai;

import dev.ember2d.collision.TileGrid;
import dev.ember2d.core.PublicApi;
import java.util.Objects;

/**
 * Line of sight over a collision {@link TileGrid} (F-038): the cells the segment passes through, walked in order
 * (a DDA), and blocked by any solid cell other than the two end cells (an agent may stand against a wall). One-way
 * cells do not block. Allocation-free.
 */
@PublicApi
public final class TileLineOfSight implements LineOfSight {

    private final TileGrid grid;

    public TileLineOfSight(TileGrid grid) {
        this.grid = Objects.requireNonNull(grid, "grid");
    }

    @Override
    public boolean clear(float x0, float y0, float x1, float y1) {
        float cw = grid.cellWidth();
        float ch = grid.cellHeight();
        float fx0 = x0 / cw;
        float fy0 = y0 / ch;
        float fx1 = x1 / cw;
        float fy1 = y1 / ch;
        int cx = (int) Math.floor(fx0);
        int cy = (int) Math.floor(fy0);
        int ex = (int) Math.floor(fx1);
        int ey = (int) Math.floor(fy1);
        float dx = fx1 - fx0;
        float dy = fy1 - fy0;
        int stepX = dx > 0 ? 1 : -1;
        int stepY = dy > 0 ? 1 : -1;
        float tDeltaX = dx == 0 ? Float.POSITIVE_INFINITY : Math.abs(1f / dx);
        float tDeltaY = dy == 0 ? Float.POSITIVE_INFINITY : Math.abs(1f / dy);
        float tMaxX = dx == 0 ? Float.POSITIVE_INFINITY
                : (stepX > 0 ? (cx + 1 - fx0) : (fx0 - cx)) * tDeltaX;
        float tMaxY = dy == 0 ? Float.POSITIVE_INFINITY
                : (stepY > 0 ? (cy + 1 - fy0) : (fy0 - cy)) * tDeltaY;
        int guard = Math.abs(ex - cx) + Math.abs(ey - cy) + 2;
        while ((cx != ex || cy != ey) && guard-- > 0) {
            if (tMaxX < tMaxY) {
                cx += stepX;
                tMaxX += tDeltaX;
            } else {
                cy += stepY;
                tMaxY += tDeltaY;
            }
            if ((cx != ex || cy != ey) && solid(cx, cy)) {
                return false;
            }
        }
        return true;
    }

    private boolean solid(int x, int y) {
        return x >= 0 && y >= 0 && x < grid.width() && y < grid.height() && grid.solid(x, y);
    }
}
