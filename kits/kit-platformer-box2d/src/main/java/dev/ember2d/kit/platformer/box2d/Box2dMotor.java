package dev.ember2d.kit.platformer.box2d;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntMap;
import dev.ember2d.box2d.BodyShape;
import dev.ember2d.box2d.BodyType;
import dev.ember2d.box2d.Box2dSystem;
import dev.ember2d.box2d.ContactList;
import dev.ember2d.box2d.RigidBody;
import dev.ember2d.collision.Direction;
import dev.ember2d.collision.MoveResult;
import dev.ember2d.collision.RayHit;
import dev.ember2d.core.Log;
import dev.ember2d.core.PublicApi;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.kit.platformer.PlatformerBody;
import dev.ember2d.kit.platformer.PlatformerMotor;
import java.util.Objects;

/**
 * The platformer kit inside a Box2D world (F-032, ADR-024). The character is a dynamic {@link RigidBody} (a box) that
 * the motor prepares before Box2D makes it: fixed rotation, no friction, gravity scale 0 (the kit applies its own
 * gravity, so the feel settings mean the same as with the kinematic motor), chamfered corners, and the density that
 * gives it {@link PlatformerBody#mass}.
 *
 * <p>Each fixed step the kit's velocity becomes the body's velocity: along the ground's surface on slopes, plus the
 * velocity of what it stands on (riding platforms, seesaws, rolling logs). Box2D then resolves the contacts. Ground,
 * walls and ceilings are read from the contacts of the last step, so they are one step behind the move. Pushing a
 * dynamic body slows the character by the mass ratio; bodies heavier than {@link PlatformerBody#maxPushMass} block
 * it. Walking off a step or over a crest snaps it down by up to {@link PlatformerBody#snapDistance}.
 *
 * <p>Register the {@code PlatformerSystem} using this motor before the {@link Box2dSystem}, so the step uses this
 * tick's velocity. For knockback, set the {@link PlatformerBody}'s {@code vx}/{@code vy}: impulses on the character's
 * body are replaced by the kit's velocity on the next step.
 */
@PublicApi
public final class Box2dMotor implements PlatformerMotor {

    private static final Log LOG = Log.get("platformer");
    /** Contacts pointing down at least this much are ceilings. */
    private static final float CEILING_COS = 0.7f;
    private static final float CHAMFER = 0.15f;
    private static final int SWEEP_STEPS = 300;

    private final Box2dSystem physics;
    private final IntMap<State> states = new IntMap<>();
    private final ContactList contacts = new ContactList();
    private final MoveResult result = new MoveResult();
    private final RayHit ray = new RayHit();
    private final Vector2 tmp = new Vector2();
    private World world;
    private long lastSweep;

    public Box2dMotor(Box2dSystem physics) {
        this.physics = Objects.requireNonNull(physics, "physics");
    }

    @Override
    public void attach(World world) {
        this.world = world;
    }

    @Override
    public Class<?> marker() {
        return RigidBody.class;
    }

    @Override
    public MoveResult moveAndSlide(int entity, float dx, float dy, float delta) {
        State s = refresh(entity);
        RigidBody rb = world.get(entity, RigidBody.class);
        PlatformerBody pb = world.get(entity, PlatformerBody.class);
        result.hitX = false;
        result.hitY = false;
        result.entityX = World.NONE;
        result.entityY = World.NONE;
        result.normalX = 0f;
        result.normalY = 0f;
        if (delta <= 0f) {
            return result;
        }
        if (s.hanging) {
            rb.velocity(tmp);   // swinging under Box2D's gravity: the kit follows the body
            if (pb != null) {
                pb.vx = tmp.x;
                pb.vy = tmp.y;
            }
            return result;
        }
        float vx = dx / delta;
        float vy = dy / delta;

        // Pushing: a dynamic body on the side we move towards.
        int side = vx > 0f ? 1 : vx < 0f ? -1 : 0;
        int k = side > 0 ? 1 : 0;
        if (side != 0 && s.wall[k]) {
            float otherMass = s.wallMass[k];
            if (s.wallDynamic[k] && otherMass <= (pb == null ? 6f : pb.maxPushMass)) {
                float mass = pb == null ? 1f : pb.mass;
                vx *= Math.min(1f, mass / Math.max(otherMass, 1e-3f));   // a crate twice as heavy: half speed
            } else {
                result.hitX = true;
                result.entityX = s.wallEntity[k];
                result.normalX = -side;
                vx = 0f;
            }
        }

        if (s.climbing && dy < 0f) {
            dropThrough(entity, 2);   // climbing down a ladder through a one-way platform
        }
        boolean falling = vy <= 0f;
        if (s.ground && falling && s.climbing) {
            result.hitY = true;   // climbed down to the ground
            result.entityY = s.groundEntity;
            result.normalY = 1f;
            vy = 0f;
        } else if (s.ground && falling) {
            // On the ground: run along its surface, ride its motion, and stop the kit's gravity.
            float nx = s.groundNormalX;
            float ny = s.groundNormalY;
            float speed = vx;
            vx = speed * ny;    // the tangent (ny, -nx) scaled to keep the run speed along the slope
            vy = -speed * nx;
            vx += s.groundVx;
            vy += s.groundVy;
            if (s.snap > 0f) {
                vy -= s.snap / delta;   // step down onto the ground found below
            }
            result.hitY = true;
            result.entityY = s.groundEntity;
            result.normalX = nx;
            result.normalY = ny;
        } else if (!falling && s.ceiling) {
            result.hitY = true;
            result.normalY = -1f;
            vy = Math.min(vy, 0f);
        }
        rb.setVelocity(vx, vy);
        return result;
    }

    @Override
    public boolean touching(int entity, Direction side) {
        State s = refresh(entity);
        return switch (side) {
            case DOWN -> s.ground;
            case UP -> s.ceiling;
            case LEFT -> s.wall[0];
            case RIGHT -> s.wall[1];
        };
    }

    @Override
    public int groundEntity(int entity) {
        State s = refresh(entity);
        return s.ground ? s.groundEntity : World.NONE;
    }

    @Override
    public Vector2 groundVelocity(int entity, Vector2 out) {
        State s = refresh(entity);
        return s.ground ? out.set(s.groundVx, s.groundVy) : out.setZero();
    }

    @Override
    public void dropThrough(int entity, int ticks) {
        physics.dropThrough(entity, ticks);
        State s = refresh(entity);
        s.dropUntil = physics.steps() + ticks + 1;
        if (s.ground && s.groundOneWay) {
            clearGround(s);   // this step already: no standing on (or snapping to) the platform being left
        }
    }

    @Override
    public int overlapping(int entity, IntArray out) {
        RigidBody rb = world.get(entity, RigidBody.class);
        Transform t = world.get(entity, Transform.class);
        if (rb == null || t == null) {
            return 0;
        }
        float cx = t.position.x + rb.offset.x;
        float cy = t.position.y + rb.offset.y;
        int start = out.size;
        physics.queryBox(cx - rb.width / 2f, cy - rb.height / 2f, cx + rb.width / 2f, cy + rb.height / 2f, ~0, out);
        for (int i = out.size - 1; i >= start; i--) {
            if (out.get(i) == entity) {
                out.removeIndex(i);
            }
        }
        return out.size - start;
    }

    @Override
    public void beginClimb(int entity) {
        state(entity).climbing = true;
    }

    @Override
    public void endClimb(int entity) {
        state(entity).climbing = false;
    }

    /**
     * Hands the body to Box2D (hanging from a rope: world gravity, no velocity from the kit) or takes it back. Used
     * by {@link RopeGrabSystem}.
     */
    public void hang(int entity, boolean hanging) {
        State s = state(entity);
        if (s.hanging == hanging) {
            return;
        }
        s.hanging = hanging;
        RigidBody rb = world.get(entity, RigidBody.class);
        if (rb != null) {
            rb.setGravityScale(hanging ? 1f : 0f);
        }
    }

    /** True while {@link #hang} has handed the body to Box2D. */
    public boolean isHanging(int entity) {
        State s = states.get(entity);
        return s != null && s.hanging;
    }

    /** Forgets an entity's cached state (called automatically when the entity is gone). */
    public void forget(int entity) {
        states.remove(entity);
    }

    /** Per character: the last step's contacts, classified, plus setup flags. */
    private static final class State {
        boolean prepared;
        long step = -1;
        boolean ground;
        float groundNormalX;
        float groundNormalY = 1f;
        float groundVx;
        float groundVy;
        int groundEntity = World.NONE;
        float snap;
        boolean wasGround;
        boolean groundOneWay;
        long dropUntil;
        boolean ceiling;
        boolean climbing;
        boolean hanging;
        /** Index 0 = left, 1 = right. */
        final boolean[] wall = new boolean[2];
        final int[] wallEntity = {World.NONE, World.NONE};
        final float[] wallMass = new float[2];
        final boolean[] wallDynamic = new boolean[2];
    }

    private State state(int entity) {
        State s = states.get(entity);
        if (s == null) {
            s = new State();
            states.put(entity, s);
        }
        return s;
    }

    /** Reads and classifies the entity's contacts once per physics step. */
    private State refresh(int entity) {
        State s = state(entity);
        RigidBody rb = world.get(entity, RigidBody.class);
        PlatformerBody pb = world.get(entity, PlatformerBody.class);
        if (!s.prepared && rb != null) {
            prepare(entity, rb, pb);
            s.prepared = true;
        }
        long step = physics.steps();
        if (s.step == step) {
            return s;
        }
        if (step >= lastSweep + SWEEP_STEPS) {
            sweep();
            lastSweep = step;
        }
        s.step = step;
        s.wasGround = s.ground;
        clearGround(s);
        s.ceiling = false;
        boolean dropping = step < s.dropUntil;
        for (int k = 0; k < 2; k++) {
            s.wall[k] = false;
            s.wallEntity[k] = World.NONE;
            s.wallMass[k] = 0f;
            s.wallDynamic[k] = false;
        }
        if (rb == null || !rb.hasBody()) {
            return s;
        }
        float groundCos = MathUtils.cosDeg(pb == null ? 50f : pb.maxGroundAngle);
        float best = -2f;
        int n = physics.contacts(entity, contacts);
        for (int i = 0; i < n; i++) {
            float nx = contacts.normalX(i);
            float ny = contacts.normalY(i);
            if (ny >= groundCos) {
                if (dropping && contacts.otherOneWay(i)) {
                    continue;
                }
                if (ny > best) {
                    best = ny;
                    s.ground = true;
                    s.groundOneWay = contacts.otherOneWay(i);
                    s.groundNormalX = nx;
                    s.groundNormalY = ny;
                    s.groundEntity = contacts.other(i);
                    s.groundVx = contacts.otherVelocityX(i);
                    s.groundVy = contacts.otherVelocityY(i);
                }
            } else if (ny <= -CEILING_COS) {
                s.ceiling = true;
            } else if (!contacts.otherOneWay(i)) {
                // walls and slopes too steep to stand on
                int k = nx > 0f ? 0 : 1;   // pushed to the right: the wall is on the left
                if (!s.wall[k] || !contacts.otherDynamic(i)) {   // prefer reporting what cannot be pushed
                    s.wall[k] = true;
                    s.wallEntity[k] = contacts.other(i);
                    s.wallMass[k] = contacts.otherMass(i);
                    s.wallDynamic[k] = contacts.otherDynamic(i);
                }
            }
        }
        if (!s.ground && s.wasGround && !s.climbing && !dropping && pb != null && pb.vy <= 0f
                && pb.snapDistance > 0f) {
            snap(entity, s, rb, pb, groundCos);
        }
        return s;
    }

    private static void clearGround(State s) {
        s.ground = false;
        s.groundOneWay = false;
        s.snap = 0f;
        s.groundEntity = World.NONE;
        s.groundVx = 0f;
        s.groundVy = 0f;
        s.groundNormalX = 0f;
        s.groundNormalY = 1f;
    }

    /** Drops the cached state of entities that are gone. */
    private void sweep() {
        IntMap.Keys keys = states.keys();
        IntArray gone = null;
        while (keys.hasNext) {
            int e = keys.next();
            if (!world.isAlive(e) || !world.has(e, RigidBody.class)) {
                if (gone == null) {
                    gone = new IntArray();
                }
                gone.add(e);
            }
        }
        if (gone != null) {
            for (int i = 0; i < gone.size; i++) {
                states.remove(gone.get(i));
            }
        }
    }

    /** Looks below the feet for ground within the snap distance (walking off a small step or over a crest). */
    private void snap(int entity, State s, RigidBody rb, PlatformerBody pb, float groundCos) {
        Transform t = world.get(entity, Transform.class);
        float cx = t.position.x + rb.offset.x;
        float bottom = t.position.y + rb.offset.y - rb.height / 2f;
        float reach = pb.snapDistance;
        float nearest = Float.MAX_VALUE;
        float spread = rb.width * 0.3f;
        for (int k = -1; k <= 1; k++) {
            float x = cx + k * spread;
            if (physics.raycast(x, bottom + 0.02f, x, bottom - reach, rb.mask, ray) && ray.entity != entity
                    && ray.normalY >= groundCos) {
                float d = Math.max(0f, bottom - ray.y);
                if (d < nearest) {
                    nearest = d;
                    s.groundNormalX = ray.normalX;
                    s.groundNormalY = ray.normalY;
                    s.groundEntity = ray.entity;
                    if (ray.entity != World.NONE) {
                        RigidBody other = world.get(ray.entity, RigidBody.class);
                        if (other != null) {
                            other.velocity(tmp);
                            s.groundVx = tmp.x;
                            s.groundVy = tmp.y;
                        }
                    }
                }
            }
        }
        if (nearest != Float.MAX_VALUE) {
            s.ground = true;
            s.snap = nearest;
        }
    }

    /** Sets up the body before Box2D makes it (fields only apply then). */
    private void prepare(int entity, RigidBody rb, PlatformerBody pb) {
        if (rb.type != BodyType.DYNAMIC || rb.shape != BodyShape.BOX) {
            LOG.warn("Box2dMotor: entity " + entity + " should be a DYNAMIC BOX RigidBody (is " + rb.type + " "
                    + rb.shape + ")");
        }
        if (rb.hasBody()) {
            LOG.warn("Box2dMotor: entity " + entity + "'s body was made before the motor saw it; friction, chamfer "
                    + "and mass are not applied (register the PlatformerSystem before the Box2dSystem)");
        }
        rb.fixedRotation = true;
        rb.friction = 0f;
        rb.restitution = 0f;
        if (rb.chamfer <= 0f) {
            rb.chamfer = Math.min(rb.width, rb.height) * CHAMFER;
        }
        float c = Math.min(rb.chamfer, Math.min(rb.width, rb.height) / 2f * 0.9f);
        float area = rb.width * rb.height - 2f * c * c;
        rb.density = (pb == null ? 1f : pb.mass) / Math.max(area, 1e-4f);
        rb.setGravityScale(state(entity).hanging ? 1f : 0f);
    }
}
