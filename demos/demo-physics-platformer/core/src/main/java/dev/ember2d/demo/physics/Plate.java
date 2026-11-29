package dev.ember2d.demo.physics;

import dev.ember2d.ecs.EntityRef;

/** A pressure plate: while the hero or a crate is on it, its door slides up (F-033). */
public final class Plate {

    /** The door: an entity with a {@code PrismaticJoint}. */
    public EntityRef door;
    /** Something is on it (runtime). */
    public boolean pressed;
}
