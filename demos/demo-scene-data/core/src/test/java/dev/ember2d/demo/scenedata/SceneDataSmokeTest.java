package dev.ember2d.demo.scenedata;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.assets.Assets;
import dev.ember2d.data.ComponentRegistry;
import dev.ember2d.data.EntitySpawned;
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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The demo's real scene file, headless (F-045): it spawns through the manifest, the registry and the prefab. */
class SceneDataSmokeTest {

    static final Path ASSETS = Path.of("assets");

    final Map<String, String> manifest = new HashMap<>();
    final Map<String, String> types = new HashMap<>();
    final DefaultEventBus events = new DefaultEventBus(false);
    final Assets assets;

    SceneDataSmokeTest() {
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

    @Test
    void theSceneSpawnsPrefabAndInlineEntitiesWithTheirData() {
        assertThat(types).containsEntry("scene.main", "scene").containsEntry("marker", "prefab");
        ComponentRegistry registry = new ComponentRegistry();
        new DemoSceneDataComponents().register(registry);
        World world = new World(false);
        List<EntitySpawned> spawned = new ArrayList<>();
        events.onGlobal(EntitySpawned.class, spawned::add);

        IntArray entities = new SceneSpawner(new PrefabLibrary(registry, assets, events), assets)
                .spawn(world, "scene.main");

        assertThat(entities.size).isEqualTo(3);
        int player = world.findByName("Player");
        assertThat(entities.get(0)).isEqualTo(player);
        assertThat(world.hasTag(player, "hero")).isTrue();
        assertThat(world.get(player, Text.class).text).isEqualTo("Player");
        assertThat(world.get(player, Text.class).align.name()).isEqualTo("CENTER");   // from the prefab
        assertThat(world.get(player, Bob.class).amplitude).isEqualTo(0.5f);              // overridden
        assertThat(world.get(player, Bob.class).speed).isEqualTo(2f);                    // from the prefab
        assertThat(world.get(player, Transform.class).position.x).isEqualTo(-6f);

        int coin = world.findByName("Coin");
        assertThat(world.get(coin, Text.class).text).isEqualTo("Coin");
        assertThat(world.get(coin, Bob.class).amplitude).isEqualTo(0.2f);

        int sign = world.findByName("Sign");
        assertThat(world.has(sign, Bob.class)).isFalse();
        assertThat(world.hasTag(sign, "sign")).isTrue();
        assertThat(world.get(sign, Transform.class).position.x).isEqualTo(6f);

        assertThat(spawned).extracting(EntitySpawned::prefab).containsExactly("marker", "marker");
    }
}
