package dev.ember2d.box2d;

import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.physics.box2d.ChainShape;
import com.badlogic.gdx.physics.box2d.CircleShape;
import com.badlogic.gdx.physics.box2d.PolygonShape;
import com.badlogic.gdx.physics.box2d.Shape;
import dev.ember2d.tilemap.TileShape;

/** Turns per-tile shapes (F-067) into Box2D shapes, checking what Box2D would otherwise assert on. */
final class TileShapeFixtures {

    /** Box2D's linear slop: points closer than this are welded together. */
    static final float WELD = 0.005f;
    private static final int MAX_POLYGON_VERTICES = 8;

    private TileShapeFixtures() {
    }

    /** A new shape the caller disposes, or null when the shape is too small for Box2D. */
    static Shape shape(TileShape s) {
        float[] v = welded(s.vertices(), s.closed());
        int n = v.length / 2;
        if (!s.closed()) {
            if (n < 2) {
                return null;
            }
            ChainShape chain = new ChainShape();
            chain.createChain(v);
            return chain;
        }
        if (n < 3 || Math.abs(area(v)) < WELD * WELD) {
            return null;
        }
        if (s.kind() == TileShape.Kind.ELLIPSE) {
            Rectangle b = s.bounds(new Rectangle());
            if (Math.abs(b.width - b.height) <= 1e-4f * Math.max(b.width, b.height)) {
                CircleShape circle = new CircleShape();
                circle.setRadius(b.width / 2f);
                circle.setPosition(b.getCenter(new Vector2()));
                return circle;
            }
        }
        if (n <= MAX_POLYGON_VERTICES && convex(v)) {
            PolygonShape polygon = new PolygonShape();
            polygon.set(v);
            return polygon;
        }
        ChainShape loop = new ChainShape();
        loop.createLoop(v);
        return loop;
    }

    /** Drops points closer than {@link #WELD} to the previous kept point (and, closed, to the first). */
    static float[] welded(float[] v, boolean closed) {
        float[] out = new float[v.length];
        int k = 0;
        for (int i = 0; i < v.length; i += 2) {
            if (k > 0 && near(out[k - 2], out[k - 1], v[i], v[i + 1])) {
                continue;
            }
            out[k++] = v[i];
            out[k++] = v[i + 1];
        }
        if (closed) {
            while (k >= 4 && near(out[k - 2], out[k - 1], out[0], out[1])) {
                k -= 2;
            }
        }
        float[] result = new float[k];
        System.arraycopy(out, 0, result, 0, k);
        return result;
    }

    private static boolean near(float ax, float ay, float bx, float by) {
        float dx = ax - bx;
        float dy = ay - by;
        return dx * dx + dy * dy < WELD * WELD;
    }

    static float area(float[] v) {
        float a = 0f;
        int n = v.length / 2;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            a += v[i * 2] * v[j * 2 + 1] - v[j * 2] * v[i * 2 + 1];
        }
        return a / 2f;
    }

    /** Whether a closed outline is convex (either winding; straight runs allowed). */
    static boolean convex(float[] v) {
        int n = v.length / 2;
        int sign = 0;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            int k = (i + 2) % n;
            float cross = (v[j * 2] - v[i * 2]) * (v[k * 2 + 1] - v[j * 2 + 1])
                    - (v[j * 2 + 1] - v[i * 2 + 1]) * (v[k * 2] - v[j * 2]);
            if (Math.abs(cross) < 1e-7f) {
                continue;
            }
            int s = cross > 0 ? 1 : -1;
            if (sign == 0) {
                sign = s;
            } else if (s != sign) {
                return false;
            }
        }
        return true;
    }
}
