package dev.ember2d.demo.tileshapes;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.FloatArray;

/** Moves a point along a path of x, y waypoints at a fixed speed (the lamp's flight). */
final class Seeker {

    final Vector2 position = new Vector2();
    final FloatArray path = new FloatArray();
    private final float speed;
    private int next;

    Seeker(float speed) {
        this.speed = speed;
    }

    /** Starts a new path (copied); the first waypoint is where the seeker heads first. */
    void follow(FloatArray waypoints) {
        path.clear();
        path.addAll(waypoints);
        next = 0;
    }

    /** Index of the waypoint the seeker heads for (x at {@code 2 * index}). */
    int next() {
        return next;
    }

    boolean arrived() {
        return next * 2 >= path.size;
    }

    /** Moves along the path; returns true once the last waypoint is reached. */
    boolean update(float delta) {
        float budget = speed * delta;
        while (!arrived() && budget > 0f) {
            float tx = path.get(next * 2);
            float ty = path.get(next * 2 + 1);
            float dx = tx - position.x;
            float dy = ty - position.y;
            float d = (float) Math.sqrt(dx * dx + dy * dy);
            if (d <= budget) {
                position.set(tx, ty);
                budget -= d;
                next++;
            } else {
                position.add(dx / d * budget, dy / d * budget);
                budget = 0f;
            }
        }
        return arrived();
    }
}
