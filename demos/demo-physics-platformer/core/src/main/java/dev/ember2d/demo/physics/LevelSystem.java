package dev.ember2d.demo.physics;

import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.animation.AnimationStateMachine;
import dev.ember2d.animation.Animator;
import dev.ember2d.box2d.BodyType;
import dev.ember2d.box2d.Box2dSystem;
import dev.ember2d.box2d.ContactList;
import dev.ember2d.box2d.EnteredWater;
import dev.ember2d.box2d.LeftWater;
import dev.ember2d.box2d.RigidBody;
import dev.ember2d.collision.Actor;
import dev.ember2d.collision.Collider;
import dev.ember2d.collision.Collision;
import dev.ember2d.core.Phase;
import dev.ember2d.ecs.EntitySystem;
import dev.ember2d.ecs.Family;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.event.EventBus;
import dev.ember2d.kit.platformer.Patroller;
import dev.ember2d.kit.platformer.PlatformerBody;
import dev.ember2d.render.MaterialLibrary;
import dev.ember2d.render.Sprite;
import java.util.Locale;

/**
 * The rules of a physics level (F-036), after the physics step. The hero is a Box2D body (F-032); spikes, pigs,
 * checkpoints, fruit and the goal are kinematic colliders it overlaps (the pigs walk on the same tiles with the
 * kinematic motor). Spiked balls hurt through Box2D contacts. A crate falling on a pig crushes it; landing on one
 * stomps it; defeated pigs dissolve (F-035). In water the hero swims: lighter gravity, and jump strokes upwards.
 */
public final class LevelSystem extends EntitySystem {

    static final float HURT_SECONDS = 0.42f;
    static final float INVULNERABLE_SECONDS = 1f;
    static final float BLINK_SECONDS = 0.1f;
    static final float FALL_LIMIT = -2f;
    /** A dynamic body falling faster than this onto a pig crushes it. */
    static final float CRUSH_SPEED = 3f;

    private final Collision collision;
    private final Box2dSystem physics;
    private final EventBus events;
    private final Family enemies;
    private final Family checkpoints;
    private final Family fruits;
    private final Vector2 respawn = new Vector2();
    private final Vector2 velocity = new Vector2();
    private final Rectangle box = new Rectangle();
    private final Rectangle other = new Rectangle();
    private final IntArray hits = new IntArray();
    private final ContactList contacts = new ContactList();
    private final boolean needsKey;
    private boolean hasKey;
    private boolean respawnSet;
    private float hurtTimer;
    private float invulnerable;
    private float levelTime;
    private int deaths;
    private int score;
    private boolean complete;
    private int swimming;
    private boolean saved;
    private float savedGravity;
    private float savedMaxFall;
    private int savedAirJumps;
    private float savedAirJumpSpeed;
    private float noKeyMessage;

    public LevelSystem(World world, Collision collision, Box2dSystem physics, EventBus events) {
        super(Phase.FIXED, world.family(Transform.class, PlatformerBody.class, RigidBody.class));
        this.collision = collision;
        this.physics = physics;
        this.events = events;
        this.enemies = world.family(Enemy.class);
        this.checkpoints = world.family(Checkpoint.class, Animator.class);
        this.fruits = world.family(Fruit.class);
        boolean key = false;
        IntArray f = fruits.entities();
        for (int i = 0; i < f.size; i++) {
            key |= world.get(f.get(i), Fruit.class).key;
        }
        needsKey = key;
        events.on(EnteredWater.class, e -> {
            if (world.has(e.entity(), PlatformerBody.class)) {
                swimming++;
            }
        });
        events.on(LeftWater.class, e -> {
            if (world.has(e.entity(), PlatformerBody.class)) {
                swimming = Math.max(0, swimming - 1);
            }
        });
    }

    public int deaths() {
        return deaths;
    }

    public float levelTime() {
        return levelTime;
    }

    public boolean complete() {
        return complete;
    }

    public int score() {
        return score;
    }

    public boolean needsKey() {
        return needsKey;
    }

    public boolean hasKey() {
        return hasKey;
    }

    public boolean swimming() {
        return swimming > 0;
    }

    /** Seconds left of the "find the key" hint. */
    public float noKeyMessage() {
        return noKeyMessage;
    }

    @Override
    protected void process(int player, float delta) {
        PlatformerBody body = world().get(player, PlatformerBody.class);
        Transform transform = world().get(player, Transform.class);
        if (!respawnSet) {
            respawn.set(transform.position);
            respawnSet = true;
        }
        noKeyMessage = Math.max(0f, noKeyMessage - delta);
        updateEnemies(delta);
        updateFruit(delta);
        updateCheckpoints();
        swim(body);
        if (complete) {
            body.locked = true;
            body.vx = 0f;
            return;
        }
        levelTime += delta;
        if (hurtTimer > 0f) {
            hurtTimer -= delta;
            if (hurtTimer <= 0f) {
                world().get(player, RigidBody.class).teleport(respawn.x, respawn.y, 0f);
                body.vx = 0f;
                body.vy = 0f;
                body.locked = false;
                invulnerable = INVULNERABLE_SECONDS;
            }
            return;
        }
        if (invulnerable > 0f) {
            invulnerable = Math.max(0f, invulnerable - delta);
            Sprite sprite = world().get(player, Sprite.class);
            if (sprite != null) {
                sprite.tint.a = invulnerable > 0f && ((int) (invulnerable / BLINK_SECONDS)) % 2 == 0 ? 0.35f : 1f;
            }
        }
        if (transform.position.y < FALL_LIMIT) {
            hurt(player, true);
            return;
        }
        touch(player, body, transform);
        if (hurtTimer <= 0f && invulnerable <= 0f) {
            bodiesHurting(player);
        }
    }

    /** The hero's box, from its rigid body. */
    private Rectangle heroBox(int player, Transform t) {
        RigidBody rb = world().get(player, RigidBody.class);
        float cx = t.position.x + rb.offset.x;
        float cy = t.position.y + rb.offset.y;
        return box.set(cx - rb.width / 2f, cy - rb.height / 2f, rb.width, rb.height);
    }

    private void touch(int player, PlatformerBody body, Transform transform) {
        hits.clear();
        collision.overlapBox(heroBox(player, transform), ~0, hits);
        for (int i = 0; i < hits.size; i++) {
            int e = hits.get(i);
            if (invulnerable <= 0f && world().has(e, Hazard.class)) {
                hurt(player, false);
                return;
            }
            Fruit fruit = world().get(e, Fruit.class);
            if (fruit != null && !fruit.taken) {
                take(e, fruit);
                continue;
            }
            Checkpoint checkpoint = world().get(e, Checkpoint.class);
            if (checkpoint != null && !checkpoint.active) {
                reach(e, checkpoint);
                continue;
            }
            if (world().has(e, Goal.class)) {
                if (!needsKey || hasKey) {
                    reachGoal(player, e);
                    return;
                }
                noKeyMessage = 2f;
                continue;
            }
            Enemy enemy = world().get(e, Enemy.class);
            if (enemy == null || enemy.defeated) {
                continue;
            }
            collision.bounds(e, other);
            if (body.vy < 0f && transform.position.y >= other.y + other.height * 0.5f) {
                defeat(e, enemy);
                body.vy = enemy.stompBounce;
            } else if (invulnerable <= 0f) {
                hurt(player, false);
                return;
            }
        }
    }

    /** Physics hazards (spiked balls) the hero touches. */
    private void bodiesHurting(int player) {
        int n = physics.contacts(player, contacts);
        for (int i = 0; i < n; i++) {
            int e = contacts.other(i);
            if (e != World.NONE && world().has(e, Hazard.class)) {
                hurt(player, false);
                return;
            }
        }
    }

    private void take(int e, Fruit fruit) {
        fruit.taken = true;
        score += fruit.points;
        hasKey |= fruit.key;
        world().remove(e, Collider.class);
        Animator animator = world().get(e, Animator.class);
        if (animator != null) {
            animator.play("collected");
        }
        events.publish(new FruitTaken(e, fruit.key));
    }

    private void reach(int e, Checkpoint checkpoint) {
        checkpoint.active = true;
        events.publish(new CheckpointReached(e));
        respawn.set(world().get(e, Transform.class).position);
        respawnSet = true;
        Animator animator = world().get(e, Animator.class);
        if (animator != null) {
            animator.play("checkpoint_out");
        }
    }

    private void defeat(int e, Enemy enemy) {
        events.publish(new EnemyStomped(e));
        enemy.defeated = true;
        enemy.defeatedTime = 0f;
        world().remove(e, Patroller.class);
        world().remove(e, Actor.class);
        world().remove(e, Collider.class);
        Animator animator = world().get(e, Animator.class);
        if (animator != null) {
            animator.play("hit");
        }
        Sprite sprite = world().get(e, Sprite.class);
        if (sprite != null) {
            sprite.materialId = MaterialLibrary.DISSOLVE;   // F-035: it burns away
        }
    }

    private void updateEnemies(float delta) {
        IntArray list = enemies.entities();
        for (int i = list.size - 1; i >= 0; i--) {
            int e = list.get(i);
            Enemy enemy = world().get(e, Enemy.class);
            if (enemy.defeated) {
                enemy.defeatedTime += delta;
                Sprite sprite = world().get(e, Sprite.class);
                if (sprite != null) {
                    sprite.params.set("u_progress", Math.min(1f, enemy.defeatedTime / enemy.defeatSeconds));
                }
                if (enemy.defeatedTime >= enemy.defeatSeconds) {
                    world().destroy(e);
                }
            } else if (crushed(e)) {
                defeat(e, enemy);
            }
        }
    }

    /** A dynamic body (not the hero) falling onto the pig. */
    private boolean crushed(int e) {
        if (!world().has(e, Collider.class)) {
            return false;
        }
        collision.bounds(e, other);
        hits.clear();
        physics.queryBox(other.x + 0.1f, other.y + other.height * 0.5f, other.x + other.width - 0.1f,
                other.y + other.height + 0.1f, ~0, hits);
        for (int i = 0; i < hits.size; i++) {
            int b = hits.get(i);
            RigidBody rb = world().get(b, RigidBody.class);
            if (rb != null && rb.type == BodyType.DYNAMIC && !rb.sensor && !world().has(b, PlatformerBody.class)
                    && rb.velocity(velocity).y < -CRUSH_SPEED) {
                return true;
            }
        }
        return false;
    }

    private void updateFruit(float delta) {
        IntArray list = fruits.entities();
        for (int i = list.size - 1; i >= 0; i--) {
            int e = list.get(i);
            Fruit fruit = world().get(e, Fruit.class);
            if (fruit.taken) {
                fruit.takenTime += delta;
                if (fruit.takenTime > 0.35f) {
                    world().destroy(e);
                }
            }
        }
    }

    private void updateCheckpoints() {
        IntArray list = checkpoints.entities();
        for (int i = 0; i < list.size; i++) {
            int e = list.get(i);
            Animator animator = world().get(e, Animator.class);
            if (world().get(e, Checkpoint.class).active && "checkpoint_out".equals(animator.clip)
                    && animator.isFinished()) {
                animator.play("checkpoint_idle");
            }
        }
    }

    /** Swimming: lighter gravity, a slow sink, and jump strokes upwards from anywhere in the water. */
    private void swim(PlatformerBody body) {
        boolean in = swimming > 0;
        if (in && !saved) {
            saved = true;
            savedGravity = body.gravity;
            savedMaxFall = body.maxFall;
            savedAirJumps = body.airJumps;
            savedAirJumpSpeed = body.airJumpSpeed;
            body.gravity = savedGravity * 0.25f;
            body.maxFall = 3f;
            body.airJumps = 1000;
            body.airJumpSpeed = 7f;
            body.vy *= 0.3f;   // the splash slows the fall
        } else if (!in && saved) {
            saved = false;
            body.gravity = savedGravity;
            body.maxFall = savedMaxFall;
            body.airJumps = savedAirJumps;
            body.airJumpSpeed = savedAirJumpSpeed;
        }
    }

    private void hurt(int player, boolean fell) {
        if (hurtTimer > 0f || complete || (!fell && invulnerable > 0f)) {
            return;
        }
        PlatformerBody body = world().get(player, PlatformerBody.class);
        deaths++;
        events.publish(new PlayerHurt(player));
        hurtTimer = HURT_SECONDS;
        body.locked = true;
        body.vx = 0f;
        body.vy = fell ? 0f : 6f;
        AnimationStateMachine asm = world().get(player, AnimationStateMachine.class);
        if (asm != null) {
            asm.trigger("hit");
        }
    }

    private void reachGoal(int player, int entity) {
        PlatformerBody body = world().get(player, PlatformerBody.class);
        body.locked = true;
        body.vx = 0f;
        complete = true;
        Animator animator = world().get(entity, Animator.class);
        if (animator != null) {
            animator.play("goal_pressed");
        }
        events.publish(new LevelCompleted(levelTime, deaths));
    }

    static String clock(float seconds) {
        int s = (int) seconds;
        return String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }
}
