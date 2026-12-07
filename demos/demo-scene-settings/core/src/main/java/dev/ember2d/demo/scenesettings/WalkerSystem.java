package dev.ember2d.demo.scenesettings;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import dev.ember2d.core.Phase;
import dev.ember2d.ecs.EntitySystem;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.input.Input;

/** Moves {@link Walker}s along x with the "move" axis (keys or the touch joystick), inside {@code [minX, maxX]}. */
final class WalkerSystem extends EntitySystem {

    private final Input input;
    private final float minX;
    private final float maxX;
    private final Vector2 axis = new Vector2();

    WalkerSystem(World world, Input input, float minX, float maxX) {
        super(Phase.FIXED, world.family(Walker.class, Transform.class));
        this.input = input;
        this.minX = minX;
        this.maxX = maxX;
    }

    @Override
    protected void process(int entity, float delta) {
        float dx = input.axis2("move", axis).x * world().get(entity, Walker.class).speed * delta;
        Transform transform = world().get(entity, Transform.class);
        transform.position.x = MathUtils.clamp(transform.position.x + dx, minX, maxX);
    }
}
