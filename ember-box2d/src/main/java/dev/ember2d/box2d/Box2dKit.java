package dev.ember2d.box2d;

import dev.ember2d.core.PublicApi;
import dev.ember2d.data.ComponentRegistry;

/** Registers the Box2D module's components (F-006B) so prefabs and Tiled objects can use them. */
@PublicApi
public final class Box2dKit {

    private Box2dKit() {
    }

    /** {@link RigidBody}, the joints, {@link Buoyancy}, {@link Breakable} and {@link Grabbable} (F-033). */
    public static void register(ComponentRegistry registry) {
        registry.register(RigidBody.class, RigidBody::new)
                .register(RevoluteJoint.class, RevoluteJoint::new)
                .register(DistanceJoint.class, DistanceJoint::new)
                .register(RopeJoint.class, RopeJoint::new)
                .register(PrismaticJoint.class, PrismaticJoint::new)
                .register(WeldJoint.class, WeldJoint::new)
                .register(WheelJoint.class, WheelJoint::new)
                .register(Buoyancy.class, Buoyancy::new)
                .register(Breakable.class, Breakable::new)
                .register(Grabbable.class, Grabbable::new);
    }
}
