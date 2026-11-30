package dev.ember2d.kit.topdown.tactics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.assets.Assets;
import dev.ember2d.assets.AsyncLoad;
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
import dev.ember2d.kit.ai.AiLibrary;
import dev.ember2d.kit.ai.Blackboard;
import dev.ember2d.kit.ai.squad.Squad;
import dev.ember2d.kit.ai.tree.AiContext;
import dev.ember2d.kit.ai.utility.OptionLibrary;
import dev.ember2d.kit.bullets.BulletTypes;
import dev.ember2d.kit.common.HealthSystem;
import dev.ember2d.kit.common.Team;
import dev.ember2d.kit.topdown.shooter.ThrowSystem;
import dev.ember2d.kit.topdown.shooter.Thrown;
import dev.ember2d.kit.topdown.shooter.WeaponLibrary;
import com.badlogic.gdx.math.RandomXS128;
import dev.ember2d.kit.ai.tree.ActionRegistry;
import dev.ember2d.kit.ai.tree.Behaviour;
import dev.ember2d.kit.ai.tree.BehaviourSystem;
import dev.ember2d.kit.ai.tree.Status;
import dev.ember2d.kit.ai.tree.TreeLibrary;
import dev.ember2d.kit.common.Health;
import dev.ember2d.kit.topdown.TopDownBody;
import dev.ember2d.kit.topdown.TopDownSystem;
import dev.ember2d.kit.topdown.ai.AiSystem;
import dev.ember2d.kit.topdown.ai.PathPlanner;
import dev.ember2d.kit.topdown.ai.Steering;
import dev.ember2d.kit.topdown.rpg.Inventory;
import dev.ember2d.kit.topdown.rpg.ItemCatalog;
import dev.ember2d.kit.topdown.rpg.ItemPickup;
import dev.ember2d.kit.topdown.shooter.Weapon;
import java.lang.reflect.Proxy;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Top-down tactics: cover points, queries, the mover and the combat actions (F-038, I-1040). */
class TacticsTest {

    static final class FakeAssets implements Assets {
        final Map<String, JsonValue> files = new LinkedHashMap<>();

        void put(String id, String json) {
            files.put(id, new JsonReader().parse(json));
        }

        @Override
        public <T> T get(String id, Class<T> type) {
            return type.cast(files.get(id));
        }

        @Override
        public TextureRegion region(String id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public AsyncLoad loadGroup(String group) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void unloadGroup(String group) {
        }

        @Override
        public boolean isLoaded(String id) {
            return files.containsKey(id);
        }

        @Override
        public boolean contains(String id) {
            return files.containsKey(id);
        }

        @Override
        public int generation() {
            return 0;
        }

        @Override
        public String path(String id) {
            return id + ".json";
        }
    }

    /** 16 x 10 cells: a low block (crate) of 2 x 2 cells at x 7..8, y 4..5, and walls round the edges. */
    static TileGrid grid() {
        TileGrid g = new TileGrid(16, 10, 1f, 1f);
        for (int x = 0; x < 16; x++) {
            g.setSolid(x, 0, true);
            g.setSolid(x, 9, true);
        }
        for (int y = 0; y < 10; y++) {
            g.setSolid(0, y, true);
            g.setSolid(15, y, true);
        }
        for (int x = 7; x <= 8; x++) {
            for (int y = 4; y <= 5; y++) {
                g.setSolid(x, y, true);
            }
        }
        return g;
    }

    final Input noInput = (Input) Proxy.newProxyInstance(Input.class.getClassLoader(), new Class<?>[] {Input.class},
            (proxy, method, args) -> method.getName().equals("axis2") ? ((Vector2) args[1]).setZero()
                    : method.getReturnType() == boolean.class ? false : null);
    final World world = new World(false);
    final DefaultEventBus events = new DefaultEventBus(false);
    final TimeState time = new TimeState(1f / 60f);
    final TileGrid grid = grid();
    final PathPlanner planner = new PathPlanner(grid);
    final CoverPoints cover = new CoverPoints(grid, null);
    final Tactics tactics = new Tactics(cover);
    final FakeAssets assets = new FakeAssets();
    final ActionRegistry registry = new ActionRegistry();
    final TreeLibrary trees = new TreeLibrary(assets, registry);
    final AiLibrary layouts = new AiLibrary(assets);
    final TopDownMover mover = new TopDownMover(world);
    private int treeCount;

    TacticsTest() {
        tactics.paths = planner;
        TopDownActions.register(registry, tactics);
        assets.put("ai/soldier.board", """
                {"version": 1, "slots": {"see_target": "entity", "see_point": "point", "cover_point": "point",
                                         "crouched": "bool", "see_visible": "bool", "see_age": "float",
                                         "danger_point": "point", "danger_time": "float"}}
                """);
        Collision collision = new Collision(world, events);
        collision.addTileGrid(grid, 0);
        BehaviourSystem behaviours = new BehaviourSystem(world, trees, layouts, time, events);
        behaviours.setMover(mover);
        world.addSystem(behaviours);
        world.addSystem(new AiSystem(world, planner));
        world.addSystem(new TopDownSystem(world, collision, noInput, events));
        world.addSystem(new CollisionSystem(world, collision));
        events.beginFrame();
    }

    int agent(float x, float y, String root) {
        String id = "ai/t" + treeCount++;
        assets.put(id, "{\"version\": 1, \"root\": " + root + "}");
        int e = world.create();
        world.add(e, new Transform()).teleport(x, y);
        world.add(e, new Collider()).box.set(-0.3f, -0.3f, 0.6f, 0.6f);
        world.add(e, new Actor());
        world.add(e, new TopDownBody());
        world.add(e, new Steering()).mode = Steering.Mode.NONE;
        world.add(e, new Health());
        world.add(e, new Blackboard()).layout = "ai/soldier.board";
        Behaviour b = world.add(e, new Behaviour());
        b.tree = id;
        b.loop = false;
        return e;
    }

    Blackboard board(int e) {
        Blackboard b = world.get(e, Blackboard.class);
        if (!b.isBound()) {
            layouts.bind(b);
        }
        return b;
    }

    void steps(int n) {
        for (int i = 0; i < n; i++) {
            world.runPhase(Phase.FIXED, time);
            events.flush();
        }
    }

    Status runUntilDone(int e, int maxSteps) {
        Behaviour b = world.get(e, Behaviour.class);
        int i = 0;
        do {
            steps(1);   // at least once: a restart takes effect on the next step
        } while (++i < maxSteps && !b.isDone());
        return b.lastStatus();
    }

    @Test
    void coverIsGeneratedAlongWallsFacingThem() {
        Vector2 p = new Vector2();
        Vector2 f = new Vector2();
        int left = -1;
        for (int i = 0; i < cover.size(); i++) {
            cover.point(i, p);
            if (p.epsilonEquals(6.5f, 4.5f, 1e-4f)) {
                left = i;
            }
            int cx = grid.cellX(p.x);
            int cy = grid.cellY(p.y);
            assertThat(grid.solid(cx, cy)).as("cover is on free cells").isFalse();
        }
        assertThat(left).as("a point left of the crate").isNotNegative();
        assertThat(cover.facing(left, f)).isEqualTo(new Vector2(1f, 0f));
        assertThat(cover.isHigh(left)).isTrue();
        int placed = cover.add(3f, 3f, 0f, 2f, false);
        assertThat(cover.facing(placed, f)).isEqualTo(new Vector2(0f, 1f));
        assertThat(cover.isHigh(placed)).isFalse();
    }

    @Test
    void queriesFindHiddenFreePointsAndFlank() {
        Vector2 out = new Vector2();
        TacticalQuery q = new TacticalQuery().from(5.5f, 4.5f).threat(12.5f, 4.5f).maxDistance(4f);
        int i = cover.nearest(q, out);
        assertThat(out).as("behind the crate from a threat on the right").isEqualTo(new Vector2(6.5f, 4.5f));

        cover.reserve(i, 99);
        int j = cover.nearest(q.notTakenBy(5), out);
        assertThat(j).isNotEqualTo(i);
        assertThat(out.x).as("still behind the crate").isEqualTo(6.5f);
        assertThat(cover.nearest(q.notTakenBy(99), out)).as("its own point is free to it").isEqualTo(i);
        cover.release(99);
        assertThat(cover.takenBy(i)).isEqualTo(World.NONE);

        int dead = world.create();
        cover.reserve(i, dead);
        world.destroy(dead);
        steps(1);
        cover.releaseDead(world);
        assertThat(cover.takenBy(i)).isEqualTo(World.NONE);

        assertThat(cover.nearest(new TacticalQuery().from(3.5f, 4.5f).threat(12.5f, 4.5f).maxDistance(1.5f), out))
                .as("open ground in the threat's view").isEqualTo(-1);
        int near = cover.nearest(new TacticalQuery().from(12.5f, 7.5f).threat(12.5f, 4.5f).maxDistance(10f)
                .minThreatDistance(2f).hidden(false), out);
        assertThat(near).isNotNegative();
        assertThat(out.dst(12.5f, 4.5f)).isGreaterThanOrEqualTo(2f);

        cover.nearest(new TacticalQuery().from(5.5f, 4.5f).threat(12.5f, 4.5f).maxDistance(5f), out);
        Vector2 plain = new Vector2(out);
        cover.nearest(new TacticalQuery().from(5.5f, 4.5f).threat(12.5f, 4.5f).maxDistance(5f).flank(2f), out);
        assertThat(Math.abs(out.y - 4.5f)).as("flanking moves sideways").isGreaterThan(Math.abs(plain.y - 4.5f));
    }

    @Test
    void findCoverReservesAndTheMoverTakesTheAgentThere() {
        int foe = world.create();
        world.add(foe, new Transform()).teleport(12.5f, 4.5f);
        int e = agent(4.5f, 4.5f, """
                {"sequence": [{"action": "find_cover", "threat": "see_target"},
                              {"action": "move_to", "target": "cover_point"},
                              {"action": "crouch", "seconds": 0.2}]}
                """);
        steps(1);
        Blackboard b = board(e);
        b.setEntity(b.key("see_target"), foe);
        world.get(e, Behaviour.class).restart();
        Status s = runUntilDone(e, 60 * 10);
        assertThat(s).isEqualTo(Status.SUCCESS);
        Vector2 point = b.getPoint(b.key("cover_point"), new Vector2());
        assertThat(point).isEqualTo(new Vector2(6.5f, 4.5f));
        assertThat(world.get(e, Transform.class).position.dst(point)).isLessThanOrEqualTo(0.5f);
        int held = -1;
        for (int i = 0; i < cover.size(); i++) {
            if (cover.takenBy(i) == e) {
                held = i;
            }
        }
        assertThat(held).as("the point is reserved").isNotNegative();
        assertThat(b.getBool(b.key("crouched"))).as("stood up after crouching").isFalse();
    }

    @Test
    void moverScalesSpeedAndRestoresIt() {
        int e = agent(2.5f, 2.5f, "{\"action\": \"wait\", \"seconds\": 100}");
        TopDownBody body = world.get(e, TopDownBody.class);
        float base = body.maxSpeed;
        mover.moveTo(e, 5.5f, 2.5f, 0.5f);
        assertThat(body.maxSpeed).isCloseTo(base * 0.5f, within(1e-4f));
        assertThat(mover.arrived(e)).isFalse();
        mover.moveTo(e, 5.5f, 2.5f, 2f);
        assertThat(body.maxSpeed).as("scaled from the base, not again").isCloseTo(base * 2f, within(1e-4f));
        for (int i = 0; i < 600 && !mover.arrived(e); i++) {
            steps(1);
        }
        assertThat(mover.arrived(e)).isTrue();
        mover.stop(e);
        assertThat(body.maxSpeed).isEqualTo(base);
        assertThat(world.get(e, Steering.class).mode).isEqualTo(Steering.Mode.NONE);
    }

    @Test
    void shootBurstPullsTheTriggerAfterTheReactionThenStops() {
        int foe = world.create();
        world.add(foe, new Transform()).teleport(2.5f, 7.5f);
        int e = agent(2.5f, 2.5f, "{\"action\": \"shoot_burst\", \"rounds\": 2, \"reaction\": 0.1}");
        Weapon w = world.add(e, new Weapon());
        w.ammo = 10;
        steps(1);
        board(e).setEntity(board(e).key("see_target"), foe);
        world.get(e, Behaviour.class).restart();
        steps(3);
        assertThat(w.trigger).as("reacting").isFalse();
        steps(10);
        assertThat(w.trigger).as("firing").isTrue();
        TopDownBody body = world.get(e, TopDownBody.class);
        assertThat(body.facingY).as("faces the target, give or take the aim error").isGreaterThan(0.95f);
        assertThat(runUntilDone(e, 120)).isEqualTo(Status.SUCCESS);
        assertThat(w.trigger).isFalse();

        int empty = agent(4.5f, 2.5f, "{\"action\": \"shoot_burst\"}");
        world.add(empty, new Weapon()).ammo = 0;
        steps(1);
        board(empty).setEntity(board(empty).key("see_target"), foe);
        world.get(empty, Behaviour.class).restart();
        assertThat(runUntilDone(empty, 10)).as("no ammo").isEqualTo(Status.FAILURE);
    }

    @Test
    void reloadWaitsAndHealUsesAnItem() {
        int e = agent(2.5f, 2.5f, "{\"action\": \"reload\"}");
        Weapon w = world.add(e, new Weapon());
        w.reloading = true;
        steps(5);
        assertThat(world.get(e, Behaviour.class).isDone()).isFalse();
        w.reloading = false;
        assertThat(runUntilDone(e, 5)).isEqualTo(Status.SUCCESS);

        ItemCatalog catalog = ItemCatalog.parse(new JsonReader().parse("""
                {"version": 1, "items": {"medkit": {"name": "Medkit", "stack": 3}}}
                """), "items.json");
        int h = agent(4.5f, 2.5f, "{\"action\": \"heal\", \"amount\": 2}");
        Health health = world.get(h, Health.class);
        health.max = 5;
        health.current = 2;
        world.add(h, new Inventory()).add(catalog, "medkit", 1);
        assertThat(runUntilDone(h, 5)).isEqualTo(Status.SUCCESS);
        assertThat(health.current).isEqualTo(4);
        assertThat(world.get(h, Inventory.class).count("medkit")).isZero();
        world.get(h, Behaviour.class).restart();
        assertThat(runUntilDone(h, 5)).as("none left").isEqualTo(Status.FAILURE);
    }

    @Test
    void lootWalksToThePickup() {
        int pickup = world.create();
        world.add(pickup, new Transform()).teleport(4.5f, 2.5f);
        world.add(pickup, new ItemPickup()).item = "medkit";
        int e = agent(2.5f, 2.5f, "{\"action\": \"loot\", \"radius\": 5}");
        assertThat(runUntilDone(e, 600)).isEqualTo(Status.SUCCESS);
        assertThat(world.get(e, Transform.class).position.dst(4.5f, 2.5f)).isLessThanOrEqualTo(0.6f);
        int far = agent(13.5f, 7.5f, "{\"action\": \"loot\", \"radius\": 2}");
        assertThat(runUntilDone(far, 5)).as("nothing near").isEqualTo(Status.FAILURE);
    }

    @Test
    void backOffFleeSearchAndPatrolMove() {
        int foe = world.create();
        world.add(foe, new Transform()).teleport(4.5f, 2.5f);
        int e = agent(5.5f, 2.5f, "{\"action\": \"back_off\", \"min\": 3, \"threat\": \"see_target\"}");
        steps(1);
        board(e).setEntity(board(e).key("see_target"), foe);
        world.get(e, Behaviour.class).restart();
        assertThat(runUntilDone(e, 600)).isEqualTo(Status.SUCCESS);
        assertThat(world.get(e, Transform.class).position.dst(4.5f, 2.5f)).isGreaterThanOrEqualTo(2.9f);

        int f = agent(5.5f, 2.5f, "{\"action\": \"flee\", \"distance\": 6, \"threat\": \"see_target\"}");
        steps(1);
        board(f).setEntity(board(f).key("see_target"), foe);
        world.get(f, Behaviour.class).restart();
        assertThat(runUntilDone(f, 60 * 10)).isEqualTo(Status.SUCCESS);
        Vector2 at = world.get(f, Transform.class).position;
        assertThat(at.dst(4.5f, 2.5f)).as("got away").isGreaterThan(4f);
        assertThat(grid.solid(grid.cellX(at.x), grid.cellY(at.y))).isFalse();

        int s = agent(2.5f, 7.5f, "{\"action\": \"search\", \"look\": 0.5}");
        steps(1);
        board(s).setPoint(board(s).key("see_point"), 4.5f, 7.5f);
        world.get(s, Behaviour.class).restart();
        assertThat(runUntilDone(s, 600)).isEqualTo(Status.SUCCESS);
        assertThat(world.get(s, Transform.class).position.dst(4.5f, 7.5f)).isLessThanOrEqualTo(0.5f);

        int p = agent(10.5f, 2.5f, "{\"action\": \"patrol\"}");
        Patrol route = world.add(p, new Patrol());
        route.points = new float[] {12.5f, 2.5f, 12.5f, 7.5f};
        boolean reachedSecond = false;
        for (int i = 0; i < 60 * 15 && !reachedSecond; i++) {
            steps(1);
            reachedSecond = world.get(p, Transform.class).position.dst(12.5f, 7.5f) < 0.5f;
        }
        assertThat(reachedSecond).isTrue();
        assertThat(world.get(p, Behaviour.class).isDone()).as("patrols forever").isFalse();
    }

    void grenades() {
        BulletTypes types = BulletTypes.parse(new JsonReader().parse("""
                {"version": 1, "types": {"pellet": {"region": "tex.p", "radius": 0.1, "lifetime": 30}}}
                """), "bullets.json");
        assets.put("grenade", """
                {"version": 1, "fireRate": 1, "muzzle": 0.5, "throw": {"range": 10, "fuse": 2, "radius": 2}}
                """);
        tactics.weaponDefs = new WeaponLibrary(assets, types);
        HealthSystem health = new HealthSystem(world, events);
        tactics.throwing = new ThrowSystem(world, health, events);
        world.addSystem(tactics.throwing);
    }

    @Test
    void throwUsesAGrenadeAndTheDangerSenseWarnsThoseNearby() {
        grenades();
        ItemCatalog catalog = ItemCatalog.parse(new JsonReader().parse("""
                {"version": 1, "items": {"grenade": {"name": "Grenade", "stack": 3}}}
                """), "items.json");
        int e = agent(2.5f, 2.5f, "{\"action\": \"throw\", \"windup\": 0.1}");
        world.add(e, new Inventory()).add(catalog, "grenade", 1);
        steps(1);
        board(e).setPoint(board(e).key("see_point"), 10.5f, 2.5f);
        world.get(e, Behaviour.class).restart();
        assertThat(runUntilDone(e, 60)).isEqualTo(Status.SUCCESS);
        assertThat(world.get(e, Inventory.class).count("grenade")).isZero();
        steps(1);
        Thrown t = world.get(world.family(Thrown.class).entities().first(), Thrown.class);
        assertThat(t.toX).isCloseTo(10.5f, within(1e-3f));
        assertThat(t.toY).isCloseTo(2.5f, within(1e-3f));
        assertThat(world.get(e, TopDownBody.class).facingX).as("faced the target").isCloseTo(1f, within(1e-4f));

        int near = agent(11.5f, 2.5f, "{\"action\": \"wait\", \"seconds\": 100}");
        int away = agent(2.5f, 7.5f, "{\"action\": \"wait\", \"seconds\": 100}");
        steps(1);
        DangerSense danger = new DangerSense(world);
        danger.sense(world, near, board(near), 0f);
        danger.sense(world, away, board(away), 0f);
        assertThat(board(near).getFloat(board(near).key("danger_time"))).isBetween(1f, 2f);
        assertThat(board(near).getPoint(board(near).key("danger_point"), new Vector2()).x)
                .isCloseTo(10.5f, within(1e-3f));
        assertThat(board(away).getFloat(board(away).key("danger_time"))).isEqualTo(DangerSense.NONE);

        world.get(e, Behaviour.class).restart();
        assertThat(runUntilDone(e, 60)).as("no grenades left").isEqualTo(Status.FAILURE);
    }

    @Test
    void tacticalInputsReadTheSituation() {
        grenades();
        OptionLibrary options = new OptionLibrary(assets, registry, layouts);
        TacticalInputs.register(options, tactics, world);
        int foe = world.create();
        world.add(foe, new Transform()).teleport(9.5f, 4.5f);   // right behind the crate
        int e = agent(4.5f, 4.5f, "{\"action\": \"wait\", \"seconds\": 100}");
        world.add(e, new Squad()).id = "a";
        int mate = agent(2.5f, 2.5f, "{\"action\": \"wait\", \"seconds\": 100}");
        world.add(mate, new Squad()).id = "a";
        int stranger = agent(2.5f, 7.5f, "{\"action\": \"wait\", \"seconds\": 100}");
        world.add(stranger, new Squad()).id = "b";
        Weapon gun = world.add(e, new Weapon());
        gun.weapon = "grenade";
        steps(1);
        Blackboard b = board(e);
        b.setEntity(b.key("see_target"), foe);
        b.setPoint(b.key("see_point"), 9.5f, 4.5f);
        b.set(b.key("see_age"), 2.5f);
        AiContext c = new AiContext().set(world, e, b, events, new RandomXS128(1));
        Health h = world.get(e, Health.class);
        h.max = 4;
        h.current = 1;
        assertThat(options.inputFor("health_fraction").read(c)).isEqualTo(0.25f);
        assertThat(options.inputFor("threat_distance").read(c)).isCloseTo(5f, within(1e-4f));
        assertThat(options.inputFor("threat_in_cover_seconds").read(c)).as("hidden and still there").isEqualTo(2.5f);
        world.get(foe, Transform.class).teleport(9.5f, 8f);
        assertThat(options.inputFor("threat_in_cover_seconds").read(c)).as("moved on").isZero();
        b.setPoint(b.key("see_point"), 12.5f, 4.5f);
        world.get(foe, Transform.class).teleport(12.5f, 4.5f);
        assertThat(options.inputFor("threat_in_cover_seconds").read(c)).as("hidden only by the agent's own cover")
                .isZero();
        b.set(b.key("see_visible"), true);
        assertThat(options.inputFor("threat_in_cover_seconds").read(c)).as("in sight").isZero();
        assertThat(options.inputFor("cover_distance").read(c)).as("the crate at 6.5").isCloseTo(2f, within(1e-4f));
        assertThat(options.inputFor("grenades").read(c)).isZero();
        assertThat(options.inputFor("ammo_fraction").read(c)).as("no magazine").isEqualTo(1f);
        assertThat(options.inputFor("allies").read(c)).isEqualTo(1f);
        world.get(mate, Health.class).dead = true;
        assertThat(options.inputFor("allies").read(c)).isZero();
    }
}
