package dev.ember2d.kit.platformer;

import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.collision.Actor;
import dev.ember2d.collision.Collision;
import dev.ember2d.collision.Direction;
import dev.ember2d.collision.MoveResult;
import dev.ember2d.core.PublicApi;
import dev.ember2d.ecs.World;
import java.util.Objects;

/**
 * The kinematic platformer motor (F-032): the engine's precise, deterministic {@link Collision} for entities with an
 * {@code Actor} and a {@code Collider}. Standing on a {@link MovingPlatform} reports its velocity as the ground's.
 */
@PublicApi
public final class CollisionMotor implements PlatformerMotor {

    private final Collision collision;
    private final Rectangle box = new Rectangle();
    private World world;

    public CollisionMotor(Collision collision) {
        this.collision = Objects.requireNonNull(collision, "collision");
    }

    @Override
    public void attach(World world) {
        this.world = world;
    }

    @Override
    public Class<?> marker() {
        return Actor.class;
    }

    @Override
    public MoveResult moveAndSlide(int entity, float dx, float dy, float delta) {
        return collision.moveAndSlide(entity, dx, dy);
    }

    @Override
    public boolean touching(int entity, Direction side) {
        return collision.isTouching(entity, side);
    }

    @Override
    public int groundEntity(int entity) {
        Actor actor = world.get(entity, Actor.class);
        return actor == null ? World.NONE : actor.hitEntityY;
    }

    @Override
    public Vector2 groundVelocity(int entity, Vector2 out) {
        int below = groundEntity(entity);
        MovingPlatform platform = below == World.NONE ? null : world.get(below, MovingPlatform.class);
        return platform == null ? out.setZero() : out.set(platform.velocityX(), platform.velocityY());
    }

    @Override
    public void dropThrough(int entity, int ticks) {
        world.get(entity, Actor.class).dropThroughTicks = ticks;
    }

    @Override
    public int overlapping(int entity, IntArray out) {
        return collision.overlapBox(collision.bounds(entity, box), ~0, out);
    }
}
