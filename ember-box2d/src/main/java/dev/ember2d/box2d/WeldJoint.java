package dev.ember2d.box2d;

import dev.ember2d.core.PublicApi;

/**
 * Glues the owner to the other body (or the world) at {@link #anchor} (F-033). With a {@link #breakForce} it makes
 * breakable structures; with a {@link #frequency} it bends softly.
 */
@PublicApi
public final class WeldJoint extends JointComponent {

    /** Softness in hertz; 0 = rigid. */
    public float frequency;
    public float damping = 0.5f;
}
