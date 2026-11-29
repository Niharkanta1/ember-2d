package dev.ember2d.box2d;

import com.badlogic.gdx.math.Vector2;
import dev.ember2d.core.PublicApi;

/**
 * A maximum distance between {@link #anchor} and {@link #otherAnchor} (F-033): soft tethers that go slack. With no
 * other entity, {@code otherAnchor} is a world point.
 */
@PublicApi
public final class RopeJoint extends JointComponent {

    /** The other body's anchor in its local coordinates (a world point when {@code other} is null). */
    public final Vector2 otherAnchor = new Vector2();
    /** The longest distance; 0 or less = the distance when the joint is made. */
    public float maxLength;
}
