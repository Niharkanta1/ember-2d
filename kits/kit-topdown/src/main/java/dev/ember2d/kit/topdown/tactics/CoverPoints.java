package dev.ember2d.kit.topdown.tactics;

import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.MapObject;
import com.badlogic.gdx.maps.MapProperties;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.collision.TileGrid;
import dev.ember2d.core.PublicApi;
import dev.ember2d.ecs.World;
import dev.ember2d.kit.ai.LineOfSight;
import dev.ember2d.kit.ai.TileLineOfSight;
import dev.ember2d.tilemap.TileMap;
import java.util.Objects;

/**
 * Cover points (F-038): generated from the collision grid (every free cell next to a solid one, facing that wall,
 * high cover) plus Tiled objects of class {@code cover} (property {@code height} {@code low} or {@code high}, facing
 * from {@code facing} in degrees, default towards the nearest wall). Put the cover objects on an object layer with
 * {@code spawn = false} so the map spawner leaves them alone. Agents reserve a point while they use it.
 *
 * <p>{@link #nearest(TacticalQuery, Vector2)} scores the candidates for a query; it reuses its buffers.
 */
@PublicApi
public final class CoverPoints {

    /** The Tiled object class of placed cover points. */
    public static final String CLASS = "cover";

    private final TileGrid grid;
    private final LineOfSight lineOfSight;
    private final FloatArray xs = new FloatArray();
    private final FloatArray ys = new FloatArray();
    private final FloatArray facingX = new FloatArray();
    private final FloatArray facingY = new FloatArray();
    private final IntArray high = new IntArray();
    private final IntArray takenBy = new IntArray();

    /** @param map for placed {@code cover} objects, or null */
    public CoverPoints(TileGrid grid, TileMap map) {
        this.grid = Objects.requireNonNull(grid, "grid");
        lineOfSight = new TileLineOfSight(grid);
        generate();
        if (map != null) {
            placed(map);
        }
    }

    private void generate() {
        for (int y = 0; y < grid.height(); y++) {
            for (int x = 0; x < grid.width(); x++) {
                if (solid(x, y)) {
                    continue;
                }
                float fx = (solid(x + 1, y) ? 1 : 0) - (solid(x - 1, y) ? 1 : 0);
                float fy = (solid(x, y + 1) ? 1 : 0) - (solid(x, y - 1) ? 1 : 0);
                boolean wall = solid(x + 1, y) || solid(x - 1, y) || solid(x, y + 1) || solid(x, y - 1);
                if (!wall) {
                    continue;
                }
                if (fx == 0 && fy == 0) {   // walls on opposite sides: a corridor; face along x
                    fx = 1;
                }
                add((x + 0.5f) * grid.cellWidth(), (y + 0.5f) * grid.cellHeight(), fx, fy, true);
            }
        }
    }

    private void placed(TileMap map) {
        float ppu = map.properties().get("tilewidth", 1, Integer.class) / map.tileWidth();
        for (MapLayer layer : map.tiled().getLayers()) {
            for (MapObject o : layer.getObjects()) {
                MapProperties p = o.getProperties();
                if (!CLASS.equals(p.get("type", String.class))) {
                    continue;
                }
                float x = number(p, "x") / ppu;
                float y = number(p, "y") / ppu;
                boolean isHigh = !"low".equals(p.get("height", "high", String.class));
                Object facing = p.get("facing");
                float fx;
                float fy;
                if (facing instanceof Number n) {
                    fx = (float) Math.cos(Math.toRadians(n.floatValue()));
                    fy = (float) Math.sin(Math.toRadians(n.floatValue()));
                } else {
                    int cx = grid.cellX(x);
                    int cy = grid.cellY(y);
                    fx = (solid(cx + 1, cy) ? 1 : 0) - (solid(cx - 1, cy) ? 1 : 0);
                    fy = (solid(cx, cy + 1) ? 1 : 0) - (solid(cx, cy - 1) ? 1 : 0);
                }
                add(x, y, fx, fy, isHigh);
            }
        }
    }

    private static float number(MapProperties p, String key) {
        Object v = p.get(key);
        return v instanceof Number n ? n.floatValue() : 0f;
    }

    private boolean solid(int x, int y) {
        return x < 0 || y < 0 || x >= grid.width() || y >= grid.height() || grid.solid(x, y);
    }

    /** Whether nothing solid lies between two points on the grid (the line of sight the queries use). */
    public boolean clear(float x1, float y1, float x2, float y2) {
        return lineOfSight.clear(x1, y1, x2, y2);
    }

    /** Adds a cover point (for example from game data). Returns its index. */
    public int add(float x, float y, float faceX, float faceY, boolean isHigh) {
        float len = (float) Math.sqrt(faceX * faceX + faceY * faceY);
        xs.add(x);
        ys.add(y);
        facingX.add(len > 0f ? faceX / len : 0f);
        facingY.add(len > 0f ? faceY / len : 0f);
        high.add(isHigh ? 1 : 0);
        takenBy.add(World.NONE);
        return xs.size - 1;
    }

    public int size() {
        return xs.size;
    }

    public Vector2 point(int index, Vector2 out) {
        return out.set(xs.get(index), ys.get(index));
    }

    /** The direction towards the wall the point hides behind. */
    public Vector2 facing(int index, Vector2 out) {
        return out.set(facingX.get(index), facingY.get(index));
    }

    public boolean isHigh(int index) {
        return high.get(index) != 0;
    }

    /** The agent holding the point, or {@link World#NONE}. */
    public int takenBy(int index) {
        return takenBy.get(index);
    }

    /** Reserves a point for an agent, releasing any other point it held. */
    public void reserve(int index, int agent) {
        release(agent);
        takenBy.set(index, agent);
    }

    /** Releases every point the agent holds. */
    public void release(int agent) {
        for (int i = 0; i < takenBy.size; i++) {
            if (takenBy.get(i) == agent) {
                takenBy.set(i, World.NONE);
            }
        }
    }

    /** Frees points held by dead agents. */
    public void releaseDead(World world) {
        for (int i = 0; i < takenBy.size; i++) {
            if (takenBy.get(i) != World.NONE && !world.isAlive(takenBy.get(i))) {
                takenBy.set(i, World.NONE);
            }
        }
    }

    /**
     * The best point for a query: within {@code maxDistance} of {@code from}, not taken by another agent, hidden from
     * the threat if asked, outside {@code minThreatDistance}; scored by closeness to {@code from}, plus a flank bonus.
     *
     * @return the point's index (and its position in {@code out}), or -1
     */
    public int nearest(TacticalQuery q, Vector2 out) {
        int best = -1;
        float bestScore = -Float.MAX_VALUE;
        float max2 = q.maxDistance * q.maxDistance;
        for (int i = 0; i < xs.size; i++) {
            int holder = takenBy.get(i);
            if (holder != World.NONE && holder != q.agent) {
                continue;
            }
            float x = xs.get(i);
            float y = ys.get(i);
            float dx = x - q.fromX;
            float dy = y - q.fromY;
            float d2 = dx * dx + dy * dy;
            if (d2 > max2) {
                continue;
            }
            float score = -(float) Math.sqrt(d2);
            if (q.hasThreat) {
                float tx = x - q.threatX;
                float ty = y - q.threatY;
                float threatDistance = (float) Math.sqrt(tx * tx + ty * ty);
                if (threatDistance < q.minThreatDistance) {
                    continue;
                }
                if (q.hiddenFromThreat && lineOfSight.clear(q.threatX, q.threatY, x, y)) {
                    continue;
                }
                if (q.hiddenFromThreat && (tx * facingX.get(i) + ty * facingY.get(i)) > 0f) {
                    continue;   // the wall is on the wrong side
                }
                if (q.flank > 0f) {
                    float mx = q.fromX - q.threatX;
                    float my = q.fromY - q.threatY;
                    float ml = (float) Math.sqrt(mx * mx + my * my);
                    if (ml > 0f && threatDistance > 0f) {
                        float sin = Math.abs(mx * ty - my * tx) / (ml * threatDistance);
                        score += q.flank * sin * q.maxDistance;   // sideways from the threat
                    }
                }
            }
            if (score > bestScore) {
                bestScore = score;
                best = i;
            }
        }
        if (best >= 0) {
            out.set(xs.get(best), ys.get(best));
        }
        return best;
    }
}
