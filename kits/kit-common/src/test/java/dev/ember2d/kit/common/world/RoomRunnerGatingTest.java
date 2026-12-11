package dev.ember2d.kit.common.world;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.MapObject;
import com.badlogic.gdx.maps.objects.RectangleMapObject;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.collision.Collision;
import dev.ember2d.core.internal.TimeState;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.event.internal.DefaultEventBus;
import dev.ember2d.save.WorldFlags;
import dev.ember2d.tilemap.MapWorld;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.TileMapException;
import dev.ember2d.tilemap.WorldRoom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Run-time gating (F-080 criterion 4): locked edges and doors refuse, pickups grant, keys are used up. */
class RoomRunnerGatingTest {

    static final float DT = 1f / 60f;
    static final float PPU = 16f;

    /** hall | vault side by side (10 x 10 units each); the crypt far away, reached by the hall's door. */
    final MapWorld castle = MapWorld.builder(PPU)
            .room("hall", "room.hall", 0, 0, 160, 160)
            .room("vault", "room.vault", 160, 0, 160, 160)
            .room("crypt", "room.crypt", 800, 0, 160, 160)
            .build();

    final World world = new World(false);
    final DefaultEventBus bus = new DefaultEventBus(false);
    final Collision collision = new Collision(world, bus);
    final TimeState time = new TimeState(DT);
    final WorldFlags flags = new WorldFlags(null);
    final Gates gates = new Gates(flags);
    final List<String> log = new ArrayList<>();
    final int player = world.create();
    /** Per room: objects as {name, x, y, w, h (pixels, y up), key, value, ...}. */
    final Map<String, List<String[]>> objects = new HashMap<>();
    RoomRunner runner;

    RoomRunnerGatingTest() {
        world.add(player, Transform.class);
        objects.put("hall", new ArrayList<>());
        objects.put("vault", new ArrayList<>());
        objects.put("crypt", new ArrayList<>());
        runner = new RoomRunner(new RoomRunnerTest.FakeAssets(), time, world, collision, castle, player,
                new RoomListener() {
                    @Override
                    public void roomEntered(WorldRoom room, TileMap map) {
                        log.add("enter " + room.name());
                    }

                    @Override
                    public void exitBlocked(ExitBlocked blocked) {
                        log.add("blocked " + blocked.room() + " " + blocked.missing());
                    }

                    @Override
                    public void granted(Granted granted) {
                        log.add("granted " + granted.grants() + " " + granted.room() + "/" + granted.object());
                    }
                }).maps(this::roomMap).spawner(this::spawn).manageGroups(false).gates(gates);
    }

    void object(String room, String name, float x, float y, float w, float h, String... props) {
        String[] o = new String[5 + props.length];
        o[0] = name;
        o[1] = String.valueOf(x);
        o[2] = String.valueOf(y);
        o[3] = String.valueOf(w);
        o[4] = String.valueOf(h);
        System.arraycopy(props, 0, o, 5, props.length);
        objects.get(room).add(o);
    }

    TileMap roomMap(WorldRoom room) {
        TiledMap tiled = new TiledMap();
        tiled.getProperties().put("width", 10);
        tiled.getProperties().put("height", 10);
        tiled.getProperties().put("tilewidth", 16);
        tiled.getProperties().put("tileheight", 16);
        tiled.getProperties().put("orientation", "orthogonal");
        MapLayer layer = new MapLayer();
        layer.setName("objects");
        for (String[] o : objects.get(room.name())) {
            RectangleMapObject r = new RectangleMapObject(Float.parseFloat(o[1]), Float.parseFloat(o[2]),
                    Float.parseFloat(o[3]), Float.parseFloat(o[4]));
            r.setName(o[0]);
            for (int i = 5; i < o.length; i += 2) {
                r.getProperties().put(o[i], o[i + 1]);
            }
            layer.getObjects().add(r);
        }
        tiled.getLayers().add(layer);
        return TileMap.of(tiled, "maps/" + room.name() + ".tmx", PPU);
    }

    /** One entity per object with a {@code type}, at the object's bottom centre (as MapSpawner places them). */
    IntArray spawn(World w, TileMap map) {
        IntArray out = new IntArray();
        float unit = 1f / PPU;
        for (MapObject o : map.tiled().getLayers().get(0).getObjects()) {
            if (o.getProperties().get("type") == null) {
                continue;
            }
            com.badlogic.gdx.math.Rectangle r = ((RectangleMapObject) o).getRectangle();
            int e = w.create();
            w.add(e, Transform.class).teleport((r.x + r.width / 2f) * unit, r.y * unit);
            w.setName(e, o.getName() + "@" + map.source());
            out.add(e);
        }
        return out;
    }

    Transform hero() {
        return world.get(player, Transform.class);
    }

    void frames(int n) {
        for (int i = 0; i < n; i++) {
            runner.update(DT);
        }
    }

    /** The hall: a red lock on its right edge, a red key at (3, 2) units, a door to the crypt needing dash. */
    void castleWithLocks() {
        object("hall", "lock", 144f, 0f, 16f, 160f, "requires", "key:red");
        object("hall", "redKey", 40f, 24f, 16f, 16f, "grants", "key:red", "type", "key");
        object("hall", "stairs", 96f, 16f, 32f, 32f, "exit", "crypt", "requires", "ability:dash");
    }

    @Test
    void aLockedEdgeRefusesUntilTheKeyIsTakenThenUsesItUpAndStaysOpen() {
        castleWithLocks();
        runner.enter("hall", 9f, 2f);
        assertThat(runner.spawned().size).isEqualTo(1);
        int keyEntity = runner.spawned().get(0);

        hero().position.set(10.2f, 2f);
        frames(3);
        assertThat(runner.room().name()).isEqualTo("hall");
        assertThat(runner.busy()).isFalse();
        assertThat(hero().position.x).as("held inside").isLessThan(10f);
        assertThat(log).containsExactly("enter hall", "blocked vault [key:red]");   // told once

        hero().position.set(3.5f, 2f);
        frames(1);
        assertThat(log).endsWith("granted key:red hall/redKey");
        assertThat(gates.keys("key:red")).isEqualTo(1);
        assertThat(world.isAlive(keyEntity)).as("the key's entity is gone").isFalse();
        frames(1);
        assertThat(log.stream().filter(s -> s.startsWith("granted")).count()).as("taken once").isEqualTo(1);

        hero().position.set(10.2f, 2f);
        runner.update(DT);
        assertThat(runner.room().name()).isEqualTo("vault");
        assertThat(gates.keys("key:red")).as("used up").isZero();
        frames(30);
        // back through the open lock, and out again: no key needed now
        hero().position.set(-0.2f, 2f);
        runner.update(DT);
        frames(30);
        assertThat(runner.room().name()).isEqualTo("hall");
        assertThat(runner.spawned().size).as("the taken key is not spawned again").isZero();
        hero().position.set(10.2f, 2f);
        runner.update(DT);
        assertThat(runner.room().name()).isEqualTo("vault");
        assertThat(flags.keys()).contains("taken:hall/redKey");
    }

    @Test
    void aGateInTheNeighboursMapGatesTheEdgeFromThisSide() {
        object("vault", "bars", 0f, 0f, 16f, 160f, "requires", "flag:lever");
        runner.enter("hall", 9f, 2f);
        hero().position.set(10.2f, 2f);
        frames(2);
        assertThat(runner.room().name()).isEqualTo("hall");
        assertThat(log).containsExactly("enter hall", "blocked vault [flag:lever]");
        gates.grant("flag:lever");
        hero().position.set(10.2f, 2f);   // the runner held the hero inside: walk out again
        frames(1);
        assertThat(runner.room().name()).isEqualTo("vault");
    }

    @Test
    void aGatedDoorRefusesAndOpensWithTheAbility() {
        castleWithLocks();
        runner.enter("hall", 7f, 2f);
        assertThat(runner.useDoor()).isFalse();
        assertThat(log).endsWith("blocked crypt [ability:dash]");
        gates.grant("ability:dash");
        assertThat(runner.useDoor()).isTrue();
        frames(60);
        assertThat(runner.room().name()).isEqualTo("crypt");
        assertThat(gates.flags().getBool("ability:dash", false)).as("abilities are kept").isTrue();
    }

    @Test
    void keysThatAreNotUsedUpAndBadNames() {
        object("hall", "lock", 144f, 0f, 16f, 160f, "requires", "key:blue", "consumes", "false");
        gates.grant("key:blue");
        runner.enter("hall", 9f, 2f);
        hero().position.set(10.2f, 2f);
        runner.update(DT);
        assertThat(runner.room().name()).isEqualTo("vault");
        assertThat(gates.keys("key:blue")).isEqualTo(1);

        objects.get("crypt").add(new String[] {"odd", "0", "0", "16", "16", "grants", "red key"});
        assertThatThrownBy(() -> runner.enter("crypt", 1f, 1f)).isInstanceOf(TileMapException.class)
                .hasMessageContaining("room \"crypt\" object odd: \"red key\" is not key:<name>");
    }

    @Test
    void gatesCountKeysAndKeepLocksOpen() {
        Gates g = new Gates(new WorldFlags(null));
        assertThat(g.open("")).isTrue();
        assertThat(g.missing("key:red, ability:dash")).containsExactly("key:red", "ability:dash");
        g.grant("key:red, key:red, ability:dash");
        assertThat(g.keys("key:red")).as("names count once per grant").isEqualTo(1);
        g.grant("key:red");
        assertThat(g.pass("a", "key:red", true)).isTrue();
        assertThat(g.keys("key:red")).isEqualTo(1);
        assertThat(g.pass("a", "key:red", true)).as("open already: free").isTrue();
        assertThat(g.keys("key:red")).isEqualTo(1);
        assertThat(g.pass("b", "key:red,flag:x", true)).isFalse();
        assertThat(g.keys("key:red")).as("a refused lock uses nothing").isEqualTo(1);
        assertThatThrownBy(() -> Gates.names("key:")).isInstanceOf(IllegalArgumentException.class);
    }
}
