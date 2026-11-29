package dev.ember2d.box2d;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.physics.box2d.Joint;
import dev.ember2d.core.PublicApi;
import dev.ember2d.ecs.EntityRef;

/**
 * What every joint component has (F-033). A joint lives on the entity that owns it (which needs a {@link RigidBody})
 * and connects it to {@link #other}, or to the world when {@code other} is null. {@link Box2dSystem} makes the joint
 * once both bodies exist and destroys it with either body, or when the component is removed.
 *
 * <p>Anchors are in the owner's local coordinates (an offset from its position, turning with it), so prefabs work
 * wherever they are spawned. The fields describe the joint when it is made; changing them later has no effect, except
 * through the methods of each joint.
 */
@PublicApi
public abstract class JointComponent {

    /** The other entity, or null to pin the owner to the world. */
    public EntityRef other;
    /** The owner's anchor, in its local coordinates. */
    public final Vector2 anchor = new Vector2();
    /** Whether the two joined bodies still collide with each other. */
    public boolean collideConnected;
    /** The joint breaks when its reaction force exceeds this (newtons); 0 = unbreakable. Publishes {@link JointBroken}. */
    public float breakForce;

    // Runtime, owned by Box2dSystem.
    Joint joint;
    int attempts;
    boolean broken;
    boolean failed;

    /** True once the joint exists in the Box2D world. */
    public boolean isMade() {
        return joint != null;
    }

    /** True after the joint broke (it is not made again). */
    public boolean isBroken() {
        return broken;
    }

    /** True when the joint could not be made, or its other entity is gone (it is not made again). */
    public boolean isFailed() {
        return failed;
    }
}
