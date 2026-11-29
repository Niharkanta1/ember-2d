package dev.ember2d.box2d;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.physics.box2d.Body;
import com.badlogic.gdx.physics.box2d.BodyDef;
import com.badlogic.gdx.physics.box2d.Joint;
import com.badlogic.gdx.physics.box2d.JointDef;
import com.badlogic.gdx.physics.box2d.joints.DistanceJointDef;
import com.badlogic.gdx.physics.box2d.joints.PrismaticJointDef;
import com.badlogic.gdx.physics.box2d.joints.RevoluteJointDef;
import com.badlogic.gdx.physics.box2d.joints.RopeJointDef;
import com.badlogic.gdx.physics.box2d.joints.WeldJointDef;
import com.badlogic.gdx.physics.box2d.joints.WheelJointDef;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntMap;
import dev.ember2d.core.Log;
import dev.ember2d.ecs.World;
import java.util.List;

/** Makes, checks and breaks the joints described by {@link JointComponent}s (F-033), for {@link Box2dSystem}. */
final class Joints {

    static final List<Class<? extends JointComponent>> TYPES = List.of(RevoluteJoint.class, DistanceJoint.class,
            RopeJoint.class, PrismaticJoint.class, WeldJoint.class, WheelJoint.class);
    private static final int MAX_ATTEMPTS = 10;
    private static final Log LOG = Log.get("box2d");

    private final com.badlogic.gdx.physics.box2d.World physics;
    private final IntMap<Body> bodies;
    private final List<Object> pending;
    private final Array<JointComponent> made = new Array<>();
    private final IntArray madeOwners = new IntArray();
    private final Array<JointComponent> waiting = new Array<>();
    private final IntArray waitingOwners = new IntArray();
    private final Vector2 a = new Vector2();
    private final Vector2 b = new Vector2();
    private final Vector2 axis = new Vector2();
    private Body ground;

    Joints(com.badlogic.gdx.physics.box2d.World physics, IntMap<Body> bodies, List<Object> pending) {
        this.physics = physics;
        this.bodies = bodies;
        this.pending = pending;
    }

    int count() {
        return made.size;
    }

    /** Notes the entity's joint components that still need making. */
    void collect(World world, int entity) {
        for (int i = 0; i < TYPES.size(); i++) {
            JointComponent c = world.get(entity, TYPES.get(i));
            if (c != null && c.joint == null && !c.broken && !c.failed && !waiting.contains(c, true)) {
                waiting.add(c);
                waitingOwners.add(entity);
            }
        }
    }

    /** Destroys joints whose component was removed or whose entities are gone. */
    void validate(World world) {
        for (int i = made.size - 1; i >= 0; i--) {
            JointComponent c = made.get(i);
            int owner = madeOwners.get(i);
            boolean ownerOk = world.isAlive(owner) && world.get(owner, c.getClass()) == c;
            boolean otherOk = c.other == null || c.other.isAlive(world);
            if (!ownerOk || !otherOk) {
                if (!otherOk) {
                    c.failed = true;   // the other entity is gone: not made again
                }
                destroyAt(i);
            }
        }
    }

    /** Destroys the joints attached to a body that is about to be destroyed. */
    void forgetBody(Body body) {
        for (int i = made.size - 1; i >= 0; i--) {
            Joint j = made.get(i).joint;
            if (j.getBodyA() == body || j.getBodyB() == body) {
                destroyAt(i);
            }
        }
    }

    /** Makes the waiting joints whose bodies exist. */
    void make(World world) {
        for (int i = waiting.size - 1; i >= 0; i--) {
            JointComponent c = waiting.get(i);
            int owner = waitingOwners.get(i);
            boolean done;
            if (!world.isAlive(owner) || world.get(owner, c.getClass()) != c) {
                done = true;
            } else {
                done = tryMake(world, owner, c);
                if (!done && ++c.attempts >= MAX_ATTEMPTS) {
                    LOG.warn("No " + c.getClass().getSimpleName() + " for entity " + owner + ": "
                            + (c.other == null ? "it has no body" : "it or " + c.other + " has no body")
                            + " after " + MAX_ATTEMPTS + " steps");
                    c.failed = true;
                    done = true;
                }
            }
            if (done) {
                waiting.removeIndex(i);
                waitingOwners.removeIndex(i);
            }
        }
    }

    /** Breaks joints whose reaction force is above their {@code breakForce}. */
    void checkBreaks(float inverseDelta) {
        for (int i = made.size - 1; i >= 0; i--) {
            JointComponent c = made.get(i);
            if (c.breakForce > 0f && c.joint.getReactionForce(inverseDelta).len() > c.breakForce) {
                int owner = madeOwners.get(i);
                c.broken = true;
                destroyAt(i);
                pending.add(new JointBroken(owner, c));
            }
        }
    }

    void forEach(java.util.function.Consumer<Joint> visitor) {
        for (int i = 0; i < made.size; i++) {
            visitor.accept(made.get(i).joint);
        }
    }

    void dispose() {
        for (JointComponent c : made) {
            c.joint = null;
        }
        made.clear();
        madeOwners.clear();
        waiting.clear();
        waitingOwners.clear();
        ground = null;
    }

    private void destroyAt(int i) {
        JointComponent c = made.removeIndex(i);
        madeOwners.removeIndex(i);
        physics.destroyJoint(c.joint);
        c.joint = null;
    }

    /** A static body at the origin, for joints pinned to the world (its local points are world points). */
    private Body ground() {
        if (ground == null) {
            BodyDef def = new BodyDef();
            def.type = BodyDef.BodyType.StaticBody;
            ground = physics.createBody(def);
        }
        return ground;
    }

    private boolean tryMake(World world, int owner, JointComponent c) {
        Body self = bodies.get(owner);
        if (self == null) {
            return false;
        }
        Body other;
        if (c.other == null) {
            other = ground();
        } else {
            int o = c.other.entity(world);
            if (o == World.NONE) {
                c.failed = true;
                return true;
            }
            other = bodies.get(o);
            if (other == null) {
                return false;
            }
        }
        if (other == self) {
            LOG.warn(c.getClass().getSimpleName() + " on entity " + owner + " joins the body to itself");
            c.failed = true;
            return true;
        }
        a.set(self.getWorldPoint(c.anchor));
        JointDef def = definition(c, self, other);
        def.collideConnected = c.collideConnected;
        c.joint = physics.createJoint(def);
        made.add(c);
        madeOwners.add(owner);
        return true;
    }

    /** The Box2D definition; the owner is body B for hinges, sliders, welds and wheels (limits are its motion). */
    private JointDef definition(JointComponent c, Body self, Body other) {
        if (c instanceof RevoluteJoint r) {
            RevoluteJointDef d = new RevoluteJointDef();
            d.initialize(other, self, a);
            d.enableLimit = r.limit;
            d.lowerAngle = r.lower * MathUtils.degreesToRadians;
            d.upperAngle = r.upper * MathUtils.degreesToRadians;
            d.enableMotor = r.motor;
            d.motorSpeed = r.motorSpeed * MathUtils.degreesToRadians;
            d.maxMotorTorque = r.maxMotorTorque;
            return d;
        } else if (c instanceof DistanceJoint dj) {
            DistanceJointDef d = new DistanceJointDef();
            b.set(otherPoint(other, dj.otherAnchor));
            d.initialize(self, other, a, b);
            if (dj.length > 0f) {
                d.length = dj.length;
            }
            d.frequencyHz = dj.frequency;
            d.dampingRatio = dj.damping;
            return d;
        } else if (c instanceof RopeJoint rj) {
            RopeJointDef d = new RopeJointDef();
            d.bodyA = self;
            d.bodyB = other;
            d.localAnchorA.set(c.anchor);
            d.localAnchorB.set(rj.otherAnchor);
            b.set(otherPoint(other, rj.otherAnchor));
            d.maxLength = rj.maxLength > 0f ? rj.maxLength : a.dst(b);
            return d;
        } else if (c instanceof PrismaticJoint p) {
            PrismaticJointDef d = new PrismaticJointDef();
            d.initialize(other, self, a, axis.set(p.axis).nor());
            d.enableLimit = p.limit;
            d.lowerTranslation = p.lower;
            d.upperTranslation = p.upper;
            d.enableMotor = p.motor;
            d.motorSpeed = p.motorSpeed;
            d.maxMotorForce = p.maxMotorForce;
            return d;
        } else if (c instanceof WeldJoint w) {
            WeldJointDef d = new WeldJointDef();
            d.initialize(other, self, a);
            d.frequencyHz = w.frequency;
            d.dampingRatio = w.damping;
            return d;
        } else if (c instanceof WheelJoint w) {
            WheelJointDef d = new WheelJointDef();
            d.initialize(other, self, a, axis.set(w.axis).nor());
            d.frequencyHz = w.frequency;
            d.dampingRatio = w.damping;
            d.enableMotor = w.motor;
            d.motorSpeed = w.motorSpeed * MathUtils.degreesToRadians;
            d.maxMotorTorque = w.maxMotorTorque;
            return d;
        }
        throw new IllegalStateException("Unknown joint " + c.getClass().getName());
    }

    /** The other anchor in world coordinates (for the world's ground body, local points are world points). */
    private Vector2 otherPoint(Body other, Vector2 local) {
        return other == ground ? local : other.getWorldPoint(local);
    }
}
