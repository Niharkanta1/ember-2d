package dev.ember2d.demo.scenedata;

import com.badlogic.gdx.math.MathUtils;
import dev.ember2d.core.Phase;
import dev.ember2d.ecs.EntitySystem;
import dev.ember2d.ecs.World;
import dev.ember2d.render.Text;

/** Moves every {@link Bob} entity's text offset along a sine wave. */
final class BobSystem extends EntitySystem {

    BobSystem(World world) {
        super(Phase.UPDATE, world.family(Bob.class, Text.class));
    }

    @Override
    protected void process(int entity, float delta) {
        Bob bob = world().get(entity, Bob.class);
        bob.time += delta;
        world().get(entity, Text.class).offset.y = MathUtils.sin(bob.time * bob.speed) * bob.amplitude;
    }
}
