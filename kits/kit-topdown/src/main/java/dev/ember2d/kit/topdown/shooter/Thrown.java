package dev.ember2d.kit.topdown.shooter;

import dev.ember2d.core.PublicApi;
import dev.ember2d.ecs.World;

/**
 * A thrown projectile in flight or on the ground (F-038, component), created by {@link ThrowSystem#launch}. Read
 * {@link #height} to draw the arc and {@link #fuseLeft()} for a warning.
 */
@PublicApi
public final class Thrown {

    public ThrowDef def;
    public int thrower = World.NONE;
    /** The thrower's team when thrown (0 for none). */
    public int team;
    public float fromX;
    public float fromY;
    public float toX;
    public float toY;
    /** Seconds in the air. */
    public float flight;
    /** Seconds since the throw. */
    public float elapsed;
    /** Runtime: height above the ground, for drawing. */
    public float height;
    public boolean landed;

    /** Seconds until it explodes. */
    public float fuseLeft() {
        return def == null ? 0f : Math.max(0f, def.fuse - elapsed);
    }
}
