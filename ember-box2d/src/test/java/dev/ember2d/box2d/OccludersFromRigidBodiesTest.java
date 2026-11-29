package dev.ember2d.box2d;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.core.Phase;
import dev.ember2d.core.internal.TimeState;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.light.LightOccluder;
import dev.ember2d.light.OccluderShape;
import org.junit.jupiter.api.Test;

/** Occluders kept on rigid bodies (F-031, F-006B); no Box2D world is needed. */
class OccludersFromRigidBodiesTest {

    final World world = new World(false);
    final TimeState time = new TimeState(1f / 60f);

    int body(BodyType type, BodyShape shape, int category) {
        int e = world.create();
        world.add(e, new Transform());
        RigidBody rb = world.add(e, new RigidBody());
        rb.type = type;
        rb.shape = shape;
        rb.category = category;
        return e;
    }

    @Test
    void bodiesInTheMaskGetMatchingOccluders() {
        world.addSystem(new OccludersFromRigidBodies(world, 0b0110, 4));
        int crate = body(BodyType.DYNAMIC, BodyShape.BOX, 0b0010);
        world.get(crate, RigidBody.class).width = 2f;
        world.get(crate, RigidBody.class).height = 1f;
        world.get(crate, RigidBody.class).offset.set(0f, 0.5f);
        int floor = body(BodyType.STATIC, BodyShape.BOX, 0b0100);
        int ball = body(BodyType.DYNAMIC, BodyShape.CIRCLE, 0b0010);
        world.get(ball, RigidBody.class).radius = 0.75f;
        int sensor = body(BodyType.DYNAMIC, BodyShape.BOX, 0b0010);
        world.get(sensor, RigidBody.class).sensor = true;
        int other = body(BodyType.DYNAMIC, BodyShape.BOX, 0b1000);

        world.runPhase(Phase.LATE, time);

        LightOccluder o = world.get(crate, LightOccluder.class);
        assertThat(o.shape).isEqualTo(OccluderShape.BOX);
        assertThat(o.box.x).as("centred like Box2D's box").isEqualTo(-1f);
        assertThat(o.box.y).isEqualTo(0f);
        assertThat(o.box.width).isEqualTo(2f);
        assertThat(o.isStatic).isFalse();
        assertThat(o.layers).isEqualTo(4);
        assertThat(world.get(floor, LightOccluder.class).isStatic).isTrue();
        assertThat(world.get(ball, LightOccluder.class).shape).isEqualTo(OccluderShape.CIRCLE);
        assertThat(world.get(ball, LightOccluder.class).radius).isEqualTo(0.75f);
        assertThat(world.get(sensor, LightOccluder.class)).as("sensors block nothing").isNull();
        assertThat(world.get(other, LightOccluder.class)).as("category not in the mask").isNull();
    }

    @Test
    void anOffsetCircleBecomesAPolygonAroundTheOffset() {
        RigidBody rb = new RigidBody();
        rb.shape = BodyShape.CIRCLE;
        rb.radius = 1f;
        rb.offset.set(2f, 0f);
        LightOccluder o = new LightOccluder();
        OccludersFromRigidBodies.shape(rb, o);

        assertThat(o.shape).isEqualTo(OccluderShape.POLYGON);
        assertThat(o.points.length / 2).isEqualTo(20);
        assertThat(o.points[0]).as("first point: offset + radius along x").isEqualTo(3f);
        assertThat(o.points[1]).isEqualTo(0f);
    }

    @Test
    void shapeChangesAreFollowed() {
        world.addSystem(new OccludersFromRigidBodies(world, ~0, 1));
        int crate = body(BodyType.DYNAMIC, BodyShape.BOX, 1);
        world.runPhase(Phase.LATE, time);
        world.get(crate, RigidBody.class).width = 3f;
        world.runPhase(Phase.LATE, time);
        assertThat(world.get(crate, LightOccluder.class).box.width).isEqualTo(3f);
    }
}
