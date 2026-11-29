package dev.ember2d.box2d;

import com.badlogic.gdx.math.Vector2;
import dev.ember2d.core.PublicApi;

/**
 * The owner is a wheel on the other body (the chassis): it turns freely and is sprung along {@link #axis} (F-033).
 * Carts and carriages.
 */
@PublicApi
public final class WheelJoint extends JointComponent {

    /** The suspension direction in world coordinates when the joint is made. */
    public final Vector2 axis = new Vector2(0f, 1f);
    /** Suspension frequency in hertz. */
    public float frequency = 4f;
    public float damping = 0.7f;
    public boolean motor;
    /** Degrees per second. */
    public float motorSpeed;
    public float maxMotorTorque = 50f;
}
