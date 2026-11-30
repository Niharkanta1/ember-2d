package dev.ember2d.kit.topdown.shooter;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.collision.TileGrid;
import dev.ember2d.core.Phase;
import dev.ember2d.core.PublicApi;
import dev.ember2d.ecs.EntitySystem;
import dev.ember2d.ecs.Family;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.event.EventBus;
import dev.ember2d.kit.common.Health;
import dev.ember2d.kit.common.HealthSystem;
import dev.ember2d.kit.common.Team;
import java.util.Objects;

/**
 * Flies and explodes {@link Thrown} projectiles (F-038, grenades), in {@code FIXED}. {@link WeaponSystem} launches
 * them for weapons with a {@link ThrowDef}; AI actions call {@link #launch} directly. With a tile grid, a throw that
 * would land in a solid cell lands on the last free cell before it (it flies over walls). Publishes the reused
 * {@link ShotEvents.Thrown} and {@link ShotEvents.Exploded}.
 */
@PublicApi
public final class ThrowSystem extends EntitySystem {

    private final HealthSystem health;
    private final EventBus events;
    private final Family targets;
    private final ShotEvents.Thrown thrownEvent = new ShotEvents.Thrown();
    private final ShotEvents.Exploded exploded = new ShotEvents.Exploded();
    private TileGrid grid;

    public ThrowSystem(World world, HealthSystem health, EventBus events) {
        super(Phase.FIXED, world.family(Thrown.class, Transform.class));
        this.health = Objects.requireNonNull(health, "health");
        this.events = Objects.requireNonNull(events, "events");
        targets = world.family(Health.class, Transform.class);
    }

    /** Throws land on free cells of this grid (null: anywhere). */
    public void setGrid(TileGrid grid) {
        this.grid = grid;
    }

    /**
     * Throws a projectile from a point along a direction for a distance (clamped to the definition's range; 0 or less
     * throws the full range). Returns the projectile entity (added when the running system ends).
     */
    public int launch(int thrower, ThrowDef def, float x, float y, float dirX, float dirY, float distance) {
        Objects.requireNonNull(def, "def");
        float len = (float) Math.sqrt(dirX * dirX + dirY * dirY);
        if (len < 1e-5f) {
            dirX = 1f;
            dirY = 0f;
        } else {
            dirX /= len;
            dirY /= len;
        }
        float d = distance <= 0f ? def.range : Math.min(distance, def.range);
        if (grid != null) {
            d = landing(x, y, dirX, dirY, d);
        }
        World w = world();
        int e = w.create();
        w.add(e, new Transform()).teleport(x, y);
        Thrown t = w.add(e, new Thrown());
        t.def = def;
        t.thrower = thrower;
        Team team = thrower != World.NONE && w.isAlive(thrower) ? w.get(thrower, Team.class) : null;
        t.team = team == null ? 0 : team.id;
        t.fromX = x;
        t.fromY = y;
        t.toX = x + dirX * d;
        t.toY = y + dirY * d;
        t.flight = d / def.speed;
        thrownEvent.entity = e;
        thrownEvent.thrower = thrower;
        thrownEvent.x = t.toX;
        thrownEvent.y = t.toY;
        thrownEvent.fuse = def.fuse;
        events.publish(thrownEvent);
        return e;
    }

    /** The distance to the last free cell at or before {@code d} along the line. */
    private float landing(float x, float y, float dx, float dy, float d) {
        float step = Math.min(grid.cellWidth(), grid.cellHeight()) * 0.25f;
        for (float s = d; s > 0f; s -= step) {
            if (free(x + dx * s, y + dy * s)) {
                return s;
            }
        }
        return 0f;
    }

    private boolean free(float x, float y) {
        int cx = grid.cellX(x);
        int cy = grid.cellY(y);
        return cx >= 0 && cy >= 0 && cx < grid.width() && cy < grid.height() && !grid.solid(cx, cy);
    }

    @Override
    protected void process(int entity, float delta) {
        Thrown t = world().get(entity, Thrown.class);
        Vector2 p = world().get(entity, Transform.class).position;
        t.elapsed += delta;
        if (!t.landed) {
            float k = t.flight <= 0f ? 1f : Math.min(1f, t.elapsed / t.flight);
            p.set(t.fromX + (t.toX - t.fromX) * k, t.fromY + (t.toY - t.fromY) * k);
            t.height = 4f * t.def.arc * k * (1f - k);
            if (k >= 1f) {
                t.landed = true;
                t.height = 0f;
            }
        }
        if (t.landed && t.elapsed >= t.def.fuse) {
            explode(entity, t, p.x, p.y);
        }
    }

    private void explode(int entity, Thrown t, float x, float y) {
        World w = world();
        ThrowDef def = t.def;
        IntArray list = targets.entities();
        float r2 = def.radius * def.radius;
        int hits = 0;
        for (int i = 0; i < list.size; i++) {
            int target = list.get(i);
            Vector2 q = w.get(target, Transform.class).position;
            float dx = q.x - x;
            float dy = q.y - y;
            float d2 = dx * dx + dy * dy;
            if (d2 > r2) {
                continue;
            }
            Team team = w.get(target, Team.class);
            if (!def.friendlyFire && t.team != 0 && team != null && team.id == t.team) {
                continue;
            }
            float d = (float) Math.sqrt(d2);
            float kx = d < 1e-4f ? 0f : dx / d * def.knockback;
            float ky = d < 1e-4f ? 0f : dy / d * def.knockback;
            int source = t.thrower != World.NONE && w.isAlive(t.thrower) ? t.thrower : World.NONE;
            if (health.damage(target, def.damage, source, kx, ky)) {
                hits++;
            }
        }
        exploded.entity = entity;
        exploded.thrower = t.thrower;
        exploded.x = x;
        exploded.y = y;
        exploded.radius = def.radius;
        exploded.hits = hits;
        events.publish(exploded);
        w.destroy(entity);
    }
}
