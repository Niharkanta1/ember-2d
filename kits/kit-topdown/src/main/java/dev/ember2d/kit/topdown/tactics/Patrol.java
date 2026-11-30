package dev.ember2d.kit.topdown.tactics;

import dev.ember2d.core.PublicApi;

/**
 * A patrol route (F-038, component): waypoints {@code x0, y0, x1, y1, ...} in world units, walked in a loop by the
 * {@code patrol} action. From Tiled, a {@code float[]} field takes a referenced polyline's vertices.
 */
@PublicApi
public final class Patrol {

    public float[] points = new float[0];
    /** Runtime: the waypoint being walked to. */
    public int next;
}
