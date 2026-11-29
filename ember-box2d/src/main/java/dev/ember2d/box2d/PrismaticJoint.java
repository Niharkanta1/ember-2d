package dev.ember2d.box2d;

import com.badlogic.gdx.math.Vector2;
import dev.ember2d.core.PublicApi;

/**
 * The owner slides along {@link #axis} relative to the other body or the world, without turning (F-033): pistons,
 * elevators, sliding doors. Translations in world units from where the joint is made.
 */
@PublicApi
public final class PrismaticJoint extends JointComponent {

    /** The direction of travel in world coordinates when the joint is made (normalised). */
    public final Vector2 axis = new Vector2(0f, 1f);
    public boolean limit;
    public float lower;
    public float upper = 2f;
    public boolean motor;
    /** World units per second along the axis. */
    public float motorSpeed;
    public float maxMotorForce = 100f;

    /** The current translation along the axis (0 before the joint exists). */
    public float translation() {
        return joint instanceof com.badlogic.gdx.physics.box2d.joints.PrismaticJoint j ? j.getJointTranslation() : 0f;
    }

    /** Changes the motor speed of a made joint. */
    public void setMotorSpeed(float speed) {
        motorSpeed = speed;
        if (joint instanceof com.badlogic.gdx.physics.box2d.joints.PrismaticJoint j) {
            j.setMotorSpeed(speed);
            j.getBodyB().setAwake(true);
        }
    }
}
