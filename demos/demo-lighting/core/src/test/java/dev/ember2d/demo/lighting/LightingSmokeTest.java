package dev.ember2d.demo.lighting;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.XmlReader;
import dev.ember2d.assets.Assets;
import dev.ember2d.data.ComponentRegistry;
import dev.ember2d.data.PrefabLibrary;
import dev.ember2d.data.SceneLightingData;
import dev.ember2d.data.SceneSettings;
import dev.ember2d.data.SceneSpawner;
import dev.ember2d.ecs.World;
import dev.ember2d.event.internal.DefaultEventBus;
import dev.ember2d.light.Light;
import dev.ember2d.light.LightOccluder;
import dev.ember2d.light.LightType;
import dev.ember2d.light.LightingSettings;
import dev.ember2d.light.OccluderShape;
import dev.ember2d.light.SceneLighting;
import dev.ember2d.render.Sprite;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The lighting sample, headless (F-060): the scene file places point lights, a spotlight and box, circle and polyline
 * occluders; its {@code lighting} block is read in full and names normal maps the manifest has, each the size of its
 * picture; the tileset names its normal map. Drawing is checked by running the demo and the editor's screenshot run.
 */
class LightingSmokeTest {

    static final Path ASSETS = Path.of("assets");

    final Map<String, String> paths = new HashMap<>();
    final Map<String, String> types = new HashMap<>();
    final Map<String, String> groups = new HashMap<>();
    final Assets assets;

    LightingSmokeTest() {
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

    /** Width and height from a PNG's header. */
    static int[] pngSize(String path) throws IOException {
        try (InputStream in = Files.newInputStream(ASSETS.resolve(path))) {
            DataInputStream data = new DataInputStream(in);
            data.skipNBytes(16);
            return new int[] {data.readInt(), data.readInt()};
        }
    }

    SceneSpawner spawner() {
        ComponentRegistry registry = new ComponentRegistry();
        new DemoLightingComponents().register(registry);
        return new SceneSpawner(new PrefabLibrary(registry, assets, new DefaultEventBus(false)), assets);
    }

    @Test
    void theSceneHasPointLightsASpotlightAndThreeKindsOfOccluder() {
        SceneSpawner spawner = spawner();
        SceneSettings settings = spawner.settings(MainScene.SCENE);
        assertThat(settings.map()).isEqualTo("map.cellar");
        assertThat(groups.get(settings.map())).isEqualTo(new MainScene().assetGroup());

        World world = new World(false);
        IntArray entities = spawner.spawn(world, MainScene.SCENE);
        List<LightType> lights = new ArrayList<>();
        List<OccluderShape> shapes = new ArrayList<>();
        for (int i = 0; i < entities.size; i++) {
            int e = entities.get(i);
            Light light = world.get(e, Light.class);
            if (light != null) {
                lights.add(light.type);
            }
            LightOccluder occluder = world.get(e, LightOccluder.class);
            if (occluder != null) {
                shapes.add(occluder.shape);
            }
            Sprite sprite = world.get(e, Sprite.class);
            if (sprite != null) {
                assertThat(types.get(sprite.regionId)).as(sprite.regionId).isEqualTo("texture");
            }
        }
        assertThat(lights).containsExactlyInAnyOrder(LightType.POINT, LightType.POINT, LightType.POINT,
                LightType.SPOT);
        assertThat(shapes).containsExactlyInAnyOrder(OccluderShape.BOX, OccluderShape.CIRCLE, OccluderShape.POLYLINE);
        Light spot = world.get(world.findByName(MainScene.SPOTLIGHT), Light.class);
        assertThat(spot.type).isEqualTo(LightType.SPOT);
        assertThat(spot.innerAngle).isLessThan(spot.outerAngle);
    }

    @Test
    void theLightingBlockIsReadAndNamesNormalMapsTheSizeOfTheirPictures() throws IOException {
        SceneLightingData block = spawner().settings(MainScene.SCENE).lighting();
        assertThat(block).isNotNull();
        assertThat(block.normalMaps()).isTrue();
        assertThat(block.sunEnabled()).isFalse();
        assertThat(block.compositeLayer()).isEqualTo("lighting");
        LightingSettings settings = SceneLighting.settings(block);
        assertThat(settings.normalMaps).isTrue();
        assertThat(settings.compositeLayer).isEqualTo("lighting");

        Map<String, String> pairs = block.normalMapPairs();
        assertThat(pairs).containsEntry("tex.crate", "tex.crate_n").containsEntry("tex.barrel", "tex.barrel_n");
        for (Map.Entry<String, String> pair : pairs.entrySet()) {
            assertThat(types.get(pair.getKey())).isEqualTo("texture");
            assertThat(types.get(pair.getValue())).isEqualTo("texture");
            assertThat(pngSize(paths.get(pair.getValue()))).as(pair.getValue())
                    .containsExactly(pngSize(paths.get(pair.getKey())));
        }
    }

    @Test
    void theTilesetNamesItsNormalMap() throws IOException {
        XmlReader.Element map = new XmlReader().parse(Files.readString(ASSETS.resolve(paths.get("map.cellar"))));
        XmlReader.Element tileset = map.getChildByName("tileset");
        String normalMap = null;
        for (XmlReader.Element p : tileset.getChildByName("properties").getChildrenByName("property")) {
            if ("normalMap".equals(p.getAttribute("name"))) {
                normalMap = p.getAttribute("value");
            }
        }
        assertThat(normalMap).isEqualTo("tex.tiles_n");
        assertThat(types.get(normalMap)).isEqualTo("texture");
        String image = Path.of(paths.get("map.cellar")).resolveSibling(
                tileset.getChildByName("image").getAttribute("source")).toString().replace('\\', '/');
        assertThat(pngSize(paths.get(normalMap))).containsExactly(pngSize(image));
    }

    @Test
    void theSpotlightSweepsAroundItsSavedAngle() {
        assertThat(MainScene.sweep(25f, 0f)).isEqualTo(25f);
        assertThat(MainScene.sweep(25f, 1.5f)).isCloseTo(40f, org.assertj.core.data.Offset.offset(0.01f));
        assertThat(MainScene.sweep(25f, 4.5f)).isCloseTo(10f, org.assertj.core.data.Offset.offset(0.01f));
        for (float s = 0f; s < 12f; s += 0.1f) {
            assertThat(MainScene.sweep(25f, s)).isBetween(10f - 1e-3f, 40f + 1e-3f);
        }
    }
}
