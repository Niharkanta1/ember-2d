package dev.ember2d.editor.lighting;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Rectangle;
import dev.ember2d.editor.scene.EcsSceneDocument;
import dev.ember2d.editor.scene.EcsSceneDocumentStore;
import dev.ember2d.light.LightOccluder;
import dev.ember2d.light.LightingSettings;
import dev.ember2d.light.LightingStats;
import dev.ember2d.light.OccluderShape;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The Lighting panel's checks (F-060), one rule at a time, on worlds the runtime spawned. */
class LightingValidationTest {

    static final Rectangle MAP = new Rectangle(0, 0, 20, 12);
    static final List<String> LAYERS = List.of("world", "lighting");

    static LightingWorld world(EcsSceneDocument.EntityDocument... entities) {
        return LightingWorld.build(new EcsSceneDocument(List.of(entities)), id -> Map.of(), id -> true);
    }

    static EcsSceneDocument.EntityDocument e(String name, float x, float y, String component, String json) {
        return new EcsSceneDocument.EntityDocument(name, name, List.of(), null, x, y, Map.of(component, json));
    }

    static List<String> check(LightingWorld world, LightingSettings settings, Set<String> noNormals,
            List<String> layers, LightingStats stats, int tileOccluders) {
        Map<String, String> names = new HashMap<>();
        world.entities().keySet().forEach(id -> names.put(id, id));
        return LightingValidation.check(world, names, MAP, tileOccluders, settings, noNormals, layers, stats).stream()
                .map(LightingProblem::message).toList();
    }

    static List<String> check(LightingWorld world) {
        return check(world, new LightingSettings(), Set.of(), LAYERS, null, 0);
    }

    static final EcsSceneDocument.EntityDocument WALL = e("Wall", 5, 5, "LightOccluder", "{}");

    @Test
    void aGoodSceneHasNoFindings() {
        assertThat(check(world(e("Lamp", 4, 4, "Light", "{}"), WALL))).isEmpty();
    }

    @Test
    void lightsOutsideTheMapAreFound() {
        assertThat(check(world(e("Lamp 3", 40, 4, "Light", "{ \"radius\": 4 }"), WALL)))
                .containsExactly("Light 'Lamp 3' is outside the map");
        assertThat(check(world(e("Edge", 23, 4, "Light", "{ \"radius\": 4 }"), WALL))).isEmpty();   // reaches in
        assertThat(check(world(e("Offset", 30, 4, "Light", "{ \"radius\": 2, \"offset\": [-15, 0] }"), WALL)))
                .isEmpty();
    }

    @Test
    void shadowCastingLightsWithoutOccludersOnTheirLayersAreFound() {
        assertThat(check(world(e("Lamp", 4, 4, "Light", "{}"))))
                .containsExactly("Light 'Lamp' casts no shadows: no occluder on its layers (shadowLayers 1)");
        assertThat(check(world(e("Lamp", 4, 4, "Light", "{ \"castShadows\": false }")))).isEmpty();
        assertThat(check(world(e("Lamp", 4, 4, "Light", "{ \"shadowLayers\": 2 }"), WALL))).hasSize(1);
        assertThat(check(world(e("Lamp", 4, 4, "Light", "{}")), new LightingSettings(), Set.of(), LAYERS, null, 1))
                .isEmpty();   // the map's occluder tile shapes count
    }

    @Test
    void badLightValuesAreFound() {
        assertThat(check(world(e("Spot", 4, 4, "Light",
                "{ \"type\": \"SPOT\", \"innerAngle\": 40, \"outerAngle\": 30, \"intensity\": 5 }"), WALL)))
                .containsExactly("Light 'Spot' intensity 5.0 is outside 0..4",
                        "Light 'Spot' inner angle 40.0 is wider than the outer angle 30.0");
        assertThat(check(world(e("Dark", 4, 4, "Light", "{ \"radius\": 0 }"), WALL)))
                .containsExactly("Light 'Dark' radius 0.0 is 0 or less: it lights nothing");
    }

    @Test
    void occludersTheRuntimeSkipsAreFound() {
        LightOccluder o = new LightOccluder();
        o.shape = OccluderShape.POLYGON;
        o.points = new float[] {0, 0, 1, 0};
        assertThat(LightingValidation.occluderProblem(o)).contains("at least 3 points");
        o.shape = OccluderShape.POLYLINE;
        assertThat(LightingValidation.occluderProblem(o)).isNull();
        o.points = null;
        assertThat(LightingValidation.occluderProblem(o)).contains("at least 2 points");
        o.shape = OccluderShape.BOX;
        o.box.width = 0f;
        assertThat(LightingValidation.occluderProblem(o)).contains("no size");
        o.shape = OccluderShape.CIRCLE;
        o.radius = -1f;
        assertThat(LightingValidation.occluderProblem(o)).contains("radius -1.0");

        assertThat(check(world(e("Line", 4, 4, "LightOccluder", "{ \"shape\": \"POLYLINE\", \"points\": [0, 0] }"))))
                .containsExactly("Occluder 'Line': a POLYLINE occluder needs at least 2 points; the runtime skips it");
    }

    @Test
    void sceneWideFindings() {
        LightingWorld w = world(e("Lamp", 4, 4, "Light", "{}"), WALL);
        LightingSettings settings = new LightingSettings();
        settings.normalMaps = true;
        settings.compositeLayer = "light";
        LightingStats stats = new LightingStats();
        stats.overBudget = 2;
        stats.shadowsOverBudget = 1;
        assertThat(check(w, settings, Set.of("tex.b", "tex.a"), LAYERS, stats, 0)).containsExactly(
                "Normal maps are on, but these textures have none (they light flat): tex.a, tex.b",
                "2 light(s) over the budget of 256 (LightingSettings.maxLights) were not drawn",
                "1 light(s) over the budget of 32 shadowed lights (LightingSettings.maxShadowedLights) were drawn "
                        + "without shadows",
                "The composite layer \"light\" is not among the preview layers [world, lighting]; the preview adds "
                        + "it last, so every layer is lit. Set the layers in the Lighting panel to the game's "
                        + "Renderer.setLayers order");
        settings.normalMaps = false;
        assertThat(check(w, settings, Set.of("tex.a"), List.of("world", "light"), new LightingStats(), 0)).isEmpty();
    }

    @Test
    void demoLightingHasNoFindings() throws IOException {
        Path root = Path.of("").toAbsolutePath();
        while (!Files.exists(root.resolve("settings.gradle"))) {
            root = root.getParent();
        }
        EcsSceneDocument doc = new EcsSceneDocumentStore().load(
                root.resolve("demos/demo-lighting/core/assets/scenes/main.scene.json"));
        LightingWorld w = LightingWorld.build(doc, id -> Map.of(), id -> true);
        assertThat(w.problems()).isEmpty();
        assertThat(w.lighting()).isNotNull();
        LightingSettings settings = dev.ember2d.light.SceneLighting.settings(w.lighting());
        assertThat(check(w, settings, Set.of(), List.of("world", "lighting", "overlay"), new LightingStats(), 0))
                .isEmpty();
    }

    /** Spec "Performance": 500 entities, 100 of them lights, rebuilt and checked; logged, not asserted. */
    @Test
    void aLargeSceneBuildsAndChecksQuickly() {
        List<EcsSceneDocument.EntityDocument> entities = new ArrayList<>();
        for (int i = 0; i < 500; i++) {
            String id = "e" + i;
            Map<String, String> components = i % 5 == 0 ? Map.of("Light", "{ \"radius\": 3 }")
                    : Map.of("LightOccluder", "{}", "Sprite", "{ \"regionId\": \"tex.a\" }");
            entities.add(new EcsSceneDocument.EntityDocument(id, id, List.of(), null, i % 20, i / 50, components));
        }
        EcsSceneDocument doc = new EcsSceneDocument(entities);
        long start = System.nanoTime();
        LightingWorld w = LightingWorld.build(doc, id -> Map.of(), id -> true);
        List<String> findings = check(w);
        long ms = (System.nanoTime() - start) / 1_000_000L;
        System.out.println("LightingValidationTest: 500 entities (100 lights) built and checked in " + ms + " ms");
        assertThat(w.entities()).hasSize(500);
        assertThat(findings).isEmpty();
    }

    @Test
    void circlesTouchRectangles() {
        assertThat(LightingValidation.touches(MAP, -1f, -1f, 1.5f)).isTrue();
        assertThat(LightingValidation.touches(MAP, -2f, -2f, 2f)).isFalse();
        assertThat(LightingValidation.touches(MAP, 10f, 6f, 0.1f)).isTrue();
    }
}
