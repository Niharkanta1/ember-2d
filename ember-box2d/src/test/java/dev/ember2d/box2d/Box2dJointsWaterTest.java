package dev.ember2d.box2d;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.assets.Assets;
import dev.ember2d.core.Phase;
import dev.ember2d.core.internal.TimeState;
import dev.ember2d.data.ComponentRegistry;
import dev.ember2d.data.PrefabLibrary;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.event.internal.DefaultEventBus;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Joints, chains, water and breakables (F-033, I-830), stepped headless. */
class Box2dJointsWaterTest {

    static final float DT = 1f / 60f;

    static {
        com.badlogic.gdx.utils.GdxNativesLoader.load();
    }

    final World world = new World(false);
    final DefaultEventBus events = new DefaultEventBus(false);
    final TimeState time = new TimeState(DT);
    final Box2dSystem physics = new Box2dSystem(world, events, time, 0f, -10f);
    final List<Object> seen = new ArrayList<>();
    final Map<String, JsonValue> prefabFiles = new HashMap<>();
    final ComponentRegistry registry = new ComponentRegistry();
    final PrefabLibrary prefabs;

    Box2dJointsWaterTest() {
        world.addSystem(physics);
        for (Class<?> type : List.of(JointBroken.class, BodyBroken.class, EnteredWater.class, LeftWater.class)) {
            events.onGlobal(type, seen::add);
        }
        Box2dKit.register(registry);
        Assets assets = (Assets) Proxy.newProxyInstance(Assets.class.getClassLoader(), new Class<?>[] {Assets.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "get" -> prefabFiles.get((String) args[0]);
                    case "contains", "isLoaded" -> prefabFiles.containsKey((String) args[0]);
                    case "path" -> "prefabs/" + args[0] + ".json";
                    case "generation" -> 0;
                    default -> method.getReturnType() == boolean.class ? false
                            : method.getReturnType() == int.class ? 0 : null;
                });
        prefabs = new PrefabLibrary(registry, assets, events);
        prefab("link", "{ \"version\": 1, \"components\": { \"RigidBody\": { \"width\": 0.5, \"height\": 0.15,"
                + " \"density\": 2 }, \"Grabbable\": {} } }");
        prefab("shard", "{ \"version\": 1, \"components\": { \"RigidBody\": { \"width\": 0.2, \"height\": 0.2 } } }");
    }

    void prefab(String id, String json) {
        prefabFiles.put(id, new JsonReader().parse(json));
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

    Transform t(int e) {
        return world.get(e, Transform.class);
    }

    // ---- joints ----

    @Test
    void aDistancePendulumSwingsWithTheRightPeriod() {
        int bob = box(2f, 10f, BodyType.DYNAMIC, 0.1f, 0.1f);   // 2 m from the pivot at (0, 10), horizontal
        rb(bob).shape = BodyShape.CIRCLE;
        rb(bob).radius = 0.05f;
        DistanceJoint rod = world.add(bob, new DistanceJoint());
        rod.otherAnchor.set(0f, 10f);   // a world point: no other entity
        // small swings: start 10 degrees from vertical
        t(bob).teleport(2f * MathUtils.sinDeg(10f), 10f - 2f * MathUtils.cosDeg(10f));
        steps(1);
        assertThat(physics.jointCount()).isEqualTo(1);
        // time between two crossings of x = 0 going the same way
        float previousX = t(bob).position.x;
        List<Integer> crossings = new ArrayList<>();
        for (int i = 0; i < 400 && crossings.size() < 3; i++) {
            steps(1);
            float x = t(bob).position.x;
            if (previousX > 0f && x <= 0f) {
                crossings.add(i);
            }
            previousX = x;
        }
        float period = (crossings.get(2) - crossings.get(1)) * DT;
        float expected = MathUtils.PI2 * (float) Math.sqrt(2f / 10f);
        assertThat(period).isCloseTo(expected, within(expected * 0.05f));
    }

    @Test
    void aSeesawTipsToItsLimitUnderACrate() {
        int plank = box(0f, 1f, BodyType.DYNAMIC, 4f, 0.2f);
        RevoluteJoint pivot = world.add(plank, new RevoluteJoint());   // other = null: the world, at its centre
        pivot.limit = true;
        pivot.lower = -20f;
        pivot.upper = 20f;
        box(1.5f, 1.6f, BodyType.DYNAMIC, 0.5f, 0.5f);   // a crate on the right end
        steps(120);
        assertThat(pivot.isMade()).isTrue();
        assertThat(pivot.angle()).isCloseTo(-20f, within(1.5f));   // right end down: clockwise
        assertThat(t(plank).position.x).isCloseTo(0f, within(0.01f));
        assertThat(t(plank).position.y).isCloseTo(1f, within(0.01f));
    }

    @Test
    void aPrismaticElevatorRunsToItsLimitAtTheMotorSpeed() {
        int lift = box(0f, 0f, BodyType.DYNAMIC, 2f, 0.3f);
        PrismaticJoint slide = world.add(lift, new PrismaticJoint());
        slide.limit = true;
        slide.lower = 0f;
        slide.upper = 3f;
        slide.motor = true;
        slide.motorSpeed = 1.5f;
        slide.maxMotorForce = 500f;
        steps(61);
        assertThat(slide.translation()).isCloseTo(1.5f, within(0.1f));
        assertThat(t(lift).position.x).isCloseTo(0f, within(1e-3f));
        steps(180);
        assertThat(slide.translation()).isCloseTo(3f, within(0.02f));
        slide.setMotorSpeed(-3f);
        steps(120);
        assertThat(slide.translation()).isCloseTo(0f, within(0.02f));
    }

    @Test
    void aRopeJointHoldsAtMostItsLength() {
        int weight = box(0f, 5f, BodyType.DYNAMIC, 0.3f, 0.3f);
        RopeJoint tether = world.add(weight, new RopeJoint());
        tether.otherAnchor.set(0f, 8f);
        tether.maxLength = 4f;
        steps(120);
        assertThat(8f - t(weight).position.y).isCloseTo(4f, within(0.03f));   // fell 1 m, then caught
    }

    @Test
    void aWeldBreaksUnderTooMuchForceAndPublishesIt() {
        int beam = box(0f, 5f, BodyType.STATIC, 1f, 1f);
        int strong = box(-3f, 3.5f, BodyType.DYNAMIC, 0.5f, 0.5f);
        int weak = box(3f, 3.5f, BodyType.DYNAMIC, 0.5f, 0.5f);
        rb(weak).density = 20f;   // 5 kg: about 50 N
        for (int e : new int[] {strong, weak}) {
            WeldJoint w = world.add(e, new WeldJoint());
            w.other = world.ref(beam);
        }
        world.get(weak, WeldJoint.class).breakForce = 20f;
        steps(30);
        assertThat(world.get(weak, WeldJoint.class).isBroken()).isTrue();
        assertThat(world.get(strong, WeldJoint.class).isMade()).isTrue();
        assertThat(seen).containsExactly(new JointBroken(weak, world.get(weak, WeldJoint.class)));
        assertThat(t(weak).position.y).isLessThan(3f);   // falling
        assertThat(t(strong).position.y).isCloseTo(3.5f, within(0.05f));
    }

    @Test
    void aMotorisedWheelDrivesACart() {
        int floor = box(0f, -0.5f, BodyType.STATIC, 100f, 1f);
        int cart = box(0f, 1f, BodyType.DYNAMIC, 2f, 0.4f);
        int wheel = box(0.8f, 0.4f, BodyType.DYNAMIC, 0f, 0f);
        rb(wheel).shape = BodyShape.CIRCLE;
        rb(wheel).radius = 0.4f;
        rb(wheel).friction = 1f;
        WheelJoint axle = world.add(wheel, new WheelJoint());
        axle.other = world.ref(cart);
        axle.motor = true;
        axle.motorSpeed = -360f;   // clockwise: rolls right
        axle.maxMotorTorque = 200f;
        assertThat(floor).isNotEqualTo(World.NONE);
        steps(120);
        assertThat(t(cart).position.x).isGreaterThan(2f);
    }

    @Test
    void jointsGoWithTheirEntitiesAndWaitForMissingBodies() {
        int a = box(0f, 5f, BodyType.DYNAMIC, 0.5f, 0.5f);
        int b = box(1f, 5f, BodyType.DYNAMIC, 0.5f, 0.5f);
        RevoluteJoint j = world.add(a, new RevoluteJoint());
        j.other = world.ref(b);
        steps(2);
        assertThat(physics.jointCount()).isEqualTo(1);
        world.destroy(b);
        steps(2);
        assertThat(physics.jointCount()).isZero();
        assertThat(j.isMade()).isFalse();

        // removing the component removes the joint
        int c = box(3f, 5f, BodyType.DYNAMIC, 0.5f, 0.5f);
        world.add(c, new RevoluteJoint());
        steps(2);
        assertThat(physics.jointCount()).isEqualTo(1);
        world.remove(c, RevoluteJoint.class);
        steps(2);
        assertThat(physics.jointCount()).isZero();

        // the other entity has no body: tried for 10 steps, then given up
        int noBody = world.create();
        world.add(noBody, new Transform());
        int d = box(5f, 5f, BodyType.DYNAMIC, 0.5f, 0.5f);
        RevoluteJoint orphan = world.add(d, new RevoluteJoint());
        orphan.other = world.ref(noBody);
        steps(15);
        assertThat(orphan.isMade()).isFalse();
        assertThat(physics.jointCount()).isZero();
    }

    // ---- chains ----

    @Test
    void aRopeBridgeHangsBetweenPostsAndHoldsACrate() {
        int left = box(0f, 5f, BodyType.STATIC, 0.3f, 0.3f);
        int right = box(6f, 5f, BodyType.STATIC, 0.3f, 0.3f);
        int[] planks = Box2dChains.rope(world, prefabs, left, 0f, 5f, right, 6f, 5f, 10, "link", 1.05f);
        assertThat(planks).hasSize(10);
        steps(120);
        assertThat(physics.jointCount()).isEqualTo(11);
        // the middle sags, the ends stay at the posts
        float middle = t(planks[5]).position.y;
        assertThat(middle).isLessThan(5f).isGreaterThan(3.5f);
        assertThat(t(planks[0]).position.dst(0.3f, 4.95f)).isLessThan(0.3f);
        int crate = box(3f, 6f, BodyType.DYNAMIC, 0.5f, 0.5f);
        steps(120);
        assertThat(t(crate).position.y).isGreaterThan(3f);   // held by the bridge
        assertThat(world.has(planks[3], Grabbable.class)).isTrue();
    }

    @Test
    void aLampOnAChainSwingsFromTheCeiling() {
        int lamp = box(3f, 2f, BodyType.DYNAMIC, 0.4f, 0.4f);
        int[] links = Box2dChains.rope(world, prefabs, World.NONE, 0f, 5f, lamp, 3f, 2f, 6, "link", 1f);
        steps(300);
        assertThat(links).hasSize(6);
        // swung under the pivot, the chain about 4.24 m long
        assertThat(t(lamp).position.dst(0f, 5f)).isCloseTo(4.24f, within(0.15f));
    }

    // ---- water ----

    @Test
    void aHalfDenseCrateFloatsHalfSubmergedAndTheEventsFire() {
        int pool = box(0f, 1f, BodyType.STATIC, 10f, 2f);   // water surface at y = 2
        rb(pool).sensor = true;
        world.add(pool, new Buoyancy());
        int crate = box(0f, 4f, BodyType.DYNAMIC, 1f, 1f);
        rb(crate).density = 0.5f;
        steps(600);
        assertThat(t(crate).position.y).isCloseTo(2f, within(0.03f));   // centre at the surface: half under
        assertThat(seen).contains(new EnteredWater(crate, pool));
        // a dense crate sinks to the bottom of the pool (no floor: it leaves the water)
        int stone = box(2f, 1.5f, BodyType.DYNAMIC, 0.5f, 0.5f);
        rb(stone).density = 3f;
        steps(300);
        assertThat(seen).contains(new LeftWater(stone, pool));
    }

    @Test
    void theFlowCarriesFloatingBodies() {
        int pool = box(0f, 1f, BodyType.STATIC, 40f, 2f);
        rb(pool).sensor = true;
        Buoyancy water = world.add(pool, new Buoyancy());
        water.flowX = 1.5f;
        int crate = box(-10f, 2.5f, BodyType.DYNAMIC, 1f, 1f);
        rb(crate).density = 0.5f;
        steps(300);
        assertThat(rb(crate).velocity(new com.badlogic.gdx.math.Vector2()).x).isCloseTo(1.5f, within(0.2f));
        assertThat(t(crate).position.x).isGreaterThan(-7f);
    }

    // ---- breakables ----

    @Test
    void aBoardBreaksUnderAHeavyCrateAndSpawnsShards() {
        physics.setPrefabs(prefabs);
        box(0f, -0.5f, BodyType.STATIC, 20f, 1f);
        int board = box(0f, 2f, BodyType.STATIC, 3f, 0.2f);
        Breakable breakable = world.add(board, new Breakable());
        breakable.threshold = 5f;
        breakable.shardPrefab = "shard";
        breakable.shards = 3;
        int light = box(-1f, 2.4f, BodyType.DYNAMIC, 0.4f, 0.4f);   // set down gently: does not break it
        steps(60);
        assertThat(world.isAlive(board)).isTrue();
        int heavy = box(1f, 8f, BodyType.DYNAMIC, 0.8f, 0.8f);
        rb(heavy).density = 10f;
        steps(120);
        assertThat(world.isAlive(board)).isFalse();
        assertThat(seen.stream().filter(e -> e instanceof BodyBroken b && b.entity() == board)).hasSize(1);
        assertThat(physics.bodyCount()).isEqualTo(2 + 2 + 3 - 1);   // floor, light, heavy, 3 shards (board gone)
        assertThat(t(light).position.y).isLessThan(1f);   // fell to the floor
        assertThat(t(heavy).position.y).isLessThan(1f);
    }
}
