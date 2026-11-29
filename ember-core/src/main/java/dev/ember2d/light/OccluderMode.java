package dev.ember2d.light;

import dev.ember2d.core.PublicApi;

/** Where an occluder's shadow starts (F-031). */
@PublicApi
public enum OccluderMode {
    /** Behind the occluder: its own area and the faces turned to the light are lit (walls, HD sprites, pillars). */
    BEHIND,
    /** At the faces turned to the light: the occluder's own area is dark too (pits, solid blocks seen from above). */
    FULL
}
