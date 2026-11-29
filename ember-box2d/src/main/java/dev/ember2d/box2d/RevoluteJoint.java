package dev.ember2d.box2d;

import com.badlogic.gdx.math.MathUtils;
import dev.ember2d.core.PublicApi;

/**
 * A hinge at {@link #anchor} (F-033): seesaws, wheels, swinging lamps, doors, rope and chain links. Angles in degrees,
 * measured from the angle between the bodies when the joint is made.
 */
@PublicApi
public final class RevoluteJoint extends JointComponent {

    public boolean limit;
    public float lower = -45f;
    public float upper = 45f;
    public boolean motor;
    /** Degrees per second. */
    public float motorSpeed;
    public float maxMotorTorque = 100f;

    /** The current angle in degrees (0 before the joint exists). */
    public float angle() {
        return joint instanceof com.badlogic.gdx.physics.box2d.joints.RevoluteJoint j
                ? j.getJointAngle() * MathUtils.radiansToDegrees : 0f;
    }

    /** Changes the motor speed of a made joint, in degrees per second. */
    public void setMotorSpeed(float degreesPerSecond) {
        motorSpeed = degreesPerSecond;
        if (joint instanceof com.badlogic.gdx.physics.box2d.joints.RevoluteJoint j) {
            j.setMotorSpeed(degreesPerSecond * MathUtils.degreesToRadians);
            j.getBodyB().setAwake(true);
        }
    }
}
