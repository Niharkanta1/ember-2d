package dev.ember2d.box2d;

import com.badlogic.gdx.math.Vector2;
import dev.ember2d.core.PublicApi;

/**
 * Keeps {@link #anchor} on the owner and {@link #otherAnchor} at a distance (F-033): rods, and springs with a
 * {@link #frequency}. With no other entity, {@code otherAnchor} is a world point.
 */
@PublicApi
public final class DistanceJoint extends JointComponent {

    /** The other body's anchor in its local coordinates (a world point when {@code other} is null). */
    public final Vector2 otherAnchor = new Vector2();
    /** The distance to keep; 0 or less = the distance when the joint is made. */
    public float length;
    /** Spring frequency in hertz; 0 = a stiff rod. */
    public float frequency;
    /** Spring damping ratio, 0 to 1. */
    public float damping = 0.5f;
}
