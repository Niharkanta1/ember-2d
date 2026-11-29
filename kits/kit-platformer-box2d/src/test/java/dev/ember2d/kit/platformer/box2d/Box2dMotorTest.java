package dev.ember2d.kit.platformer.box2d;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector2;
import dev.ember2d.box2d.BodyType;
import dev.ember2d.box2d.Box2dSystem;
import dev.ember2d.box2d.RigidBody;
import dev.ember2d.collision.Actor;
import dev.ember2d.collision.Collider;
import dev.ember2d.collision.Collision;
import dev.ember2d.collision.CollisionSystem;
import dev.ember2d.collision.TileGrid;
import dev.ember2d.core.Phase;
import dev.ember2d.core.internal.TimeState;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.event.internal.DefaultEventBus;
import dev.ember2d.input.Input;
import dev.ember2d.kit.platformer.Ladder;
import dev.ember2d.kit.platformer.PlatformerBody;
import dev.ember2d.kit.platformer.PlatformerSystem;
import java.lang.reflect.Proxy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * The Box2D platformer motor (F-032, I-820) and the S-06 feel measurements: the same kit settings and inputs on the
 * kinematic motor and on Box2D.
 */
class Box2dMotorTest {

    static final float DT = 1f / 60f;
    static final float W = 0.875f;
    static final float H = 1.375f;

    static {
        com.badlogic.gdx.utils.GdxNativesLoader.load();
    }

    /** Scripted input: the move axis and the jump button. */
    static final class Script {
        float moveX;
        float moveY;
        boolean jump;
        private boolean previousJump;
        private boolean used;

        Input input() {
            return (Input) Proxy.newProxyInstance(Input.class.getClassLoader(), new Class<?>[] {Input.class},
                    (proxy, method, args) -> switch (method.getName()) {
                        case "hasAction" -> !args[0].equals("dash");
                        case "justPressed" -> {
                            boolean p = args[0].equals("jump") && jump && !previousJump && !used;
                            used |= p;
                            yield p;
                        }
                        case "pressed" -> args[0].equals("jump") && jump;
                        case "axis2" -> ((Vector2) args[1]).set(moveX, moveY);
                        default -> method.getReturnType() == boolean.class ? false
                                : method.getReturnType() == float.class ? 0f : null;
                    });
        }

        void endTick() {
            if (jump != previousJump) {
                used = false;
            }
            previousJump = jump;
        }
    }

    final World world = new World(false);
    final DefaultEventBus events = new DefaultEventBus(false);
    final TimeState time = new TimeState(DT);
    final Script script = new Script();
    final Box2dSystem physics = new Box2dSystem(world, events, time, 0f, -20f);
    final Box2dMotor motor = new Box2dMotor(physics);

    Box2dMotorTest() {
        world.addSystem(new RopeGrabSystem(world, motor, script.input()));   // acts only on entities with RopeGrab
        world.addSystem(new PlatformerSystem(world, motor, script.input(), events));
        world.addSystem(physics);
    }

    @AfterEach
    void tearDown() {
        physics.dispose();
    }

    void tick() {
        world.runPhase(Phase.FIXED, time);
        events.flush();
        script.endTick();
    }

    void ticks(int n) {
        for (int i = 0; i < n; i++) {
            tick();
        }
    }

    int hero(float x, float y) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, y);
        RigidBody rb = world.add(e, new RigidBody());
        rb.width = W;
        rb.height = H;
        world.add(e, new PlatformerBody());
        return e;
    }

    int box(float x, float y, BodyType type, float w, float h) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, y);
        RigidBody rb = world.add(e, new RigidBody());
        rb.type = type;
        rb.width = w;
        rb.height = h;
        return e;
    }

    void floor(float fromX, float toX) {
        box((fromX + toX) / 2f, -0.5f, BodyType.STATIC, toX - fromX, 1f);   // top at y = 0
    }

    Vector2 pos(int e) {
        return world.get(e, Transform.class).position;
    }

    PlatformerBody body(int e) {
        return world.get(e, PlatformerBody.class);
    }

    /** The kinematic motor on the same settings: a floor at y = 0 made of tiles. */
    static final class Kinematic {
        final World world = new World(false);
        final DefaultEventBus events = new DefaultEventBus(false);
        final TimeState time = new TimeState(DT);
        final Script script = new Script();
        final Collision collision = new Collision(world, events);
        final int hero;

        Kinematic() {
            TileGrid grid = new TileGrid(200, 30, 1f, 1f);
            for (int x = 0; x < 200; x++) {
                grid.setSolid(x, 0, true);
            }
            collision.addTileGrid(grid, 0);
            world.addSystem(new PlatformerSystem(world, collision, script.input(), events));
            world.addSystem(new CollisionSystem(world, collision));
            hero = world.create();
            world.add(hero, Transform.class).teleport(5f, 1f);
            world.add(hero, new Collider()).box.set(-W / 2f, 0f, W, H);
            world.add(hero, new Actor());
            world.add(hero, new PlatformerBody());
        }

        void tick() {
            world.runPhase(Phase.FIXED, time);
            events.flush();
            script.endTick();
        }

        float bottom() {
            return world.get(hero, Transform.class).position.y - 1f;
        }

        float x() {
            return world.get(hero, Transform.class).position.x;
        }
    }

    float bottom(int hero) {
        return pos(hero).y - H / 2f;
    }

    // ---- S-06: feel parity ----

    @Test
    void jumpHeightAndRunSpeedMatchTheKinematicMotor() {
        floor(-10f, 200f);
        int hero = hero(5f, H / 2f);
        Kinematic k = new Kinematic();
        ticks(10);
        for (int i = 0; i < 10; i++) {
            k.tick();
        }
        float startB = bottom(hero);
        float startK = k.bottom();
        float apexB = 0f;
        float apexK = 0f;
        // full jump, held
        for (int i = 0; i < 80; i++) {
            script.jump = i < 30;
            k.script.jump = i < 30;
            tick();
            k.tick();
            apexB = Math.max(apexB, bottom(hero) - startB);
            apexK = Math.max(apexK, k.bottom() - startK);
        }
        assertThat(apexK).isGreaterThan(3f);
        assertThat(apexB).isCloseTo(apexK, within(apexK * 0.02f));
        assertThat(body(hero).grounded()).isTrue();

        // run for a second
        float x0B = pos(hero).x;
        float x0K = k.x();
        script.moveX = 1f;
        k.script.moveX = 1f;
        for (int i = 0; i < 60; i++) {
            tick();
            k.tick();
        }
        float runB = pos(hero).x - x0B;
        float runK = k.x() - x0K;
        assertThat(runB).isCloseTo(runK, within(runK * 0.02f));
        assertThat(body(hero).vx).isEqualTo(8f);
    }

    @Test
    void theHeroRunsUpASlopeAtTheRunSpeed() {
        floor(-10f, 4f);
        // a 30 degree ramp starting at x = 4
        int ramp = box(4f + 4.33f, 1.25f, BodyType.STATIC, 10f, 0.2f);
        world.get(ramp, Transform.class).rotation = 30f;
        floor(12f, 40f);
        int hero = hero(1f, H / 2f);
        ticks(5);
        script.moveX = 1f;
        ticks(30);
        float sx = pos(hero).x;
        float sy = pos(hero).y;
        // on the ramp: measure the speed along it
        while (pos(hero).x < 6f) {
            tick();
        }
        sx = pos(hero).x;
        sy = pos(hero).y;
        ticks(15);
        float dist = (float) Math.hypot(pos(hero).x - sx, pos(hero).y - sy);
        assertThat(dist / (15 * DT)).isCloseTo(8f, within(0.4f));
        assertThat(pos(hero).y - sy).isGreaterThan(0.5f);
        assertThat(body(hero).grounded()).isTrue();
        // idle on the slope: no sliding down
        script.moveX = 0f;
        ticks(30);
        float idleX = pos(hero).x;
        ticks(60);
        assertThat(pos(hero).x).isCloseTo(idleX, within(0.05f));
    }

    @Test
    void theHeroRidesAMovingPlatform() {
        int platform = box(0f, 0f, BodyType.KINEMATIC, 4f, 0.5f);
        world.get(platform, RigidBody.class).setVelocity(3f, 0f);
        int hero = hero(0f, 0.25f + H / 2f + 0.05f);
        ticks(30);   // landed (it lagged while falling the last few centimetres)
        float offset = pos(hero).x - pos(platform).x;
        ticks(90);
        assertThat(pos(hero).x - pos(platform).x).isCloseTo(offset, within(0.02f));
        assertThat(body(hero).grounded()).isTrue();
        // and a platform moving down: the hero stays on it
        world.get(platform, RigidBody.class).setVelocity(0f, -2f);
        ticks(30);
        assertThat(bottom(hero) - (pos(platform).y + 0.25f)).isCloseTo(0f, within(0.05f));
        assertThat(body(hero).grounded()).isTrue();
    }

    @Test
    void pushingIsSlowedByMassAndHeavyBodiesBlock() {
        floor(-10f, 100f);
        float light = pushDistance(0.5f, 20f);
        float twice = pushDistance(2f, 50f);
        float heavy = pushDistance(20f, 80f);
        assertThat(light).isGreaterThan(5.5f);           // 8 u/s for 0.75 s at most
        assertThat(twice).isCloseTo(light / 2f, within(light * 0.15f));
        assertThat(heavy).isLessThan(0.05f);
    }

    /** Runs into a 1x1 crate of {@code mass} at {@code x} and returns how far the crate moved in 0.75 s of contact. */
    private float pushDistance(float mass, float x) {
        int crate = box(x, 0.5f, BodyType.DYNAMIC, 1f, 1f);
        world.get(crate, RigidBody.class).density = mass;
        int hero = hero(x - 3f, H / 2f);
        script.moveX = 0f;
        ticks(10);
        script.moveX = 1f;
        while (pos(hero).x < x - 0.5f - W / 2f - 0.05f) {
            tick();
        }
        float start = pos(crate).x;
        ticks(45);
        script.moveX = 0f;
        float moved = pos(crate).x - start;
        world.destroy(hero);
        world.destroy(crate);
        ticks(2);
        return moved;
    }

    @Test
    void oneWayPlatformsFromBelowAndDroppingThrough() {
        floor(-10f, 20f);
        int ledge = box(3f, 2.5f, BodyType.STATIC, 4f, 0.25f);   // top at 2.625
        world.get(ledge, RigidBody.class).oneWay = true;
        int hero = hero(3f, H / 2f);
        ticks(5);
        script.jump = true;
        ticks(25);
        script.jump = false;
        ticks(60);
        assertThat(bottom(hero)).isCloseTo(2.625f, within(0.03f));
        assertThat(body(hero).grounded()).isTrue();
        // down + jump drops through
        script.moveY = -1f;
        script.jump = true;
        tick();
        script.jump = false;
        script.moveY = 0f;
        ticks(60);
        assertThat(bottom(hero)).isCloseTo(0f, within(0.03f));
    }

    @Test
    void noCatchingOnTileSeamsOrSmallSteps() {
        // the floor as separate 1x1 tiles, with one 2 cm step up and one 15 cm step down
        for (int x = 0; x < 40; x++) {
            float top = x >= 15 && x < 25 ? 0.02f : x >= 25 ? -0.15f : 0f;
            box(x + 0.5f, top - 0.5f, BodyType.STATIC, 1f, 1f);
        }
        int hero = hero(2f, H / 2f + 0.01f);
        ticks(5);
        script.moveX = 1f;
        int minVxTick = -1;
        float minVx = Float.MAX_VALUE;
        boolean airborne = false;
        for (int i = 0; i < 600 && pos(hero).x < 37f; i++) {
            tick();
            if (i > 20) {
                if (body(hero).vx < minVx) {
                    minVx = body(hero).vx;
                    minVxTick = i;
                }
                airborne |= !body(hero).grounded();
            }
        }
        assertThat(pos(hero).x).as("reached the end").isGreaterThanOrEqualTo(37f);
        assertThat(minVx).as("slowest after tick 20 (tick %d)", minVxTick).isEqualTo(8f);
        assertThat(airborne).as("snapped down the small step").isFalse();
    }

    @Test
    void laddersAreClimbedThroughBox2dSensors() {
        floor(-10f, 20f);
        int ladder = box(3f, 4f, BodyType.STATIC, 0.6f, 8f);
        world.get(ladder, RigidBody.class).sensor = true;
        world.add(ladder, new Ladder());
        int hero = hero(3f, H / 2f);
        body(hero).ladders = true;
        ticks(5);
        script.moveY = 1f;
        ticks(60);
        assertThat(body(hero).climbing()).isTrue();
        assertThat(bottom(hero)).isGreaterThan(3f);
        script.moveY = -1f;
        ticks(120);
        assertThat(body(hero).climbing()).isFalse();   // climbed down to the floor
        assertThat(bottom(hero)).isCloseTo(0f, within(0.03f));
    }

    @Test
    void aSeesawTipsUnderTheHeroWhoStaysOnIt() {
        floor(-10f, 20f);
        int plank = box(5f, 1f, BodyType.DYNAMIC, 5f, 0.2f);
        dev.ember2d.box2d.RevoluteJoint pivot = world.add(plank, new dev.ember2d.box2d.RevoluteJoint());
        pivot.limit = true;
        pivot.lower = -15f;
        pivot.upper = 15f;
        int hero = hero(6.8f, 1.1f + H / 2f + 0.02f);   // on the right half
        ticks(90);
        assertThat(pivot.angle()).isCloseTo(-15f, within(1f));
        assertThat(body(hero).grounded()).isTrue();
        // walk up the tilted plank to the left end, staying on it
        script.moveX = -1f;
        for (int i = 0; i < 40; i++) {
            tick();
            assertThat(body(hero).grounded()).as("tick %d", i).isTrue();
        }
        script.moveX = 0f;
        ticks(60);
        assertThat(pivot.angle()).as("tipped the other way").isCloseTo(15f, within(1f));
    }

    @Test
    void theMotorPreparesTheBodyAndSetsItsMass() {
        floor(-10f, 10f);
        int hero = hero(0f, H / 2f);
        body(hero).mass = 2f;
        ticks(2);
        RigidBody rb = world.get(hero, RigidBody.class);
        assertThat(rb.mass()).isCloseTo(2f, within(1e-3f));
        assertThat(rb.friction).isZero();
        assertThat(rb.fixedRotation).isTrue();
        assertThat(rb.chamfer).isGreaterThan(0f);
        assertThat(rb.gravityScale).isZero();
        assertThat(motor.groundEntity(hero)).isNotEqualTo(World.NONE);
    }
}
