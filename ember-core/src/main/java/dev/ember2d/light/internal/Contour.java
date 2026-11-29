package dev.ember2d.light.internal;

import dev.ember2d.light.OccluderMode;

/**
 * One occluder outline in world space (F-031): a closed loop or an open line. Closed loops are wound so the solid
 * side is on the left of each edge (counter-clockwise outer outlines, clockwise holes): the outward normal of edge
 * (a, b) is (b.y - a.y, a.x - b.x).
 */
public final class Contour {

    public float[] points = new float[16];
    /** Number of points (not floats). */
    public int count;
    public boolean closed;
    public int layers = 1;
    public OccluderMode mode = OccluderMode.BEHIND;
    public float minX;
    public float minY;
    public float maxX;
    public float maxY;
    public boolean alive = true;
    /** Query stamp, so a contour in several grid cells is visited once. */
    public int stamp;
    /** Counter-clockwise: the inside is solid (an outer outline). False for holes. Set by {@link #bounds()}. */
    public boolean solidInside = true;

    public void clear() {
        count = 0;
    }

    public void add(float x, float y) {
        if (points.length < (count + 1) * 2) {
            float[] grown = new float[points.length * 2];
            System.arraycopy(points, 0, grown, 0, count * 2);
            points = grown;
        }
        points[count * 2] = x;
        points[count * 2 + 1] = y;
        count++;
    }

    public float x(int i) {
        return points[i * 2];
    }

    public float y(int i) {
        return points[i * 2 + 1];
    }

    /** Recomputes the bounds and the winding. */
    public void bounds() {
        solidInside = !closed || signedArea2() >= 0f;
        minX = minY = Float.MAX_VALUE;
        maxX = maxY = -Float.MAX_VALUE;
        for (int i = 0; i < count; i++) {
            minX = Math.min(minX, x(i));
            maxX = Math.max(maxX, x(i));
            minY = Math.min(minY, y(i));
            maxY = Math.max(maxY, y(i));
        }
    }

    /** Twice the signed area: positive for counter-clockwise. */
    public float signedArea2() {
        float a = 0f;
        for (int i = 0; i < count; i++) {
            int j = (i + 1) % count;
            a += x(i) * y(j) - x(j) * y(i);
        }
        return a;
    }

    /** Makes a closed outline counter-clockwise (for shapes given in any winding). */
    public void makeCounterClockwise() {
        if (closed && signedArea2() < 0f) {
            for (int i = 0, j = count - 1; i < j; i++, j--) {
                float tx = points[i * 2];
                float ty = points[i * 2 + 1];
                points[i * 2] = points[j * 2];
                points[i * 2 + 1] = points[j * 2 + 1];
                points[j * 2] = tx;
                points[j * 2 + 1] = ty;
            }
        }
    }

    public boolean overlaps(float x0, float y0, float x1, float y1) {
        return maxX >= x0 && minX <= x1 && maxY >= y0 && minY <= y1;
    }

    /** Number of edges: count for closed loops, count - 1 for lines. */
    public int edges() {
        return closed ? count : Math.max(0, count - 1);
    }

    /** Whether a point is inside a closed outline (even-odd). */
    public boolean contains(float px, float py) {
        if (!closed) {
            return false;
        }
        boolean in = false;
        for (int i = 0, j = count - 1; i < count; j = i++) {
            float xi = x(i);
            float yi = y(i);
            float xj = x(j);
            float yj = y(j);
            if ((yi > py) != (yj > py) && px < (xj - xi) * (py - yi) / (yj - yi) + xi) {
                in = !in;
            }
        }
        return in;
    }
}
