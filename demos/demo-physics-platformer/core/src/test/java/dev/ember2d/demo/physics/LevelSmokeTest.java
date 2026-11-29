package dev.ember2d.demo.physics;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.assets.Assets;
import dev.ember2d.box2d.Box2dSystem;
import dev.ember2d.box2d.RigidBody;
import dev.ember2d.collision.Collision;
import dev.ember2d.collision.CollisionSystem;
import dev.ember2d.collision.TileGrid;
import dev.ember2d.core.Phase;
import dev.ember2d.core.internal.TimeState;
import dev.ember2d.data.ComponentRegistry;
import dev.ember2d.data.PrefabLibrary;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.event.internal.DefaultEventBus;
import dev.ember2d.input.Input;
import dev.ember2d.kit.platformer.PatrollerSystem;
import dev.ember2d.kit.platformer.PlatformerBody;
import dev.ember2d.kit.platformer.PlatformerSystem;
import dev.ember2d.kit.platformer.box2d.Box2dMotor;
import dev.ember2d.kit.platformer.box2d.RopeGrabSystem;
import java.io.UncheckedIOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * Each level, headless (F-036): its objects spawned from their prefabs as the map places them, the tiles as the
 * collision grid, and the real physics, motor and rules stepped. No rendering.
 */
class LevelSmokeTest {

    static final Path ASSETS = Path.of("assets");
    static final float DT = 1f / 60f;

    static {
        com.badlogic.gdx.utils.GdxNativesLoader.load();
    }

    final World world = new World(false);
    final DefaultEventBus events = new DefaultEventBus(false);
    final TimeState time = new TimeState(DT);
    final Vector2 move = new Vector2();
    boolean jump;
    final Map<Integer, Integer> byId = new HashMap<>();
    final Map<String, Integer> byType = new HashMap<>();
    Box2dSystem physics;
    LevelSystem level;
    int hero;
    float mapHeight;

    @AfterEach
    void tearDown() {
        if (physics != null) {
            physics.dispose();
        }
    }

    final Input input = (Input) Proxy.newProxyInstance(Input.class.getClassLoader(), new Class<?>[] {Input.class},
            (proxy, method, args) -> switch (method.getName()) {
                case "hasAction" -> true;
                case "justPressed", "pressed" -> args[0].equals("jump") && jump;
                case "axis2" -> ((Vector2) args[1]).set(move);
                default -> method.getReturnType() == boolean.class ? false
                        : method.getReturnType() == float.class ? 0f : null;
            });

    void load(int number) throws Exception {
        ComponentRegistry registry = new ComponentRegistry();
        new DemoPhysicsPlatformerComponents().register(registry);
        Assets assets = (Assets) Proxy.newProxyInstance(Assets.class.getClassLoader(), new Class<?>[] {Assets.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "get" -> json("prefabs/" + args[0] + ".json");
                    case "contains", "isLoaded" -> Files.exists(ASSETS.resolve("prefabs/" + args[0] + ".json"));
                    case "path" -> "prefabs/" + args[0] + ".json";
                    default -> method.getReturnType() == boolean.class ? false
                            : method.getReturnType() == int.class ? 0 : null;
                });
        PrefabLibrary prefabs = new PrefabLibrary(registry, assets, events);
        Document map = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(ASSETS.resolve("maps/level" + number + ".tmx").toFile());
        Element root = map.getDocumentElement();
        int w = Integer.parseInt(root.getAttribute("width"));
        int h = Integer.parseInt(root.getAttribute("height"));
        mapHeight = h;
        TileGrid grid = grid(map, w, h);
        Collision collision = new Collision(world, events);
        collision.addTileGrid(grid, 0);
        physics = new Box2dSystem(world, events, time, 0f, -20f);
        physics.addTileGrid(grid);
        physics.setPrefabs(prefabs);
        spawn(map, prefabs, h);
        hero = world.findByName("player");
        LevelProps.bounds(world, new Rectangle(0, 0, w, h));
        LevelProps.ropes(world, prefabs);
        LevelProps.water(world, null, 16f);
        Box2dMotor motor = new Box2dMotor(physics);
        world.addSystem(new PropsSystem(world, physics, prefabs, time));
        world.addSystem(new PatrollerSystem(world, collision));
        world.addSystem(new RopeGrabSystem(world, motor, input));
        world.addSystem(new PlatformerSystem(world, motor, input, events));
        world.addSystem(physics);
        world.addSystem(new CollisionSystem(world, collision));
        level = new LevelSystem(world, collision, physics, events);
        world.addSystem(level);
    }

    private static JsonValue json(String path) {
        try {
            return new JsonReader().parse(Files.readString(ASSETS.resolve(path)));
        } catch (java.io.IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static TileGrid grid(Document map, int w, int h) throws Exception {
        Set<Integer> solid = new HashSet<>();
        Set<Integer> oneWay = new HashSet<>();
        NodeList tiles = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(ASSETS.resolve("maps/terrain.tsx").toFile()).getElementsByTagName("tile");
        for (int i = 0; i < tiles.getLength(); i++) {
            Element t = (Element) tiles.item(i);
            Element p = (Element) t.getElementsByTagName("property").item(0);
            (p.getAttribute("name").equals("solid") ? solid : oneWay).add(Integer.parseInt(t.getAttribute("id")) + 1);
        }
        String[] cells = map.getElementsByTagName("data").item(0).getTextContent().trim().split("[,\\s]+");
        TileGrid grid = new TileGrid(w, h, 1f, 1f);
        for (int r = 0; r < h; r++) {
            for (int c = 0; c < w; c++) {
                int gid = Integer.parseInt(cells[r * w + c]);
                if (solid.contains(gid)) {
                    grid.setSolid(c, h - 1 - r, true);
                } else if (oneWay.contains(gid)) {
                    grid.setOneWay(c, h - 1 - r, true);
                }
            }
        }
        return grid;
    }

    /** Objects as the map spawner places them: bottom-centre points, rotation, plain and object properties. */
    private void spawn(Document map, PrefabLibrary prefabs, int h) {
        NodeList list = map.getElementsByTagName("object");
        Map<Integer, Element> refs = new HashMap<>();
        for (int i = 0; i < list.getLength(); i++) {
            Element o = (Element) list.item(i);
            String type = o.getAttribute("type");
            if (type.equals("camera")) {
                continue;
            }
            float x = Float.parseFloat(o.getAttribute("x")) / 16f;
            float y = h - Float.parseFloat(o.getAttribute("y")) / 16f;
            Map<String, Object> overrides = new HashMap<>();
            NodeList props = o.getElementsByTagName("property");
            boolean hasRefs = false;
            for (int k = 0; k < props.getLength(); k++) {
                Element p = (Element) props.item(k);
                String value = p.getAttribute("value");
                switch (p.getAttribute("type")) {
                    case "object" -> hasRefs = true;
                    case "int" -> overrides.put(p.getAttribute("name"), Integer.parseInt(value));
                    case "float" -> overrides.put(p.getAttribute("name"), Float.parseFloat(value));
                    case "bool" -> overrides.put(p.getAttribute("name"), Boolean.parseBoolean(value));
                    default -> overrides.put(p.getAttribute("name"), value);
                }
            }
            int e = prefabs.spawn(world, type, x, y, overrides);
            world.setName(e, o.getAttribute("name"));
            if (!o.getAttribute("rotation").isEmpty()) {
                world.get(e, Transform.class).rotation = -Float.parseFloat(o.getAttribute("rotation"));
            }
            int id = Integer.parseInt(o.getAttribute("id"));
            byId.put(id, e);
            byType.putIfAbsent(type, e);
            if (hasRefs) {
                refs.put(e, o);
            }
        }
        refs.forEach((e, o) -> {
            NodeList props = o.getElementsByTagName("property");
            for (int k = 0; k < props.getLength(); k++) {
                Element p = (Element) props.item(k);
                if (p.getAttribute("type").equals("object")) {
                    int target = byId.get(Integer.parseInt(p.getAttribute("value")));
                    switch (p.getAttribute("name")) {
                        case "RopeAnchor.to" -> world.get(e, RopeAnchor.class).to = world.ref(target);
                        case "Plate.door" -> world.get(e, Plate.class).door = world.ref(target);
                        default -> throw new AssertionError("unexpected object property " + p.getAttribute("name"));
                    }
                }
            }
        });
    }

    void ticks(int n) {
        for (int i = 0; i < n; i++) {
            world.runPhase(Phase.FIXED, time);
            events.flush();
        }
    }

    Vector2 pos(int e) {
        return world.get(e, Transform.class).position;
    }

    /** Every level settles: the hero stands, joints hold, nothing falls out of the map. */
    void settles(int number) throws Exception {
        load(number);
        ticks(240);
        assertThat(world.get(hero, PlatformerBody.class).grounded()).as("hero grounded").isTrue();
        assertThat(level.deaths()).isZero();
        assertThat(physics.jointCount()).isGreaterThan(5);
        IntArray bodies = world.family(RigidBody.class).entities();
        for (int i = 0; i < bodies.size; i++) {
            int e = bodies.get(i);
            if (!world.has(e, Shard.class)) {
                assertThat(pos(e).y).as(world.name(e) + " stays in the map").isGreaterThan(-1f);
            }
        }
    }

    @Test
    void sunsetWoodsSettlesAndTheHeroPushesTheFirstCrate() throws Exception {
        settles(1);
        int crate = byType.get("props/crate");
        float before = pos(crate).x;
        move.set(1f, 0f);
        ticks(150);
        assertThat(pos(crate).x).as("pushed").isGreaterThan(before + 1f);
    }

    @Test
    void floodedMineFloatsTheLightCrates() throws Exception {
        settles(2);
        ticks(240);
        int pool = world.findByName("pool");
        float bottom = pos(pool).y;
        float surface = bottom + world.get(pool, Water.class).height;
        IntArray bodies = world.family(RigidBody.class).entities();
        int floating = 0;
        for (int i = 0; i < bodies.size; i++) {
            int e = bodies.get(i);
            if (world.name(e) != null && world.name(e).startsWith("crate-light")) {
                assertThat(pos(e).y).as(world.name(e) + " floats at the surface").isBetween(surface - 1f, surface + 0.8f);
                floating++;
            }
        }
        assertThat(floating).isEqualTo(3);
    }

    @Test
    void nightStormRollsSpikedBalls() throws Exception {
        settles(3);
        ticks(400);
        int balls = 0;
        IntArray hazards = world.family(Hazard.class, RigidBody.class).entities();
        for (int i = 0; i < hazards.size; i++) {
            balls++;
            assertThat(pos(hazards.get(i)).y).isLessThan(mapHeight);
        }
        assertThat(balls).as("the spawner made balls").isGreaterThan(0);
    }
}
