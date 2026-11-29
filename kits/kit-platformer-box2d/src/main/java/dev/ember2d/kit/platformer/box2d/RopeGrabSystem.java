package dev.ember2d.kit.platformer.box2d;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.box2d.Grabbable;
import dev.ember2d.box2d.RevoluteJoint;
import dev.ember2d.box2d.RigidBody;
import dev.ember2d.core.Phase;
import dev.ember2d.core.PublicApi;
import dev.ember2d.ecs.EntitySystem;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.input.Input;
import dev.ember2d.kit.platformer.PlatformerBody;
import java.util.Objects;

/**
 * Grabbing and swinging on ropes for characters with a {@link RopeGrab} (F-032, F-033). Grabbing adds a
 * {@code RevoluteJoint} from the character's hands to the {@code Grabbable} body and hands the character to Box2D
 * ({@link Box2dMotor#hang}); letting go removes it and gives the kit back its velocity. Register it before the
 * {@code PlatformerSystem}.
 */
@PublicApi
public final class RopeGrabSystem extends EntitySystem {

    /** Ticks to wait for the joint to be made before giving up the grab. */
    private static final int JOINT_WAIT_TICKS = 5;

    private final Box2dMotor motor;
    private final Input input;
    private final Vector2 move = new Vector2();
    private final Vector2 velocity = new Vector2();
    private final IntArray found = new IntArray();

    public RopeGrabSystem(World world, Box2dMotor motor, Input input) {
        super(Phase.FIXED, world.family(Transform.class, PlatformerBody.class, RopeGrab.class, RigidBody.class));
        this.motor = Objects.requireNonNull(motor, "motor");
        this.input = Objects.requireNonNull(input, "input");
    }

    @Override
    protected void process(int entity, float delta) {
        RopeGrab grab = world().get(entity, RopeGrab.class);
        PlatformerBody body = world().get(entity, PlatformerBody.class);
        if (input.hasAction(body.moveAxis)) {
            input.axis2(body.moveAxis, move);
        } else {
            move.setZero();
        }
        if (grab.hanging) {
            hang(entity, grab, body);
        } else {
            if (grab.cooldown > 0) {
                grab.cooldown--;
            } else if (!body.grounded() && !body.climbing() && (grab.autoGrab || move.y > 0.5f)) {
                tryGrab(entity, grab, body);
            }
        }
    }

    private void tryGrab(int entity, RopeGrab grab, PlatformerBody body) {
        found.clear();
        motor.overlapping(entity, found);
        for (int i = 0; i < found.size; i++) {
            int other = found.get(i);
            if (world().has(other, Grabbable.class) && world().has(other, RigidBody.class)) {
                RevoluteJoint hands = world().add(entity, new RevoluteJoint());
                hands.anchor.set(grab.handX, grab.handY);
                hands.other = world().ref(other);
                grab.hanging = true;
                grab.held = other;
                grab.waitTicks = 0;
                body.locked = true;
                motor.hang(entity, true);
                return;
            }
        }
    }

    private void hang(int entity, RopeGrab grab, PlatformerBody body) {
        RevoluteJoint hands = world().get(entity, RevoluteJoint.class);
        boolean lost = hands == null || hands.isBroken() || hands.isFailed() || !world().isAlive(grab.held)
                || (!hands.isMade() && ++grab.waitTicks > JOINT_WAIT_TICKS);
        boolean jump = input.hasAction(body.jumpAction) && input.justPressed(body.jumpAction);
        if (lost || jump || move.y < -0.5f) {
            release(entity, grab, body, jump && !lost);
            return;
        }
        if (move.x != 0f) {
            RigidBody rb = world().get(entity, RigidBody.class);
            float along = rb.velocity(velocity).x * Math.signum(move.x);
            if (along < grab.maxSwingSpeed) {
                rb.applyForce(move.x * grab.swingForce, 0f);
            }
        }
    }

    private void release(int entity, RopeGrab grab, PlatformerBody body, boolean jump) {
        world().remove(entity, RevoluteJoint.class);
        motor.hang(entity, false);
        world().get(entity, RigidBody.class).velocity(velocity);
        body.vx = velocity.x;
        body.vy = velocity.y + (jump ? grab.releaseJumpSpeed : 0f);
        body.locked = false;
        grab.hanging = false;
        grab.held = World.NONE;
        grab.cooldown = grab.regrabTicks;
    }
}
