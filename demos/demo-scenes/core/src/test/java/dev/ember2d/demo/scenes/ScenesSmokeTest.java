package dev.ember2d.demo.scenes;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.app.EngineConfig;
import dev.ember2d.assets.Assets;
import dev.ember2d.data.ComponentRegistry;
import dev.ember2d.data.PrefabLibrary;
import dev.ember2d.data.SceneSpawner;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.event.internal.DefaultEventBus;
import dev.ember2d.render.Text;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The demo's three scene files, headless (F-070): each spawns through the manifest and the registry with one area
 * and one player, every door names a scene file that exists, and no player starts within reach of a door.
 */
class ScenesSmokeTest {

    static final Path ASSETS = Path.of("assets");
    static final List<String> SCENES = List.of("scene.town", "scene.forest", "scene.cave");

    final Map<String, String> manifest = new HashMap<>();
    final Map<String, String> types = new HashMap<>();
    final Assets assets;

    ScenesSmokeTest() {
        for (JsonValue e = json("manifest.json").get("assets").child; e != null; e = e.next) {
            manifest.put(e.getString("id"), e.getString("path"));
            types.put(e.getString("id"), e.getString("type"));
        }
        assets = (Assets) Proxy.newProxyInstance(Assets.class.getClassLoader(), new Class<?>[] {Assets.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "get" -> json(manifest.get((String) args[0]));
                    case "contains", "isLoaded" -> manifest.containsKey((String) args[0]);
                    case "path" -> manifest.getOrDefault((String) args[0], (String) args[0]);
                    case "generation" -> 0;
                    default -> method.getReturnType() == boolean.class ? false : null;
                });
    }

    static JsonValue json(String path) {
        try {
            return new JsonReader().parse(Files.readString(ASSETS.resolve(path)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    World spawn(String sceneId) {
        ComponentRegistry registry = new ComponentRegistry();
        new DemoScenesComponents().register(registry);
        World world = new World(false);
        IntArray entities = new SceneSpawner(new PrefabLibrary(registry, assets, new DefaultEventBus(false)), assets)
                .spawn(world, sceneId);
        assertThat(entities.size).as(sceneId).isGreaterThan(2);
        return world;
    }

    @Test
    void everySceneHasOneAreaOnePlayerAndDoorsToSceneFilesThatExist() {
        for (String id : SCENES) {
            assertThat(types).as(id).containsEntry(id, "scene");
            World world = spawn(id);
            assertThat(world.family(Area.class).size()).as(id).isEqualTo(1);
            IntArray players = new IntArray();
            world.findByTag("player", players);
            assertThat(players.size).as(id).isEqualTo(1);
            Vector2 start = world.get(players.first(), Transform.class).position;
            assertThat(AreaScene.doorAt(world, start)).as(id + ": the player starts at a door").isNull();
            IntArray doors = world.family(Door.class).entities();
            assertThat(doors.size).as(id).isPositive();
            for (int i = 0; i < doors.size; i++) {
                String target = world.get(doors.get(i), Door.class).target;
                assertThat(types).as(id + " door").containsEntry(target, "scene");
                assertThat(world.get(doors.get(i), Text.class).font).isEqualTo("font.pixel");
            }
        }
    }

    @Test
    void doorsAreReachedWhenThePlayerWalksIntoThem() {
        World world = spawn("scene.town");
        int door = world.family(Door.class).entities().first();
        Vector2 at = new Vector2(world.get(door, Transform.class).position);
        assertThat(AreaScene.doorAt(world, at)).isEqualTo("scene.forest");
        assertThat(AreaScene.doorAt(world, at.add(AreaScene.DOOR_REACH + 0.1f, 0f))).isNull();
        Area area = world.get(world.family(Area.class).entities().first(), Area.class);
        assertThat(area.title).isEqualTo("Town");
        assertThat(area.color.r).isGreaterThan(area.color.b);   // "#6B5B3E" from the file
    }

    @Test
    void theGameStartsInTownAndPlayThisSceneCanStartAtAnyFile() {
        EngineConfig config = DemoScenesGame.config(true);
        assertThat(((AreaScene) config.firstScene.get()).sceneId()).isEqualTo("scene.town");
        for (String id : SCENES) {
            assertThat(((AreaScene) config.sceneForFile.apply(id)).sceneId()).isEqualTo(id);
        }
        assertThat(json("input.json").get("contexts").get("gameplay").get("axes").has("move")).isTrue();
    }
}
