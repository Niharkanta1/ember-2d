package dev.ember2d.demo.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.assets.Assets;
import dev.ember2d.collision.TileGrid;
import dev.ember2d.core.Phase;
import dev.ember2d.core.internal.TimeState;
import dev.ember2d.data.ComponentRegistry;
import dev.ember2d.data.PrefabLibrary;
import dev.ember2d.ecs.World;
import dev.ember2d.event.internal.DefaultEventBus;
import dev.ember2d.input.Input;
import dev.ember2d.kit.ai.Blackboard;
import dev.ember2d.kit.ai.Brain;
import dev.ember2d.kit.ai.Sight;
import dev.ember2d.kit.ai.TileLineOfSight;
import dev.ember2d.kit.ai.tree.ActionRegistry;
import dev.ember2d.kit.ai.tree.TreeLibrary;
import dev.ember2d.kit.ai.utility.Choice;
import dev.ember2d.kit.common.Health;
import dev.ember2d.kit.topdown.TopDownBody;
import dev.ember2d.kit.topdown.rpg.Inventory;
import dev.ember2d.kit.topdown.shooter.ShotEvents;
import dev.ember2d.kit.topdown.shooter.Weapon;
import dev.ember2d.kit.topdown.tactics.Tactics;
import dev.ember2d.kit.topdown.tactics.TopDownActions;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * The soldier AI in the squad room, headless and seeded (F-038 acceptance 1 and 3, I-1050): the shipped option set
 * and trees (data only) on the shipped map, with the room's systems from {@link SquadRoom}. Each test sets up one
 * situation and checks what the soldiers do.
 */
class SquadScenarioTest {

    static final Path ASSETS = Path.of("assets");
    static final float STEP = 1f / 60f;

    final Map<String, String> manifest = new HashMap<>();
    final DefaultEventBus events = new DefaultEventBus(false);
    final Assets assets;
    final World world = new World(false);
    final TimeState time = new TimeState(STEP);
    boolean fire;
    final Input input;
    final TileGrid grid;
    final Vector2 exit = new Vector2();
    final SquadRoom room;
    final PrefabLibrary prefabs;
    final TileLineOfSight sight;
    final List<String> thrown = new ArrayList<>();

    SquadScenarioTest() {
        for (JsonValue e = json("manifest.json").get("assets").child; e != null; e = e.next) {
            manifest.put(e.getString("id"), e.getString("path"));
        }
        assets = (Assets) Proxy.newProxyInstance(Assets.class.getClassLoader(), new Class<?>[] {Assets.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "get" -> json(manifest.get((String) args[0]));
                    case "contains", "isLoaded" -> manifest.containsKey((String) args[0]);
                    case "path" -> manifest.getOrDefault((String) args[0], (String) args[0]);
                    case "generation" -> 0;
                    default -> method.getReturnType() == boolean.class ? false : null;
                });
        input = (Input) Proxy.newProxyInstance(Input.class.getClassLoader(), new Class<?>[] {Input.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "pressed" -> "fire".equals(args[0]) && fire;
                    case "axis2" -> ((Vector2) args[1]).setZero();
                    default -> method.getReturnType() == boolean.class ? false
                            : method.getReturnType() == float.class ? 0f : null;
                });
        grid = mapGrid();
        ComponentRegistry registry = new ComponentRegistry();
        new DemoAiComponents().register(registry);
        prefabs = new PrefabLibrary(registry, assets, events);
        room = new SquadRoom(world, assets, events, time, grid, input, exit.x, exit.y);
        room.utility.setSeed(38);
        room.behaviours.setSeed(38);
        room.bullets.setSeed(38);
        sight = new TileLineOfSight(grid);
        events.on(ShotEvents.Thrown.class, e -> thrown.add(e.thrower + "@" + Math.round(e.x) + "," + Math.round(e.y)));
        events.beginFrame();
    }

    static JsonValue json(String path) {
        try {
            return new JsonReader().parse(Files.readString(ASSETS.resolve(path)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The shipped map's walls layer as a grid (row 0 of the CSV is the top), and the exit marker. */
    TileGrid mapGrid() {
        try {
            String tmx = Files.readString(ASSETS.resolve("maps/squad.tmx"));
            Matcher size = Pattern.compile("<map [^>]*width=\"(\\d+)\" height=\"(\\d+)\"").matcher(tmx);
            assertThat(size.find()).isTrue();
            int w = Integer.parseInt(size.group(1));
            int h = Integer.parseInt(size.group(2));
            Matcher walls = Pattern.compile("name=\"walls\".*?<data encoding=\"csv\">(.*?)</data>", Pattern.DOTALL)
                    .matcher(tmx);
            assertThat(walls.find()).isTrue();
            String[] cells = walls.group(1).trim().split("[,\\s]+");
            TileGrid g = new TileGrid(w, h, 1f, 1f);
            for (int i = 0; i < cells.length; i++) {
                if (!cells[i].equals("0")) {
                    g.setSolid(i % w, h - 1 - i / w, true);
                }
            }
            Matcher m = Pattern.compile("name=\"exit\" x=\"(\\d+)\" y=\"(\\d+)\"").matcher(tmx);
            assertThat(m.find()).isTrue();
            exit.set(Integer.parseInt(m.group(1)) / 16f, h - Integer.parseInt(m.group(2)) / 16f);
            return g;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    int player(float x, float y) {
        int e = prefabs.spawn(world, "player", x, y);
        world.get(e, Health.class).max = 1000;   // the player outlasts every scenario
        return e;
    }

    int soldier(float x, float y) {
        int e = prefabs.spawn(world, "soldier", x, y);
        world.runPhase(Phase.UPDATE, time);   // nothing runs in UPDATE: lets the queued components land
        room.soldier(e);
        watched.add(e);
        return e;
    }

    /** Watched soldiers: their option and position every half second, for failure messages. */
    final IntArray watched = new IntArray();
    final StringBuilder trace = new StringBuilder();
    int stepCount;

    void steps(int n) {
        for (int i = 0; i < n; i++) {
            world.runPhase(Phase.FIXED, time);
            events.flush();
            if (stepCount++ % 30 == 0) {
                for (int j = 0; j < watched.size; j++) {
                    int e = watched.get(j);
                    if (world.isAlive(e)) {
                        trace.append(String.format(java.util.Locale.ROOT, "%.1f s #%d %s (%.1f, %.1f)%n",
                                stepCount * STEP, e, option(e), at(e).x, at(e).y));
                    }
                }
            }
        }
    }

    /** Failure context: the watched soldiers' trace. */
    String trace() {
        return System.lineSeparator() + trace;
    }

    void seconds(float s) {
        steps(Math.round(s / STEP));
    }

    Vector2 at(int e) {
        return SquadRoom.position(world, e);
    }

    String option(int e) {
        Choice c = world.get(e, Choice.class);
        return c == null ? null : c.current();
    }

    boolean sees(int a, int b) {
        return sight.clear(at(a).x, at(a).y, at(b).x, at(b).y);
    }

    void face(int e, float x, float y) {
        world.get(e, Sight.class).facing.set(x - at(e).x, y - at(e).y);
    }

    /** Aims the player's gun at a point (no Aim system here: the weapon fires along the body's facing). */
    void aim(int p, float x, float y) {
        TopDownBody body = world.get(p, TopDownBody.class);
        Vector2 d = new Vector2(x, y).sub(at(p)).nor();
        body.facingX = d.x;
        body.facingY = d.y;
    }

    @Test
    void theShippedDataLoads() {
        ActionRegistry actions = new ActionRegistry();
        TopDownActions.register(actions, new Tactics(room.cover));
        TreeLibrary trees = new TreeLibrary(assets, actions);
        int count = 0;
        for (Map.Entry<String, String> e : manifest.entrySet()) {
            if (e.getValue().endsWith(".tree.json")) {
                assertThat(trees.tree(e.getKey()).id()).isEqualTo(e.getKey());
                count++;
            }
        }
        assertThat(count).as("the soldier's eleven, the village's two, the crowd's two").isEqualTo(15);
        assertThat(room.options.set("ai/soldier.options")).isNotNull();
        assertThat(room.cover.size()).isGreaterThan(40);
        assertThat(grid.solid(0, 8) || grid.solid(0, 9)).as("the exit gap").isFalse();
    }

    @Test
    void shotAtASoldierRunsToCoverHiddenFromTheShooter() {
        int s = soldier(14.5f, 11.5f);
        world.get(s, Health.class).max = 30;
        int p = player(22.5f, 11.5f);
        face(s, 22.5f, 11.5f);
        seconds(0.5f);
        assertThat(sees(s, p)).as("in the open").isTrue();
        aim(p, at(s).x, at(s).y + 0.45f);
        fire = true;
        seconds(0.4f);
        fire = false;
        Blackboard b = world.get(s, Blackboard.class);
        Set<String> options = new LinkedHashSet<>();
        boolean covered = false;
        for (int i = 0; i < 60 * 8 && !covered; i++) {
            steps(1);
            options.add(option(s));
            covered = b.getBool(b.key("crouched")) && !sees(s, p);
        }
        assertThat(options).as("took cover").containsAnyOf("take_cover", "scatter");
        assertThat(covered).as("crouched out of the shooter's sight" + trace()).isTrue();
        Vector2 point = b.getPoint(b.key("cover_point"), new Vector2());
        assertThat(at(s).dst(point)).isLessThan(0.6f);
    }

    @Test
    void soldiersTakeTurnsShootingThroughTheAttackToken() {
        IntArray squad = new IntArray();
        for (float[] xy : new float[][] {{7.5f, 11.5f}, {6.5f, 9.5f}, {6.5f, 7.5f}, {8.5f, 4.5f}}) {
            squad.add(soldier(xy[0], xy[1]));
        }
        int p = player(15.5f, 8f);
        world.get(p, Health.class).invulnerableSeconds = 0f;
        Set<Integer> attackers = new LinkedHashSet<>();
        int most = 0;
        for (int i = 0; i < 60 * 25; i++) {
            steps(1);
            int now = 0;
            for (int j = 0; j < squad.size; j++) {
                if ("attack".equals(option(squad.get(j)))) {
                    now++;
                    attackers.add(squad.get(j));
                }
            }
            most = Math.max(most, now);
            assertThat(room.squads.holders(SquadRoom.SQUAD, "attack")).isLessThanOrEqualTo(2);
        }
        assertThat(most).as("two shoot at once").isEqualTo(2);
        assertThat(attackers.size()).as("the turns go round").isGreaterThanOrEqualTo(3);
    }

    @Test
    void aGrenadeOnlyForAPlayerCampingBehindACrate() {
        int s = soldier(12.5f, 10.5f);
        int p = player(24.5f, 8.5f);   // in the open: no crate next to the player
        face(s, 24.5f, 8.5f);
        seconds(8f);
        assertThat(thrown).as("not at a player in the open" + trace()).isEmpty();

        world.get(p, dev.ember2d.ecs.Transform.class).teleport(19.6f, 11.6f);   // seen next to the crate
        face(s, 19.6f, 11.6f);
        for (int i = 0; i < 60 * 3 && !world.get(s, Blackboard.class).getBool(
                world.get(s, Blackboard.class).key("see_visible")); i++) {
            steps(1);
        }
        world.get(p, dev.ember2d.ecs.Transform.class).teleport(19.6f, 10.3f);   // and ducks behind it
        for (int i = 0; i < 60 * 10 && thrown.isEmpty(); i++) {
            steps(1);
        }
        assertThat(thrown).as("one grenade at the hiding place" + trace()).hasSize(1);
        assertThat(thrown.get(0)).startsWith(s + "@");
        assertThat(world.get(s, Inventory.class).count("grenade")).isZero();
    }

    @Test
    void anEmptyRifleIsReloadedInCover() {
        int s = soldier(14.5f, 11.5f);
        int p = player(22.5f, 11.5f);
        face(s, 22.5f, 11.5f);
        seconds(0.5f);
        world.get(s, Weapon.class).ammo = 0;
        Weapon w = world.get(s, Weapon.class);
        boolean reloaded = false;
        for (int i = 0; i < 60 * 8 && !reloaded; i++) {
            steps(1);
            if (w.reloading) {
                reloaded = true;
                assertThat(option(s)).isEqualTo("reload");
                assertThat(sees(s, p)).as("reloading out of sight").isFalse();
            }
        }
        assertThat(reloaded).as("reloaded" + trace()).isTrue();
    }

    @Test
    void aWoundedSoldierHealsOnlyWhenUnseen() {
        int s = soldier(14.5f, 11.5f);
        int mate = soldier(3.5f, 15.5f);   // not alone, so it does not flee
        int p = player(22.5f, 11.5f);
        face(s, 22.5f, 11.5f);
        face(mate, 2f, 16f);
        seconds(0.5f);
        Health h = world.get(s, Health.class);
        h.current = 1;
        seconds(1f);
        boolean sawWhileHealing = false;
        int before = world.get(s, Inventory.class).count("medkit");
        for (int i = 0; i < 60 * 10 && h.current < 3; i++) {
            steps(1);
            if ("heal".equals(option(s)) && world.get(s, Blackboard.class).getBool(
                    world.get(s, Blackboard.class).key("see_visible"))) {
                sawWhileHealing = true;
            }
        }
        assertThat(h.current).as("healed").isEqualTo(3);
        assertThat(before - world.get(s, Inventory.class).count("medkit")).isEqualTo(1);
        assertThat(sawWhileHealing).as("never while the player watched").isFalse();
    }

    @Test
    void aSoldierBacksOffAtCloseRange() {
        int s = soldier(14.5f, 11.5f);
        int p = player(16.2f, 11.5f);
        face(s, 16.2f, 11.5f);
        assertThat(at(s).dst(at(p))).isLessThan(2f);
        Set<String> options = new LinkedHashSet<>();
        for (int i = 0; i < 60 * 4; i++) {
            steps(1);
            options.add(option(s));
        }
        assertThat(options).contains("back_off");
        assertThat(at(s).dst(at(p))).as("keeps its distance" + trace()).isGreaterThanOrEqualTo(3.4f);
    }

    @Test
    void theLastWoundedSoldierFleesToTheExit() {
        int s = soldier(14.5f, 11.5f);
        int p = player(22.5f, 11.5f);
        face(s, 22.5f, 11.5f);
        seconds(0.5f);
        world.get(s, Health.class).current = 1;
        boolean fled = false;
        for (int i = 0; i < 60 * 20 && room.escaped == 0; i++) {
            steps(1);
            fled |= "flee".equals(option(s));
        }
        assertThat(fled).isTrue();
        assertThat(room.escaped).as("reached the exit" + trace()).isEqualTo(1);
        assertThat(world.isAlive(s)).isFalse();
        assertThat(world.isAlive(p)).isTrue();
    }

    @Test
    void decisionsAreTheSameForTheSameSeed() {
        assertThat(run()).isEqualTo(new SquadScenarioTest().run());
    }

    /** The squad against a player who fires a few bursts; returns every soldier's decision log. */
    String run() {
        IntArray squad = new IntArray();
        for (float[] xy : new float[][] {{7.5f, 11.5f}, {6.5f, 9.5f}, {6.5f, 7.5f}, {8.5f, 4.5f}}) {
            squad.add(soldier(xy[0], xy[1]));
        }
        int p = player(15.5f, 8f);
        aim(p, 7f, 9f);
        for (int burst = 0; burst < 4; burst++) {
            fire = true;
            seconds(0.3f);
            fire = false;
            seconds(2.5f);
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < squad.size; i++) {
            Choice c = world.get(squad.get(i), Choice.class);
            out.append(squad.get(i)).append(c == null ? "dead" : c.log()).append('\n');
        }
        return out.toString();
    }

    @Test
    void everySoldierThinksWithTheSoldierOptionSet() {
        int s = soldier(14.5f, 11.5f);
        assertThat(world.get(s, Brain.class).options).isEqualTo("ai/soldier.options");
        assertThat(world.get(s, Inventory.class).count("grenade")).isEqualTo(SquadRoom.GRENADES);
        Blackboard b = world.get(s, Blackboard.class);
        assertThat(b.getPoint(b.key("exit_point"), new Vector2())).isEqualTo(exit);
        seconds(1f);
        assertThat(option(s)).as("nothing known: holds").isEqualTo("hold");
    }
}
