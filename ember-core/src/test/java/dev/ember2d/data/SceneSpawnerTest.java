package dev.ember2d.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonWriter;
import dev.ember2d.data.PrefabLibraryTest.FakeAssets;
import dev.ember2d.data.TestComponents.Coin;
import dev.ember2d.data.TestComponents.Health;
import dev.ember2d.data.TestComponents.Mover;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.event.internal.DefaultEventBus;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Scene data files spawned through the registry and prefab library (F-045). */
class SceneSpawnerTest {

    private final ComponentRegistry registry = new ComponentRegistry();
    private final FakeAssets assets = new FakeAssets();
    private final DefaultEventBus events = new DefaultEventBus(false);
    private final PrefabLibrary prefabs = new PrefabLibrary(registry, assets, events);
    private final SceneSpawner spawner = new SceneSpawner(prefabs, assets);
    private final World world = new World(false);
    private final List<EntitySpawned> spawned = new ArrayList<>();

    SceneSpawnerTest() {
        new TestComponents.Setup().register(registry);
        events.onGlobal(EntitySpawned.class, spawned::add);
        assets.put("hero", """
                { "version": 1, "components": { "Health": { "max": 3 }, "Mover": { "speed": 2 } } }
                """);
    }

    @Test
    void spawnsInlineEntityWithTransformNameAndTags() {
        assets.put("scene.main", """
                { "version": 1, "entities": [
                  { "id": "a", "name": "Coin", "tags": ["pickup", "gold"], "position": [4, 5],
                    "components": { "Coin": { "value": 10 } } } ] }
                """);

        IntArray entities = spawner.spawn(world, "scene.main");

        assertThat(entities.size).isEqualTo(1);
        int coin = entities.first();
        assertThat(world.get(coin, Coin.class).value).isEqualTo(10);
        assertThat(world.get(coin, Transform.class).position.x).isEqualTo(4f);
        assertThat(world.get(coin, Transform.class).position.y).isEqualTo(5f);
        assertThat(world.name(coin)).isEqualTo("Coin");
        assertThat(world.hasTag(coin, "pickup")).isTrue();
        assertThat(world.hasTag(coin, "gold")).isTrue();
        assertThat(spawned).isEmpty();
    }

    @Test
    void prefabEntityTakesOverridesAndAddedComponents() {
        assets.put("scene.main", """
                { "version": 1, "entities": [
                  { "id": "p", "name": "Player", "prefab": "hero", "position": { "x": 2, "y": 3 },
                    "components": { "Health": { "max": 5 }, "Coin": { "value": 1 } } } ] }
                """);

        int player = spawner.spawn(world, "scene.main").first();

        assertThat(world.get(player, Health.class).max).isEqualTo(5);
        assertThat(world.get(player, Mover.class).speed).isEqualTo(2f);
        assertThat(world.get(player, Coin.class).value).isEqualTo(1);
        assertThat(world.get(player, Transform.class).position.x).isEqualTo(2f);
        assertThat(world.get(player, Transform.class).previous.y).isEqualTo(3f);
        assertThat(spawned).containsExactly(new EntitySpawned(player, "hero"));
    }

    @Test
    void positionDefaultsToOriginAndEntitiesKeepFileOrder() {
        assets.put("scene.main", """
                { "version": 1, "entities": [
                  { "id": "1", "name": "First" },
                  { "id": "2", "name": "Second", "prefab": "hero" },
                  { "id": "3", "name": "Third", "components": {} } ] }
                """);

        IntArray entities = spawner.spawn(world, "scene.main");

        assertThat(entities.size).isEqualTo(3);
        assertThat(world.name(entities.get(0))).isEqualTo("First");
        assertThat(world.name(entities.get(1))).isEqualTo("Second");
        assertThat(world.name(entities.get(2))).isEqualTo("Third");
        assertThat(world.get(entities.get(0), Transform.class).position.isZero()).isTrue();
        assertThat(world.get(entities.get(1), Transform.class).position.isZero()).isTrue();
    }

    @Test
    void reportsEveryProblemTogetherAndSpawnsNothing() {
        assets.put("broken", """
                { "version": 1, "components": { "Nope": {} } }
                """);
        assets.put("scene.bad", """
                { "version": 1, "extra": true, "entities": [
                  { "name": "NoId", "colour": "red" },
                  { "id": "dup", "name": "A", "components": { "Ghost": {}, "Health": { "max": "lots", "min": 1 } } },
                  { "id": "dup", "name": "B", "prefab": "missing", "position": [1], "tags": "x" },
                  { "id": "t", "name": "C", "components": { "Transform": {}, "Coin": 3 } },
                  { "id": "pb", "name": "D", "prefab": "broken" } ] }
                """);

        SceneDataException e = catchThrowableOfType(SceneDataException.class,
                () -> spawner.spawn(world, "scene.bad"));

        assertThat(e.problems()).anySatisfy(p -> assertThat(p).contains("unknown field \"extra\""));
        assertThat(e.problems()).anySatisfy(p -> assertThat(p).contains("\"NoId\"").contains("\"id\" is required"));
        assertThat(e.problems()).anySatisfy(p -> assertThat(p).contains("unknown field \"colour\""));
        assertThat(e.problems()).anySatisfy(p -> assertThat(p).contains("\"A\"").contains("unknown component \"Ghost\""));
        assertThat(e.problems()).anySatisfy(p -> assertThat(p).contains("Health.max"));
        assertThat(e.problems()).anySatisfy(p -> assertThat(p).contains("unknown field \"min\""));
        assertThat(e.problems()).anySatisfy(p -> assertThat(p).contains("duplicate id \"dup\""));
        assertThat(e.problems()).anySatisfy(p -> assertThat(p).contains("unknown prefab \"missing\""));
        assertThat(e.problems()).anySatisfy(p -> assertThat(p).contains("\"position\" must be"));
        assertThat(e.problems()).anySatisfy(p -> assertThat(p).contains("\"tags\" must be"));
        assertThat(e.problems()).anySatisfy(p -> assertThat(p).contains("Transform cannot be listed"));
        assertThat(e.problems()).anySatisfy(p -> assertThat(p).contains("Coin: must be an object"));
        assertThat(e.problems()).anySatisfy(p -> assertThat(p).contains("prefab \"broken\"")
                .contains("unknown component \"Nope\""));
        assertThat(world.entityCount()).isZero();
        assertThat(spawned).isEmpty();
    }

    @Test
    void rejectsMissingOrUnsupportedVersionAndMissingEntities() {
        assets.put("scene.none", "{ \"entities\": [] }");
        assets.put("scene.future", "{ \"version\": 2, \"entities\": [] }");
        assets.put("scene.empty", "{ \"version\": 1 }");

        assertThat(catchThrowableOfType(SceneDataException.class, () -> spawner.spawn(world, "scene.none"))
                .problems()).anySatisfy(p -> assertThat(p).contains("\"version\" is required"));
        assertThat(catchThrowableOfType(SceneDataException.class, () -> spawner.spawn(world, "scene.future"))
                .problems()).anySatisfy(p -> assertThat(p).contains("unsupported version 2"));
        assertThat(catchThrowableOfType(SceneDataException.class, () -> spawner.spawn(world, "scene.empty"))
                .problems()).anySatisfy(p -> assertThat(p).contains("\"entities\" is required"));
    }

    @Test
    void unknownSceneIsAnArgumentError() {
        assertThatThrownBy(() -> spawner.spawn(world, "scene.nope"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("scene.nope");
    }

    @Test
    void loadedAssetIsNotModified() {
        assets.put("scene.main", """
                { "version": 1, "entities": [
                  { "id": "p", "prefab": "hero", "components": { "Health": { "max": 9 } } } ] }
                """);
        String before = assets.get("scene.main", com.badlogic.gdx.utils.JsonValue.class)
                .toJson(JsonWriter.OutputType.json);

        spawner.spawn(world, "scene.main");
        spawner.spawn(world, "scene.main");

        assertThat(assets.get("scene.main", com.badlogic.gdx.utils.JsonValue.class)
                .toJson(JsonWriter.OutputType.json)).isEqualTo(before);
        assertThat(spawned).hasSize(2);
    }

    // ---- settings (F-046) ----

    @Test
    void settingsAreReadWithDefaultsAndSpawnNothing() {
        assets.put("map.level", "{}");
        assets.put("music.theme", "{}");
        assets.put("scene.full", """
                { "version": 1,
                  "settings": { "map": "map.level",
                                "camera": { "position": { "x": 10, "y": 6 }, "zoom": 2, "bounds": "map" },
                                "music": { "id": "music.theme", "fade": 1.5, "loop": false } },
                  "entities": [ { "id": "a", "name": "A" } ] }
                """);
        assets.put("scene.rect", """
                { "version": 1, "settings": { "camera": { "position": [1, 2], "bounds": [0, 0, 40, 20] },
                                              "music": { "id": "music.theme" } },
                  "entities": [] }
                """);
        assets.put("scene.plain", "{ \"version\": 1, \"entities\": [] }");

        SceneSettings full = spawner.settings("scene.full");
        assertThat(full.map()).isEqualTo("map.level");
        assertThat(full.cameraPosition()).isEqualTo(new com.badlogic.gdx.math.Vector2(10, 6));
        assertThat(full.cameraZoom()).isEqualTo(2f);
        assertThat(full.cameraBoundsFromMap()).isTrue();
        assertThat(full.cameraBounds()).isNull();
        assertThat(full.music()).isEqualTo("music.theme");
        assertThat(full.musicFade()).isEqualTo(1.5f);
        assertThat(full.musicLoop()).isFalse();
        assertThat(world.entityCount()).isZero();

        SceneSettings rect = spawner.settings("scene.rect");
        assertThat(rect.map()).isNull();
        assertThat(rect.cameraZoom()).isNull();
        assertThat(rect.cameraBoundsFromMap()).isFalse();
        assertThat(rect.cameraBounds()).isEqualTo(new com.badlogic.gdx.math.Rectangle(0, 0, 40, 20));
        assertThat(rect.musicFade()).isZero();
        assertThat(rect.musicLoop()).isTrue();

        SceneSettings plain = spawner.settings("scene.plain");
        assertThat(plain.map()).isNull();
        assertThat(plain.cameraPosition()).isNull();
        assertThat(plain.music()).isNull();
        assertThat(plain.lighting()).isNull();
        assertThat(full.lighting()).isNull();
    }

    @Test
    void settingsProblemsAreReportedWithEntityProblems() {
        assets.put("scene.bad", """
                { "version": 1,
                  "settings": { "map": "map.gone", "extra": 1,
                                "camera": { "position": [1], "zoom": 0, "bounds": [0, 0, -1, 5], "tilt": 3 },
                                "music": { "fade": -1, "loop": "yes" } },
                  "entities": [ { "name": "NoId" } ] }
                """);
        assets.put("scene.mapless", """
                { "version": 1, "settings": { "camera": { "bounds": "map" }, "music": { "id": "music.gone" } },
                  "entities": [] }
                """);

        SceneDataException e = catchThrowableOfType(SceneDataException.class, () -> spawner.spawn(world, "scene.bad"));
        assertThat(e.problems()).anySatisfy(p -> assertThat(p).contains("settings.map").contains("unknown map"));
        assertThat(e.problems()).anySatisfy(p -> assertThat(p).contains("settings").contains("\"extra\""));
        assertThat(e.problems()).anySatisfy(p -> assertThat(p).contains("camera.position"));
        assertThat(e.problems()).anySatisfy(p -> assertThat(p).contains("camera.zoom"));
        assertThat(e.problems()).anySatisfy(p -> assertThat(p).contains("camera.bounds").contains("width and height"));
        assertThat(e.problems()).anySatisfy(p -> assertThat(p).contains("camera").contains("\"tilt\""));
        assertThat(e.problems()).anySatisfy(p -> assertThat(p).contains("music.id").contains("required"));
        assertThat(e.problems()).anySatisfy(p -> assertThat(p).contains("music.fade"));
        assertThat(e.problems()).anySatisfy(p -> assertThat(p).contains("music.loop"));
        assertThat(e.problems()).anySatisfy(p -> assertThat(p).contains("\"id\" is required"));
        assertThat(world.entityCount()).isZero();

        SceneDataException mapless = catchThrowableOfType(SceneDataException.class,
                () -> spawner.settings("scene.mapless"));
        assertThat(mapless.problems()).anySatisfy(p -> assertThat(p).contains("\"map\" needs settings.map"));
        assertThat(mapless.problems()).anySatisfy(p -> assertThat(p).contains("unknown music \"music.gone\""));
    }

    // ---- lighting block (F-060) ----

    @Test
    void lightingBlockIsReadInFileOrder() {
        assets.put("tex.bricks", "{}");
        assets.put("tex.bricks_n", "{}");
        assets.put("tex.stone", "{}");
        assets.put("tex.stone_n", "{}");
        assets.put("scene.lit", """
                { "version": 1, "settings": { "lighting": {
                    "ambient": "#4a4670ff", "ambientIntensity": 0.8, "normalMaps": true, "bands": 3,
                    "mode": "MULTIPLY", "lightmapScale": 0.25, "compositeLayer": "lighting",
                    "sun": { "enabled": true, "color": "#fff2d9", "intensity": 0.5, "angle": 225, "castShadows": false,
                             "shadowLength": 2, "sourceSpread": 0.2, "shadowLayers": 3, "elevation": 0.4 },
                    "normalMapPairs": { "tex.stone": "tex.stone_n", "tex.bricks": "tex.bricks_n" } } },
                  "entities": [] }
                """);

        SceneLightingData l = spawner.settings("scene.lit").lighting();

        assertThat(l.ambient()).isEqualTo(com.badlogic.gdx.graphics.Color.valueOf("4a4670ff"));
        assertThat(l.ambientIntensity()).isEqualTo(0.8f);
        assertThat(l.normalMaps()).isTrue();
        assertThat(l.bands()).isEqualTo(3);
        assertThat(l.mode()).isEqualTo("MULTIPLY");
        assertThat(l.lightmapScale()).isEqualTo(0.25f);
        assertThat(l.compositeLayer()).isEqualTo("lighting");
        assertThat(l.sunEnabled()).isTrue();
        assertThat(l.sunColor()).isEqualTo(com.badlogic.gdx.graphics.Color.valueOf("fff2d9ff"));
        assertThat(l.sunCastShadows()).isFalse();
        assertThat(l.sunShadowLayers()).isEqualTo(3);
        assertThat(l.sunElevation()).isEqualTo(0.4f);
        assertThat(l.normalMapPairs()).containsExactly(java.util.Map.entry("tex.stone", "tex.stone_n"),
                java.util.Map.entry("tex.bricks", "tex.bricks_n"));
    }

    @Test
    void lightingBlockProblemsAreReported() {
        assets.put("tex.bricks", "{}");
        assets.put("scene.badlit", """
                { "version": 1, "settings": { "lighting": {
                    "ambient": "dark", "ambientIntensity": 9, "bands": 1.5, "mode": "ADD", "lightmapScale": 0.3,
                    "compositeLayer": "", "glow": true, "sun": { "angle": "up", "moon": 1 },
                    "normalMapPairs": { "tex.bricks": "tex.missing", "tex.gone": "tex.bricks" } } },
                  "entities": [] }
                """);

        SceneDataException e = catchThrowableOfType(SceneDataException.class, () -> spawner.settings("scene.badlit"));

        assertThat(e.problems()).anySatisfy(p -> assertThat(p).contains("lighting.ambient").contains("colour"));
        assertThat(e.problems()).anySatisfy(p -> assertThat(p).contains("lighting.ambientIntensity"));
        assertThat(e.problems()).anySatisfy(p -> assertThat(p).contains("lighting.bands").contains("whole number"));
        assertThat(e.problems()).anySatisfy(p -> assertThat(p).contains("lighting.mode").contains("MULTIPLY_2X"));
        assertThat(e.problems()).anySatisfy(p -> assertThat(p).contains("lighting.lightmapScale"));
        assertThat(e.problems()).anySatisfy(p -> assertThat(p).contains("lighting.compositeLayer"));
        assertThat(e.problems()).anySatisfy(p -> assertThat(p).contains("lighting").contains("\"glow\""));
        assertThat(e.problems()).anySatisfy(p -> assertThat(p).contains("sun.angle"));
        assertThat(e.problems()).anySatisfy(p -> assertThat(p).contains("sun").contains("\"moon\""));
        assertThat(e.problems()).anySatisfy(p -> assertThat(p).contains("tex.missing"));
        assertThat(e.problems()).anySatisfy(p -> assertThat(p).contains("unknown texture \"tex.gone\""));
    }
}
