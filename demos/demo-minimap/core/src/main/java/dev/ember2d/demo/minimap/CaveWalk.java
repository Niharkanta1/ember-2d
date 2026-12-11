package dev.ember2d.demo.minimap;

import com.badlogic.gdx.math.GridPoint2;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.ecs.Transform;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.grid.IntGrid;

/**
 * The cave's scripted walk (emulator and headless runs): the shortest way over cells that are not walls from the
 * start mark to the exit mark, walked cell by cell at {@link #SPEED}.
 */
final class CaveWalk {

    static final float SPEED = 12f;

    private final IntArray path = new IntArray();   // cell indices, start first
    private final int width;
    private final float tileW;
    private final float tileH;
    private int index;
    private boolean done;

    CaveWalk(GeneratedLevel level) {
        IntGrid g = level.grid();
        width = g.width();
        tileW = level.map().tileWidth();
        tileH = level.map().tileHeight();
        int wall = level.kinds().id("wall");
        GridPoint2 s = g.mark("start");
        GridPoint2 e = g.mark("exit");
        int n = g.width() * g.height();
        int[] from = new int[n];
        java.util.Arrays.fill(from, -2);
        IntArray queue = new IntArray();
        int start = s.y * width + s.x;
        int goal = e.y * width + e.x;
        from[start] = -1;
        queue.add(start);
        for (int head = 0; head < queue.size && from[goal] == -2; head++) {
            int c = queue.get(head);
            int x = c % width;
            int y = c / width;
            int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
            for (int[] d : dirs) {
                int nx = x + d[0];
                int ny = y + d[1];
                if (g.inside(nx, ny) && g.get(nx, ny) != wall && from[ny * width + nx] == -2) {
                    from[ny * width + nx] = c;
                    queue.add(ny * width + nx);
                }
            }
        }
        if (from[goal] == -2) {
            throw new IllegalStateException("the cave's exit cannot be reached from its start");
        }
        for (int c = goal; c != -1; c = from[c]) {
            path.add(c);
        }
        path.reverse();
    }

    int length() {
        return path.size;
    }

    /** Moves the hero one frame along the path; true once at the exit. */
    boolean update(Transform t, float delta) {
        float move = SPEED * delta;
        while (!done && move > 0f) {
            int c = path.get(index);
            float tx = (c % width + 0.5f) * tileW;
            float ty = (c / width + 0.5f) * tileH;
            float dx = tx - t.position.x;
            float dy = ty - t.position.y;
            float dist = (float) Math.sqrt(dx * dx + dy * dy);
            if (dist <= move) {
                t.position.set(tx, ty);
                move -= dist;
                if (++index >= path.size) {
                    done = true;
                }
            } else {
                t.position.add(dx / dist * move, dy / dist * move);
                move = 0f;
            }
        }
        return done;
    }

    boolean done() {
        return done;
    }
}
