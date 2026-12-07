package dev.ember2d.editor.scene;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.editor.project.GameManifest;
import dev.ember2d.editor.project.ProjectInspector;
import dev.ember2d.editor.sceneview.MapLayers;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Scene settings in the editor (F-046): store round-trip, the manifest reader and the map-layer reader. */
class SceneSettingsEditorTest {

    @TempDir
    Path dir;

    private final EcsSceneDocumentStore store = new EcsSceneDocumentStore();

    @Test
    void settingsRoundTripInTheRuntimeShape() throws IOException {
        SceneSettingsDocument settings = SceneSettingsDocument.NONE
                .withMap("map.level1")
                .withCameraPosition(true, 10f, 6.5f)
                .withZoom(2f)
                .withBounds(SceneSettingsDocument.BoundsMode.MAP, 0f, 0f, 0f, 0f)
                .withMusic("music.theme", 1.5f, false);
        EcsSceneDocument document = EcsSceneDocument.empty().addEntity().withSettings(settings);
        Path file = dir.resolve("main.scene.json");

        store.save(file, document);
        JsonValue root = new JsonReader().parse(Files.readString(file));

        assertThat(root.child.name).isEqualTo("version");
        assertThat(root.child.next.name).isEqualTo("settings");
        JsonValue s = root.get("settings");
        assertThat(s.getString("map")).isEqualTo("map.level1");
        assertThat(s.get("camera").get("position").asFloatArray()).containsExactly(10f, 6.5f);
        assertThat(s.get("camera").getFloat("zoom")).isEqualTo(2f);
        assertThat(s.get("camera").getString("bounds")).isEqualTo("map");
        assertThat(s.get("music").getString("id")).isEqualTo("music.theme");
        assertThat(s.get("music").getFloat("fade")).isEqualTo(1.5f);
        assertThat(s.get("music").getBoolean("loop")).isFalse();
        assertThat(store.load(file)).isEqualTo(document);
    }

    @Test
    void customBoundsAndDefaultsRoundTripAndEmptySettingsAreNotWritten() throws IOException {
        SceneSettingsDocument settings = SceneSettingsDocument.NONE
                .withBounds(SceneSettingsDocument.BoundsMode.CUSTOM, 0f, -2f, 40f, 20f)
                .withMusic("music.theme", 0f, true);
        Path file = dir.resolve("a.scene.json");
        store.save(file, EcsSceneDocument.empty().withSettings(settings));
        JsonValue s = new JsonReader().parse(Files.readString(file)).get("settings");
        assertThat(s.get("camera").get("bounds").asFloatArray()).containsExactly(0f, -2f, 40f, 20f);
        assertThat(s.get("music").has("fade")).isFalse();   // defaults are left out
        assertThat(s.get("music").has("loop")).isFalse();
        assertThat(store.load(file).settings()).isEqualTo(settings);

        Path plain = dir.resolve("b.scene.json");
        store.save(plain, EcsSceneDocument.empty());
        assertThat(new JsonReader().parse(Files.readString(plain)).has("settings")).isFalse();
        assertThat(store.load(plain).settings().isEmpty()).isTrue();
    }

    @Test
    void invalidSettingsAreRejected() throws IOException {
        Path file = dir.resolve("bad.scene.json");
        Files.writeString(file, "{\"version\":1,\"settings\":{\"camera\":{\"tilt\":1}},\"entities\":[]}");
        assertThatThrownBy(() -> store.load(file)).isInstanceOf(IOException.class).hasMessageContaining("tilt");
        Files.writeString(file, "{\"version\":1,\"settings\":{\"camera\":{\"zoom\":0}},\"entities\":[]}");
        assertThatThrownBy(() -> store.load(file)).isInstanceOf(IOException.class).hasMessageContaining("zoom");
        Files.writeString(file, "{\"version\":1,\"settings\":{\"camera\":{\"bounds\":\"all\"}},\"entities\":[]}");
        assertThatThrownBy(() -> store.load(file)).isInstanceOf(IOException.class).hasMessageContaining("bounds");

        assertThatThrownBy(() -> SceneSettingsDocument.NONE
                .withBounds(SceneSettingsDocument.BoundsMode.CUSTOM, 0f, 0f, 0f, 5f))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(SceneSettingsDocument.NONE.withBounds(SceneSettingsDocument.BoundsMode.MAP, 0f, 0f, 0f, 0f)
                .problem()).contains("needs a map");
        assertThat(SceneSettingsDocument.NONE.withMap("  ").map()).isNull();
    }

    @Test
    void manifestListsIdsByTypeWithTheirFirstGroup() throws IOException {
        Path assets = Files.createDirectories(dir.resolve("demos/game/core/assets"));
        Files.writeString(assets.resolve("manifest.json"), """
                { "version": 1, "assets": [
                  {"id": "map.level1", "path": "maps/level1.tmx", "type": "map", "group": "level1"},
                  {"id": "map.town", "path": "maps/town.tmj", "type": "map", "group": ["town", "global"]},
                  {"id": "music.theme", "path": "music/theme.ogg", "type": "music"},
                  {"path": "broken.json"}
                ] }
                """);
        GameManifest manifest = GameManifest.read(new ProjectInspector.GameProject("game", dir.resolve("demos/game")));

        assertThat(manifest.ids("map")).containsExactly("map.level1", "map.town");
        assertThat(manifest.ids("music")).containsExactly("music.theme");
        assertThat(manifest.entry("map.town").group()).isEqualTo("town");
        assertThat(manifest.entry("music.theme").group()).isEqualTo("global");
        assertThat(manifest.assetsDir().resolve(manifest.entry("map.level1").path()))
                .isEqualTo(assets.resolve("maps/level1.tmx"));
        assertThat(manifest.entry("nope")).isNull();
        assertThatThrownBy(() -> GameManifest.read(dir.resolve("missing.json")))
                .isInstanceOf(IOException.class).hasMessageContaining("not found");
    }

    @Test
    void tmxLayersWithGroupsDefaultsAndEffectiveParallax() throws IOException {
        Path tmx = dir.resolve("level.tmx");
        Files.writeString(tmx, """
                <?xml version="1.0" encoding="UTF-8"?>
                <map version="1.10" orientation="orthogonal" width="4" height="4" tilewidth="16" tileheight="16">
                 <tileset firstgid="1" source="tiles.tsx"/>
                 <imagelayer id="1" name="sky" parallaxx="0.2" parallaxy="0.5" offsety="-8"/>
                 <group id="2" name="back" parallaxx="0.5">
                  <layer id="3" name="hills" width="4" height="4" parallaxx="0.8"><data encoding="csv">0</data></layer>
                 </group>
                 <layer id="4" name="ground" width="4" height="4"><data encoding="csv">0</data></layer>
                 <objectgroup id="5" name="entities"/>
                </map>
                """);

        List<MapLayers.Layer> layers = MapLayers.read(tmx);

        assertThat(layers).extracting(MapLayers.Layer::name).containsExactly("sky", "back", "hills", "ground",
                "entities");
        MapLayers.Layer sky = layers.get(0);
        assertThat(sky.kind()).isEqualTo("image");
        assertThat(sky.parallaxX()).isEqualTo(0.2f);
        assertThat(sky.parallaxY()).isEqualTo(0.5f);
        assertThat(sky.offsetY()).isEqualTo(-8f);
        MapLayers.Layer hills = layers.get(2);
        assertThat(hills.depth()).isEqualTo(1);
        assertThat(hills.parallaxX()).isEqualTo(0.8f);
        assertThat(hills.effectiveParallaxX()).isEqualTo(0.4f);
        assertThat(hills.effectiveParallaxY()).isEqualTo(1f);
        MapLayers.Layer ground = layers.get(3);
        assertThat(ground.kind()).isEqualTo("tiles");
        assertThat(ground.parallaxX()).isEqualTo(1f);
        assertThat(ground.offsetX()).isZero();
        assertThat(layers.get(4).kind()).isEqualTo("objects");
    }

    @Test
    void tmjLayersAreReadToo() throws IOException {
        Path tmj = dir.resolve("level.tmj");
        Files.writeString(tmj, """
                { "type": "map", "orientation": "orthogonal", "layers": [
                  { "type": "imagelayer", "name": "sky", "parallaxx": 0.3 },
                  { "type": "group", "name": "fg", "parallaxy": 2, "layers": [
                    { "type": "tilelayer", "name": "leaves", "offsetx": 4 } ] } ] }
                """);

        List<MapLayers.Layer> layers = MapLayers.read(tmj);

        assertThat(layers).extracting(MapLayers.Layer::name).containsExactly("sky", "fg", "leaves");
        assertThat(layers.get(0).parallaxX()).isEqualTo(0.3f);
        assertThat(layers.get(2).offsetX()).isEqualTo(4f);
        assertThat(layers.get(2).effectiveParallaxY()).isEqualTo(2f);
    }
}
