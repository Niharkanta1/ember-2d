package dev.ember2d.kit.ai;

import dev.ember2d.core.PublicApi;

/** Whether nothing blocks the view between two points (F-038). {@link TileLineOfSight} walks a tile grid. */
@PublicApi
public interface LineOfSight {

    boolean clear(float x0, float y0, float x1, float y1);
}
