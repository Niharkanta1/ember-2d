package dev.ember2d.demo.scenesettings;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.XmlReader;
import dev.ember2d.assets.Assets;
import dev.ember2d.data.ComponentRegistry;
import dev.ember2d.data.PrefabLibrary;
import dev.ember2d.data.SceneSettings;
import dev.ember2d.data.SceneSpawner;
import dev.ember2d.ecs.World;
import dev.ember2d.event.internal.DefaultEventBus;
import dev.ember2d.render.Text;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The demo's real scene file, headless (F-046): its settings name the map and music in the manifest, its entities
 * spawn, and the map's placed objects use prefabs the manifest lists. Drawing and music are checked by running it.
 */
class SceneSettingsSmokeTest {

    static final Path ASSETS = Path.of("assets");

    final Map<String, String> paths = new HashMap<>();
    final Map<String, String> types = new HashMap<>();
    final Map<String, String> groups = new HashMap<>();
    final Assets assets;

    SceneSettingsSmokeTest() {
        for (JsonValue e = json("manifest.json").get("assets").child; e != null; e = e.next) {
            paths.put(e.getString("id"), e.getString("path"));
            types.put(e.getString("id"), e.getString("type"));
            groups.put(e.getString("id"), e.getString("group"));
        }
        assets = (Assets) Proxy.newProxyInstance(Assets.class.getClassLoader(), new Class<?>[] {Assets.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "get" -> json(paths.get((String) args[0]));
                    case "contains", "isLoaded" -> paths.containsKey((String) args[0]);
                    case "path" -> paths.getOrDefault((String) args[0], (String) args[0]);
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

    @Test
    void settingsNameTheMapAndMusicAndTheEntitiesSpawn() {
        ComponentRegistry registry = new ComponentRegistry();
        new DemoSceneSettingsComponents().register(registry);
        SceneSpawner spawner = new SceneSpawner(new PrefabLibrary(registry, assets, new DefaultEventBus(false)), assets);

        SceneSettings settings = spawner.settings("scene.main");
        assertThat(settings.map()).isEqualTo("map.level1");
        assertThat(types.get(settings.map())).isEqualTo("map");
        assertThat(groups.get(settings.map())).isEqualTo(new MainScene().assetGroup());   // assetGroup() matches
        assertThat(settings.cameraBoundsFromMap()).isTrue();
        assertThat(settings.cameraBounds()).isNull();
        assertThat(settings.cameraPosition()).isEqualTo(new Vector2(10, 7));
        assertThat(settings.music()).isEqualTo("music.theme");
        assertThat(types.get(settings.music())).isEqualTo("music");
        assertThat(settings.musicFade()).isEqualTo(1.5f);

        World world = new World(false);
        IntArray entities = spawner.spawn(world, "scene.main");
        assertThat(entities.size).isEqualTo(2);
        int player = world.findByName("Player");
        assertThat(world.get(player, Walker.class).speed).isEqualTo(6f);
        assertThat(world.get(player, Text.class).text).isEqualTo("@");
        assertThat(world.hasTag(player, "player")).isTrue();
    }

    @Test
    void theMapHasParallaxLayersAndPlacesKnownPrefabs() throws IOException {
        XmlReader.Element map = new XmlReader().parse(Files.readString(ASSETS.resolve(paths.get("map.level1"))));
        Rectangle size = new Rectangle(0, 0, map.getIntAttribute("width"), map.getIntAttribute("height"));
        assertThat(size.width).isGreaterThan(20f);   // wider than the 20-unit view, so the camera scrolls
        assertThat(map.getChildByName("imagelayer").getFloatAttribute("parallaxx")).isLessThan(1f);
        int objects = 0;
        for (XmlReader.Element object : map.getChildByName("objectgroup").getChildrenByName("object")) {
            assertThat(types.get(object.getAttribute("type"))).isEqualTo("prefab");
            objects++;
        }
        assertThat(objects).isEqualTo(2);
    }
}
