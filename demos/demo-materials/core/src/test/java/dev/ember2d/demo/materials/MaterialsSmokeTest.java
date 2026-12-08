package dev.ember2d.demo.materials;

import static org.assertj.core.api.Assertions.assertThat;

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
import dev.ember2d.render.MaterialLibrary;
import dev.ember2d.render.Sprite;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * The materials sample, headless (F-059): every material names a shader in the manifest and sets only uniforms its
 * shader declares, the scene's sprites use those materials and the built-ins, and the map's water layer names
 * {@code material.water}. Compiling and drawing are checked by running the demo and the editor's screenshot run.
 */
class MaterialsSmokeTest {

    static final Path ASSETS = Path.of("assets");
    static final Set<String> BUILT_IN = Set.of(MaterialLibrary.WIND, MaterialLibrary.DISSOLVE, MaterialLibrary.SCROLL,
            MaterialLibrary.WATER);
    static final Pattern UNIFORM = Pattern.compile("\\buniform\\s+(?:\\w+\\s+)?\\w+\\s+(\\w+)\\s*;");

    final Map<String, String> paths = new HashMap<>();
    final Map<String, String> types = new HashMap<>();
    final Map<String, String> groups = new HashMap<>();
    final Assets assets;

    MaterialsSmokeTest() {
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

    static Set<String> declared(String shaderPath) throws IOException {
        String source = Files.readString(ASSETS.resolve(shaderPath)).replaceAll("//[^\\n]*", "");
        Set<String> names = new LinkedHashSet<>();
        Matcher m = UNIFORM.matcher(source);
        while (m.find()) {
            names.add(m.group(1));
        }
        return names;
    }

    @Test
    void everyMaterialNamesAShaderThatDeclaresItsUniforms() throws IOException {
        int materials = 0;
        for (Map.Entry<String, String> e : types.entrySet()) {
            if (!e.getValue().equals("material")) {
                continue;
            }
            materials++;
            JsonValue material = json(paths.get(e.getKey()));
            String fragment = material.getString("fragment");
            assertThat(types.get(fragment)).as(e.getKey()).isEqualTo("shader");
            Set<String> declared = declared(paths.get(fragment));
            assertThat(declared).as(fragment).contains("u_texture", "u_flash");
            for (JsonValue u = material.get("uniforms").child; u != null; u = u.next) {
                assertThat(declared).as(e.getKey() + " sets " + u.name).contains(u.name);
            }
            String source = Files.readString(ASSETS.resolve(paths.get(fragment)));
            assertThat(source).as("GLSL ES precision guard").startsWith("#ifdef GL_ES\nprecision mediump float;");
        }
        assertThat(materials).isEqualTo(3);
    }

    @Test
    void sceneSpritesUseTheGameMaterialsAndTheBuiltIns() {
        ComponentRegistry registry = new ComponentRegistry();
        new DemoMaterialsComponents().register(registry);
        SceneSpawner spawner = new SceneSpawner(new PrefabLibrary(registry, assets, new DefaultEventBus(false)), assets);
        SceneSettings settings = spawner.settings("scene.main");
        assertThat(settings.map()).isEqualTo("map.garden");
        assertThat(groups.get(settings.map())).isEqualTo(new MainScene().assetGroup());

        World world = new World(false);
        IntArray entities = spawner.spawn(world, "scene.main");
        assertThat(entities.size).isEqualTo(6);
        Set<String> used = new LinkedHashSet<>();
        for (int i = 0; i < entities.size; i++) {
            Sprite sprite = world.get(entities.get(i), Sprite.class);
            if (sprite == null) {
                continue;
            }
            assertThat(types.get(sprite.regionId)).as(sprite.regionId).isEqualTo("texture");
            assertThat(BUILT_IN.contains(sprite.materialId) || "material".equals(types.get(sprite.materialId)))
                    .as(sprite.materialId).isTrue();
            used.add(sprite.materialId);
        }
        assertThat(used).containsExactlyInAnyOrder("material.glow", "material.outline", "material.stripe",
                MaterialLibrary.DISSOLVE, MaterialLibrary.WIND);
        Sprite gem = world.get(world.findByName(MainScene.GEM), Sprite.class);
        assertThat(gem.params.get("u_progress", 0f)).isEqualTo(0.45f);
    }

    @Test
    void theWaterLayerIsDrawnWithTheWaterMaterial() throws IOException {
        XmlReader.Element map = new XmlReader().parse(Files.readString(ASSETS.resolve(paths.get("map.garden"))));
        XmlReader.Element water = null;
        for (XmlReader.Element layer : map.getChildrenByName("layer")) {
            if (MainScene.WATER_LAYER.equals(layer.getAttribute("name"))) {
                water = layer;
            }
        }
        assertThat(water).isNotNull();
        XmlReader.Element property = water.getChildByName("properties").getChildByName("property");
        assertThat(property.getAttribute("name")).isEqualTo("material");
        assertThat(property.getAttribute("value")).isEqualTo(MaterialLibrary.WATER);
        Map<String, String> properties = new HashMap<>();
        for (XmlReader.Element p : water.getChildByName("properties").getChildrenByName("property")) {
            properties.put(p.getAttribute("name"), p.getAttribute("value"));
        }
        assertThat(properties).containsEntry("renderLayer", MainScene.WATER_LAYER);   // the reflection pass needs it
    }

    @Test
    void theGemDissolvesAwayAndComesBack() {
        assertThat(MainScene.dissolveProgress(0f)).isZero();
        assertThat(MainScene.dissolveProgress(2.5f)).isEqualTo(1f);
        assertThat(MainScene.dissolveProgress(5f)).isZero();
        float previous = -1f;
        for (float s = 0f; s <= 2.5f; s += 0.05f) {
            float p = MainScene.dissolveProgress(s);
            assertThat(p).isBetween(0f, 1f).isGreaterThanOrEqualTo(previous);
            previous = p;
        }
        assertThat(MainScene.dissolveProgress(1.25f)).isBetween(0.4f, 0.6f);
    }
}
