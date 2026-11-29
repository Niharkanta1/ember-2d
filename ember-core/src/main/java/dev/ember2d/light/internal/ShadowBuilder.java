package dev.ember2d.light.internal;

import com.badlogic.gdx.utils.Array;
import dev.ember2d.light.OccluderMode;

/**
 * Shadow geometry (F-031, S-05), pure Java so it is tested headless. Triangles are written as x, y, alpha per vertex
 * into {@link #vertices}; alpha is how much light is blocked (1 = umbra), multiplied into the lightmap's alpha.
 * <ul>
 *   <li><b>Point and spot lights:</b> each casting edge is extruded away from the light to 1.5 x its radius (past
 *       the light's square bounds from anywhere inside). {@code BEHIND} outlines cast from the edges turned away from
 *       the light (the occluder stays lit); {@code FULL} from the edges turned to it; open lines from every segment.
 *       At each silhouette corner a penumbra fin fades from umbra to light over the angle the light's source covers.</li>
 *   <li><b>Directional light:</b> casting edges are extruded along the light's direction by the shadow length; fins
 *       widen to the spread at the end.</li>
 * </ul>
 * A solid outline (counter-clockwise) containing the light casts nothing; a hole (clockwise, a room) still does.
 */
public final class ShadowBuilder {

    public float[] vertices = new float[3 * 3 * 256];
    /** Vertices written (3 floats each). */
    public int vertexCount;
    public int quads;
    public int fins;
    public int segmentsTested;
    private boolean[] casts = new boolean[16];

    /** Starts the geometry of all shadowed lights of a frame. */
    public void reset() {
        vertexCount = 0;
        quads = 0;
        fins = 0;
        segmentsTested = 0;
    }

    /** Shadows of {@code contours} from a point or spot light at (lx, ly). */
    public void point(Array<Contour> contours, float lx, float ly, float radius, float source) {
        float ext = radius * 1.5f;
        float r2 = radius * radius;
        for (int ci = 0; ci < contours.size; ci++) {
            Contour c = contours.get(ci);
            if (c.closed && c.solidInside && c.contains(lx, ly)) {
                continue;   // a light inside a solid outline; inside a hole (a room) its walls still cast
            }
            int edges = c.edges();
            ensureCasts(edges);
            boolean full = c.mode == OccluderMode.FULL;
            for (int e = 0; e < edges; e++) {
                int j = (e + 1) % c.count;
                float ax = c.x(e);
                float ay = c.y(e);
                float bx = c.x(j);
                float by = c.y(j);
                if (c.closed) {
                    float nx = by - ay;
                    float ny = ax - bx;
                    boolean away = nx * (ax - lx) + ny * (ay - ly) > 0f;
                    casts[e] = full != away;
                } else {
                    casts[e] = true;
                }
                if (!casts[e]) {
                    continue;
                }
                segmentsTested++;
                if (segmentDistance2(lx, ly, ax, ay, bx, by) >= r2) {
                    continue;   // the shadow would start outside the light
                }
                float la = len(ax - lx, ay - ly);
                float lb = len(bx - lx, by - ly);
                if (la < 1e-5f || lb < 1e-5f) {
                    continue;
                }
                float a2x = ax + (ax - lx) / la * ext;
                float a2y = ay + (ay - ly) / la * ext;
                float b2x = bx + (bx - lx) / lb * ext;
                float b2y = by + (by - ly) / lb * ext;
                tri(ax, ay, 1f, bx, by, 1f, b2x, b2y, 1f);
                tri(b2x, b2y, 1f, a2x, a2y, 1f, ax, ay, 1f);
                quads++;
            }
            if (source <= 0f) {
                continue;
            }
            if (c.closed) {
                for (int v = 0; v < c.count; v++) {
                    int prev = (v + c.count - 1) % c.count;
                    if (casts[prev] != casts[v]) {
                        int other = casts[v] ? (v + 1) % c.count : prev;
                        pointFin(c, v, other, lx, ly, ext, source, r2);
                    }
                }
            } else if (c.count >= 2) {
                pointFin(c, 0, 1, lx, ly, ext, source, r2);
                pointFin(c, c.count - 1, c.count - 2, lx, ly, ext, source, r2);
            }
        }
    }

    /** A fin at corner {@code v}, on the side away from the shadow, which lies towards point {@code other}. */
    private void pointFin(Contour c, int v, int other, float lx, float ly, float ext, float source, float r2) {
        float vx = c.x(v);
        float vy = c.y(v);
        float dx = vx - lx;
        float dy = vy - ly;
        float d2 = dx * dx + dy * dy;
        if (d2 >= r2 || d2 < 1e-10f) {
            return;
        }
        float d = (float) Math.sqrt(d2);
        dx /= d;
        dy /= d;
        float side = dx * (c.y(other) - vy) - dy * (c.x(other) - vx);   // > 0: the shadow is to the left of the ray
        float theta = (float) Math.atan2(source, d) * (side > 0f ? -1f : 1f);
        float cs = (float) Math.cos(theta);
        float sn = (float) Math.sin(theta);
        float rx = dx * cs - dy * sn;
        float ry = dx * sn + dy * cs;
        tri(vx, vy, 1f, vx + dx * ext, vy + dy * ext, 1f, vx + rx * ext, vy + ry * ext, 0f);
        fins++;
    }

    /** Shadows of {@code contours} from a directional light travelling along (dirX, dirY) (a unit vector). */
    public void directional(Array<Contour> contours, float dirX, float dirY, float length, float spread) {
        float ox = dirX * length;
        float oy = dirY * length;
        for (int ci = 0; ci < contours.size; ci++) {
            Contour c = contours.get(ci);
            int edges = c.edges();
            ensureCasts(edges);
            boolean full = c.mode == OccluderMode.FULL;
            for (int e = 0; e < edges; e++) {
                int j = (e + 1) % c.count;
                float ax = c.x(e);
                float ay = c.y(e);
                float bx = c.x(j);
                float by = c.y(j);
                if (c.closed) {
                    boolean away = (by - ay) * dirX + (ax - bx) * dirY > 0f;
                    casts[e] = full != away;
                } else {
                    casts[e] = true;
                }
                if (!casts[e]) {
                    continue;
                }
                segmentsTested++;
                tri(ax, ay, 1f, bx, by, 1f, bx + ox, by + oy, 1f);
                tri(bx + ox, by + oy, 1f, ax + ox, ay + oy, 1f, ax, ay, 1f);
                quads++;
            }
            if (spread <= 0f) {
                continue;
            }
            if (c.closed) {
                for (int v = 0; v < c.count; v++) {
                    int prev = (v + c.count - 1) % c.count;
                    if (casts[prev] != casts[v]) {
                        directionalFin(c, v, casts[v] ? (v + 1) % c.count : prev, dirX, dirY, ox, oy, spread);
                    }
                }
            } else if (c.count >= 2) {
                directionalFin(c, 0, 1, dirX, dirY, ox, oy, spread);
                directionalFin(c, c.count - 1, c.count - 2, dirX, dirY, ox, oy, spread);
            }
        }
    }

    private void directionalFin(Contour c, int v, int other, float dirX, float dirY, float ox, float oy, float spread) {
        float vx = c.x(v);
        float vy = c.y(v);
        float side = dirX * (c.y(other) - vy) - dirY * (c.x(other) - vx);   // > 0: shadow to the left
        float px = side > 0f ? dirY : -dirY;    // perpendicular pointing away from the shadow
        float py = side > 0f ? -dirX : dirX;
        tri(vx, vy, 1f, vx + ox, vy + oy, 1f, vx + ox + px * spread, vy + oy + py * spread, 0f);
        fins++;
    }

    private static float segmentDistance2(float px, float py, float ax, float ay, float bx, float by) {
        float vx = bx - ax;
        float vy = by - ay;
        float l2 = vx * vx + vy * vy;
        float t = l2 <= 0f ? 0f : Math.max(0f, Math.min(1f, ((px - ax) * vx + (py - ay) * vy) / l2));
        float dx = ax + vx * t - px;
        float dy = ay + vy * t - py;
        return dx * dx + dy * dy;
    }

    private static float len(float x, float y) {
        return (float) Math.sqrt(x * x + y * y);
    }

    private void ensureCasts(int n) {
        if (casts.length < n) {
            casts = new boolean[Math.max(n, casts.length * 2)];
        }
    }

    private void tri(float x1, float y1, float a1, float x2, float y2, float a2, float x3, float y3, float a3) {
        if (vertices.length < (vertexCount + 3) * 3) {
            float[] grown = new float[vertices.length * 2];
            System.arraycopy(vertices, 0, grown, 0, vertexCount * 3);
            vertices = grown;
        }
        int o = vertexCount * 3;
        vertices[o] = x1;
        vertices[o + 1] = y1;
        vertices[o + 2] = a1;
        vertices[o + 3] = x2;
        vertices[o + 4] = y2;
        vertices[o + 5] = a2;
        vertices[o + 6] = x3;
        vertices[o + 7] = y3;
        vertices[o + 8] = a3;
        vertexCount += 3;
    }
}
