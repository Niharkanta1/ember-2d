package dev.ember2d.box2d;

import dev.ember2d.core.PublicApi;

/**
 * Water (F-033): put it on an entity with a sensor box {@link RigidBody} (not rotated). Dynamic bodies inside float by
 * their submerged area (a crate of density 0.5 floats half under water of density 1), are slowed by drag and pushed
 * by the flow. Bodies with gravity scale 0 (a platformer hero on the Box2D motor) are not pushed; use
 * {@link EnteredWater} and {@link LeftWater} for them.
 */
@PublicApi
public final class Buoyancy {

    /** The water's density; bodies less dense than this float. */
    public float density = 1f;
    /** Slows motion through the water. */
    public float linearDrag = 2f;
    /** Slows turning in the water. */
    public float angularDrag = 1f;
    /** The current, in world units per second: bodies drift towards it. */
    public float flowX;
    public float flowY;
}
