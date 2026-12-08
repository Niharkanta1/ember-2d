package dev.ember2d.editor.lighting;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.editor.scene.EcsSceneDocument;
import dev.ember2d.editor.scene.SceneLightingDocument;
import dev.ember2d.editor.scene.SceneSettingsDocument;
import dev.ember2d.light.Light;
import dev.ember2d.light.LightOccluder;
import dev.ember2d.light.LightType;
import dev.ember2d.light.OccluderShape;
import dev.ember2d.render.Sprite;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The lit Scene View's world, built by the runtime's own spawner (F-060), headless. */
class LightingWorldTest {

    static EcsSceneDocument.EntityDocument entity(String id, String prefab, float x, float y,
            Map<String, String> components) {
        return new EcsSceneDocument.EntityDocument(id, id, List.of(), prefab, x, y, components);
    }

    static final Map<String, Map<String, String>> PREFABS = Map.of("lamp", Map.of(
            "Light", "{ \"radius\": 3, \"color\": \"#ffcc88\" }",
            "Transform", "{ \"rotation\": 45, \"scale\": [2, 3] }",
            "Health", "{ \"max\": 3 }"));

    @Test
    void lightsOccludersAndSpritesAreSpawnedWithRuntimeValues() {
        EcsSceneDocument doc = new EcsSceneDocument(List.of(
                entity("spot", null, 1, 2, Map.of("Light",
                        "{ \"type\": \"SPOT\", \"radius\": 5, \"angle\": 90, \"offset\": [0.5, 0] }")),
                entity("lamp1", "lamp", 4, 4, Map.of("Light", "{ \"intensity\": 2 }")),
                entity("wall", null, 0, 0, Map.of("LightOccluder",
                        "{ \"shape\": \"POLYLINE\", \"points\": [0, 0, 2, 0] }", "Sprite", "{ \"regionId\": \"tex.wall\" }")),
                entity("logic", null, 0, 0, Map.of("Health", "{ \"max\": 3 }"))));

        LightingWorld lw = LightingWorld.build(doc, id -> PREFABS.getOrDefault(id, Map.of()), id -> true);
        World world = lw.world();

        assertThat(lw.problems()).isEmpty();
        assertThat(lw.entities().keySet()).containsExactly("spot", "lamp1", "wall");
        Light spot = world.get(lw.entities().get("spot"), Light.class);
        assertThat(spot.type).isEqualTo(LightType.SPOT);
        assertThat(spot.radius).isEqualTo(5f);
        assertThat(spot.angle).isEqualTo(90f);
        assertThat(spot.offset.x).isEqualTo(0.5f);
        assertThat(world.get(lw.entities().get("spot"), Transform.class).position.y).isEqualTo(2f);

        int lamp = lw.entities().get("lamp1");
        Light lampLight = world.get(lamp, Light.class);
        assertThat(lampLight.radius).isEqualTo(3f);       // from the prefab
        assertThat(lampLight.intensity).isEqualTo(2f);    // the scene's field over it
        assertThat(lampLight.color.g).isEqualTo(0xcc / 255f);
        assertThat(world.get(lamp, Transform.class).rotation).isEqualTo(45f);
        assertThat(world.get(lamp, Transform.class).scale.y).isEqualTo(3f);

        int wall = lw.entities().get("wall");
        assertThat(world.get(wall, LightOccluder.class).shape).isEqualTo(OccluderShape.POLYLINE);
        assertThat(world.get(wall, LightOccluder.class).points).containsExactly(0f, 0f, 2f, 0f);
        assertThat(world.get(wall, Sprite.class).regionId).isEqualTo("tex.wall");
        assertThat(lw.lighting()).isNull();
    }

    @Test
    void aBadEntityIsLeftOutAndTheOthersStay() {
        EcsSceneDocument doc = new EcsSceneDocument(List.of(
                entity("good", null, 0, 0, Map.of("Light", "{ \"radius\": 2 }")),
                entity("bad", null, 0, 0, Map.of("Light", "{ \"radius\": \"big\" }"))));

        LightingWorld lw = LightingWorld.build(doc, id -> Map.of(), id -> true);

        assertThat(lw.entities().keySet()).containsExactly("good");
        assertThat(lw.problems()).singleElement().asString().contains("\"bad\"").contains("left out");
    }

    @Test
    void theLightingBlockIsReadByTheRuntimeAndABadOneIsReported() {
        SceneLightingDocument block = SceneLightingDocument.EMPTY.withAmbient("#202030ff").withBands(2)
                .withNormalMapPair("tex.a", "tex.a_n");
        EcsSceneDocument doc = new EcsSceneDocument(List.of(), settingsWith(block));
        LightingWorld lw = LightingWorld.build(doc, id -> Map.of(), id -> true);
        assertThat(lw.lighting().bands()).isEqualTo(2);
        assertThat(lw.lighting().normalMapPairs()).containsEntry("tex.a", "tex.a_n");

        LightingWorld unlisted = LightingWorld.build(doc, id -> Map.of(), id -> !id.equals("tex.a_n"));
        assertThat(unlisted.lighting()).isNull();
        assertThat(unlisted.problems()).anySatisfy(p -> assertThat(p).contains("tex.a_n"));

        LightingWorld bad = LightingWorld.build(new EcsSceneDocument(List.of(),
                settingsWith(SceneLightingDocument.EMPTY.withMode("ADD"))), id -> Map.of(), id -> true);
        assertThat(bad.lighting()).isNull();
        assertThat(bad.problems()).anySatisfy(p -> assertThat(p).startsWith("Lighting block:").contains("mode"));
    }

    static SceneSettingsDocument settingsWith(SceneLightingDocument block) {
        return new EcsSceneDocument(List.of()).settings().withLighting(block);
    }
}
