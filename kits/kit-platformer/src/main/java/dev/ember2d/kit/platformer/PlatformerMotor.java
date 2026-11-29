package dev.ember2d.kit.platformer;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.collision.Direction;
import dev.ember2d.collision.MoveResult;
import dev.ember2d.core.PublicApi;
import dev.ember2d.ecs.World;

/**
 * What {@link PlatformerSystem} asks of the physics that moves its bodies (F-032, ADR-024). The system keeps all the
 * feel logic (acceleration, jumps, coyote time, dash, walls, ladders); the motor only moves the body and answers
 * contact questions. {@link CollisionMotor} uses the engine's kinematic collision; the {@code kit-platformer-box2d}
 * module adds a Box2D motor.
 */
@PublicApi
public interface PlatformerMotor {

    /** Called once by the {@link PlatformerSystem} that uses this motor, before its first step. */
    default void attach(World world) {
    }

    /** The component an entity needs (besides {@code Transform} and {@link PlatformerBody}) to be moved. */
    Class<?> marker();

    /**
     * Moves the body by ({@code dx}, {@code dy}) world units this fixed step of {@code delta} seconds, sliding along
     * what it hits. The result is valid until the next call; {@code hitX}/{@code hitY} tell the system to stop that
     * axis.
     */
    MoveResult moveAndSlide(int entity, float dx, float dy, float delta);

    /** Something solid touches the body on that side. */
    boolean touching(int entity, Direction side);

    /** The entity the body stands on, or {@code World.NONE} (in the air, or on a tile). */
    int groundEntity(int entity);

    /** The velocity of what the body stands on, in world units per second (zero in the air or on static ground). */
    Vector2 groundVelocity(int entity, Vector2 out);

    /** One-way platforms let the body through for the next {@code ticks} fixed steps. */
    void dropThrough(int entity, int ticks);

    /** Adds the entities whose shapes overlap the body (ladders) to {@code out}, returning how many were added. */
    int overlapping(int entity, IntArray out);

    /** The body started climbing a ladder. */
    default void beginClimb(int entity) {
    }

    /** The body stopped climbing. */
    default void endClimb(int entity) {
    }
}
