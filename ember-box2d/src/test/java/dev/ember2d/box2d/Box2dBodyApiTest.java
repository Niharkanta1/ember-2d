package dev.ember2d.box2d;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.collision.RayHit;
import dev.ember2d.collision.TileGrid;
import dev.ember2d.core.Phase;
import dev.ember2d.core.internal.TimeState;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.event.internal.DefaultEventBus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The Box2D body API and one-way fixtures (F-033, I-810), stepped headless. */
class Box2dBodyApiTest {

    static final float DT = 1f / 60f;

    static {
        com.badlogic.gdx.utils.GdxNativesLoader.load();
    }

    final World world = new World(false);
    final DefaultEventBus events = new DefaultEventBus(false);
    final TimeState time = new TimeState(DT);
    final Box2dSystem physics = new Box2dSystem(world, events, time, 0f, -10f);
    final ContactList contacts = new ContactList();

    Box2dBodyApiTest() {
        world.addSystem(physics);
    }

    @AfterEach
    void tearDown() {
        physics.dispose();
    }

    void steps(int n) {
        for (int i = 0; i < n; i++) {
            world.runPhase(Phase.FIXED, time);
            events.flush();
        }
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

    RigidBody rb(int e) {
        return world.get(e, RigidBody.class);
    }

    Vector2 pos(int e) {
        return world.get(e, Transform.class).position;
    }

    int floor() {
        return box(0f, -0.5f, BodyType.STATIC, 40f, 1f);   // top at y = 0
    }

    @Test
    void contactsReportTheGroundWithAnUpwardNormal() {
        int ground = floor();
        int crate = box(0f, 0.5f, BodyType.DYNAMIC, 1f, 1f);
        steps(30);
        assertThat(physics.contacts(crate, contacts)).isEqualTo(1);
        assertThat(contacts.other(0)).isEqualTo(ground);
        assertThat(contacts.normalX(0)).isCloseTo(0f, within(1e-3f));
        assertThat(contacts.normalY(0)).isCloseTo(1f, within(1e-3f));
        assertThat(contacts.pointY(0)).isCloseTo(0f, within(0.02f));
        assertThat(contacts.otherDynamic(0)).isFalse();
        assertThat(contacts.otherMass(0)).isZero();
        // and the other way round: the ground sees the crate on top, normal pointing down
        assertThat(physics.contacts(ground, contacts)).isEqualTo(1);
        assertThat(contacts.other(0)).isEqualTo(crate);
        assertThat(contacts.normalY(0)).isCloseTo(-1f, within(1e-3f));
        assertThat(contacts.otherDynamic(0)).isTrue();
        assertThat(contacts.otherMass(0)).isCloseTo(1f, within(1e-3f));
    }

    @Test
    void contactsGiveTheOtherBodysVelocityAtThePoint() {
        int platform = box(0f, 0f, BodyType.KINEMATIC, 6f, 0.5f);
        rb(platform).setVelocity(2f, 0f);
        int crate = box(0f, 0.75f, BodyType.DYNAMIC, 1f, 1f);
        steps(20);
        assertThat(physics.contacts(crate, contacts)).isEqualTo(1);
        assertThat(contacts.other(0)).isEqualTo(platform);
        assertThat(contacts.otherVelocityX(0)).isCloseTo(2f, within(1e-3f));
        assertThat(contacts.otherVelocityY(0)).isCloseTo(0f, within(1e-3f));
    }

    @Test
    void tilesAreContactsWithoutAnEntity() {
        TileGrid grid = new TileGrid(10, 4, 1f, 1f);
        for (int x = 0; x < 10; x++) {
            grid.setSolid(x, 0, true);
        }
        physics.addTileGrid(grid);
        int crate = box(3f, 1.5f, BodyType.DYNAMIC, 1f, 1f);
        steps(30);
        assertThat(physics.contacts(crate, contacts)).isEqualTo(1);
        assertThat(contacts.other(0)).isEqualTo(World.NONE);
        assertThat(contacts.normalY(0)).isCloseTo(1f, within(1e-3f));
    }

    @Test
    void oneWayPlatformsHoldFromAboveAndLetBodiesUpFromBelow() {
        floor();
        int ledge = box(0f, 3f, BodyType.STATIC, 4f, 0.25f);   // top at 3.125
        rb(ledge).oneWay = true;
        int faller = box(0f, 5f, BodyType.DYNAMIC, 0.5f, 0.5f);
        int riser = box(1f, 0.25f, BodyType.DYNAMIC, 0.5f, 0.5f);
        steps(1);
        rb(riser).setVelocity(0f, 10f);   // jumps up through the ledge
        steps(240);
        assertThat(pos(faller).y).isCloseTo(3.375f, within(0.02f));   // rests on it
        assertThat(pos(riser).y).isCloseTo(3.375f, within(0.02f));    // passed up, then landed on top
    }

    @Test
    void dropThroughLetsOneBodyFall() {
        floor();
        int ledge = box(0f, 3f, BodyType.STATIC, 4f, 0.25f);
        rb(ledge).oneWay = true;
        int a = box(-1f, 3.375f, BodyType.DYNAMIC, 0.5f, 0.5f);
        int b = box(1f, 3.375f, BodyType.DYNAMIC, 0.5f, 0.5f);
        steps(20);
        physics.dropThrough(a, 10);
        steps(90);
        assertThat(pos(a).y).isCloseTo(0.25f, within(0.02f));   // on the floor
        assertThat(pos(b).y).isCloseTo(3.375f, within(0.02f));   // still on the ledge
    }

    @Test
    void oneWayTilesBecomeOneWayFixtures() {
        TileGrid grid = new TileGrid(10, 8, 1f, 1f);
        for (int x = 0; x < 10; x++) {
            grid.setSolid(x, 0, true);
        }
        for (int x = 2; x < 6; x++) {
            grid.setOneWay(x, 3, true);   // top at y = 4
        }
        physics.addTileGrid(grid);
        int riser = box(3.5f, 1.25f, BodyType.DYNAMIC, 0.5f, 0.5f);
        steps(1);
        rb(riser).setVelocity(0f, 12f);
        steps(240);
        assertThat(pos(riser).y).isCloseTo(4.25f, within(0.02f));
    }

    @Test
    void queriesFindBodiesByAreaAndRay() {
        floor();
        int a = box(2f, 0.5f, BodyType.DYNAMIC, 1f, 1f);
        int b = box(6f, 0.5f, BodyType.DYNAMIC, 1f, 1f);
        rb(b).category = 4;
        steps(1);
        IntArray found = new IntArray();
        assertThat(physics.queryBox(1f, 0f, 7f, 1f, 0xFFFF, found)).isGreaterThanOrEqualTo(2);
        assertThat(found.contains(a)).isTrue();
        assertThat(found.contains(b)).isTrue();
        found.clear();
        physics.queryBox(1f, 0.1f, 7f, 1f, 4, found);
        assertThat(found.toArray()).containsExactly(b);

        RayHit hit = new RayHit();
        assertThat(physics.raycast(0f, 0.5f, 10f, 0.5f, 0xFFFF, hit)).isTrue();
        assertThat(hit.entity).isEqualTo(a);
        assertThat(hit.x).isCloseTo(1.5f, within(0.02f));
        assertThat(hit.normalX).isCloseTo(-1f, within(1e-3f));
        assertThat(hit.distance).isCloseTo(1.5f, within(0.02f));
        assertThat(physics.raycast(0f, 0.5f, 10f, 0.5f, 4, hit)).isTrue();
        assertThat(hit.entity).isEqualTo(b);
        assertThat(physics.raycast(0f, 3f, 10f, 3f, 0xFFFF, hit)).isFalse();
    }

    @Test
    void gravityScaleAndKinematicSwitch() {
        int a = box(0f, 10f, BodyType.DYNAMIC, 1f, 1f);
        steps(1);
        rb(a).setGravityScale(0f);
        rb(a).setVelocity(0f, 0f);
        steps(30);
        float y = pos(a).y;
        steps(30);
        assertThat(pos(a).y).isEqualTo(y);   // floats

        rb(a).setGravityScale(1f);
        rb(a).setKinematic(true);
        rb(a).setVelocity(1f, 0f);
        steps(60);
        assertThat(pos(a).y).isEqualTo(y);   // kinematic: no gravity
        assertThat(pos(a).x).isCloseTo(1f, within(0.02f));
        assertThat(rb(a).mass()).isZero();
        rb(a).setKinematic(false);
        steps(30);
        assertThat(pos(a).y).isLessThan(y);
        assertThat(rb(a).mass()).isCloseTo(1f, within(1e-3f));
    }

    @Test
    void aChamferedBoxSlidesOverASeamWithoutCatching() {
        // two static boxes with a tiny step between them: a plain box catches on the corner, a chamfered one does not
        box(-5f, -0.5f, BodyType.STATIC, 10f, 1f);
        box(5.0f, -0.48f, BodyType.STATIC, 10f, 1f);   // 2 cm higher
        int plain = slider(-3f, 0f);
        int chamfered = slider(-3f, 0.1f);
        rb(chamfered).group = -1;
        rb(plain).group = -1;
        steps(1);
        for (int i = 0; i < 120; i++) {
            rb(plain).setVelocity(4f, rb(plain).velocity(new Vector2()).y);
            rb(chamfered).setVelocity(4f, rb(chamfered).velocity(new Vector2()).y);
            steps(1);
        }
        assertThat(pos(chamfered).x).isGreaterThan(3f);
        assertThat(pos(plain).x).isLessThan(0.1f);
    }

    private int slider(float x, float chamfer) {
        int e = box(x, 0.45f, BodyType.DYNAMIC, 0.8f, 0.9f);
        RigidBody rb = rb(e);
        rb.fixedRotation = true;
        rb.friction = 0f;
        rb.chamfer = chamfer;
        return e;
    }
}
