package dev.ember2d.editor.scene;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.editor.project.ProjectInspector;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EcsSceneDocumentStoreTest {

    @TempDir
    Path tempDirectory;

    private final EcsSceneDocumentStore store = new EcsSceneDocumentStore();

    @Test
    void missingSceneLoadsEmptyWithoutCreatingFile() throws IOException {
        Path file = tempDirectory.resolve("core/assets/scenes/main.scene.json");

        EcsSceneDocument document = store.load(file);

        assertThat(document.entities()).isEmpty();
        assertThat(Files.exists(file)).isFalse();
    }

    @Test
    void savesAndReloadsEntityMetadataAndNestedComponentPayloads() throws IOException {
        EcsSceneDocument document = EcsSceneDocument.empty().addEntity();
        String entityId = document.entities().get(0).id();
        document = document.updateEntity(entityId, "Player", List.of("player", "controllable"))
                .updatePlacement(entityId, "hero", 2f, 3.5f)
                .addComponent(entityId, "Health")
                .updateComponent(entityId, "Health", "{\"max\":5,\"nested\":{\"x\":2,\"y\":3},\"custom\":true}")
                .addEntity();
        Path file = tempDirectory.resolve("core/assets/scenes/main.scene.json");

        store.save(file, document);
        EcsSceneDocument loaded = store.load(file);

        assertThat(loaded).isEqualTo(document);
    }

    @Test
    void replacesExistingSceneAndUsesThePerGameScenePath() throws IOException {
        ProjectInspector.GameProject game = new ProjectInspector.GameProject(
                "sample-game", tempDirectory.resolve("demos/sample-game"));
        Path file = EcsSceneDocumentStore.fileFor(game);
        EcsSceneDocument original = EcsSceneDocument.empty().addEntity();
        EcsSceneDocument replacement = original.addEntity();

        assertThat(file).isEqualTo(game.root().resolve("core/assets/scenes/main.scene.json"));
        store.save(file, original);
        store.save(file, replacement);

        assertThat(store.load(file)).isEqualTo(replacement);
    }

    @Test
    void writesTheRuntimeSceneFormat() throws IOException {
        EcsSceneDocument.EntityDocument player = new EcsSceneDocument.EntityDocument("p1", "Player",
                List.of("player"), "hero", 2f, 3f, Map.of("Health", "{\"max\":5}"));
        EcsSceneDocument.EntityDocument sign = new EcsSceneDocument.EntityDocument("s1", "Sign",
                List.of(), null, 6.5f, 1f, Map.of());
        Path file = tempDirectory.resolve("main.scene.json");

        store.save(file, new EcsSceneDocument(List.of(player, sign)));
        JsonValue root = new JsonReader().parse(Files.readString(file));

        assertThat(root.getInt("version")).isEqualTo(1);
        assertThat(root.has("schemaVersion")).isFalse();
        JsonValue first = root.get("entities").get(0);
        assertThat(first.getString("id")).isEqualTo("p1");
        assertThat(first.getString("prefab")).isEqualTo("hero");
        assertThat(first.get("position").asFloatArray()).containsExactly(2f, 3f);
        assertThat(first.get("position").get(0).isLong()).isTrue();
        assertThat(first.get("components").get("Health").getInt("max")).isEqualTo(5);
        JsonValue second = root.get("entities").get(1);
        assertThat(second.has("prefab")).isFalse();
        assertThat(second.get("position").asFloatArray()).containsExactly(6.5f, 1f);
    }

    @Test
    void readsOptionalRuntimeFieldsAndBothPositionForms() throws IOException {
        Path file = tempDirectory.resolve("scene.json");
        Files.writeString(file, """
                { "version": 1, "entities": [
                  { "id": "a", "name": "A", "position": { "x": 4, "y": -1.5 } },
                  { "id": "b", "name": "B", "prefab": "hero", "position": [1, 2], "tags": ["t"],
                    "components": { "Health": { "max": 2 } } } ] }
                """);

        EcsSceneDocument document = store.load(file);

        EcsSceneDocument.EntityDocument a = document.entity("a");
        assertThat(a.tags()).isEmpty();
        assertThat(a.prefab()).isNull();
        assertThat(a.x()).isEqualTo(4f);
        assertThat(a.y()).isEqualTo(-1.5f);
        assertThat(a.components()).isEmpty();
        EcsSceneDocument.EntityDocument b = document.entity("b");
        assertThat(b.prefab()).isEqualTo("hero");
        assertThat(b.x()).isEqualTo(1f);
        assertThat(b.tags()).containsExactly("t");
        assertThat(b.components()).containsKey("Health");
    }

    @Test
    void rejectsOldEditorFormatUnsupportedVersionsAndUnknownFields() throws IOException {
        Path file = tempDirectory.resolve("scene.json");
        Files.writeString(file, "{\"schemaVersion\":1,\"entities\":[]}");
        assertThatThrownBy(() -> store.load(file))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("old editor-only format");

        Files.writeString(file, "{\"version\":2,\"entities\":[]}");
        assertThatThrownBy(() -> store.load(file))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("Unsupported scene version");

        Files.writeString(file, "{\"version\":1.5,\"entities\":[]}");
        assertThatThrownBy(() -> store.load(file))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("Unsupported scene version");

        Files.writeString(file, "{\"version\":1,\"entities\":[],\"futureField\":true}");
        assertThatThrownBy(() -> store.load(file))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("Unsupported scene field 'futureField'");

        Files.writeString(file, "{\"version\":1,\"entities\":[{\"id\":\"a\",\"name\":\"A\",\"position\":[1]}]}");
        assertThatThrownBy(() -> store.load(file))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("position must be");

        Files.writeString(file, "{\"version\":1,\"entities\":[{\"id\":\"a\",\"name\":\"A\","
                + "\"components\":{\"Transform\":{}}}]}");
        assertThatThrownBy(() -> store.load(file))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("Transform is set with position");
    }

    @Test
    void rejectsComponentPayloadsThatAreNotObjects() throws IOException {
        Path file = tempDirectory.resolve("scene.json");
        Files.writeString(file, """
                {
                  "version": 1,
                  "entities": [{
                    "id": "entity-1",
                    "name": "Entity",
                    "tags": [],
                    "components": {"Health": []}
                  }]
                }
                """);

        assertThatThrownBy(() -> store.load(file))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("component data must be an object");
    }

    @Test
    void deletesOnlyAnExistingRegularSceneFile() throws IOException {
        Path file = tempDirectory.resolve("core/assets/scenes/main.scene.json");
        store.save(file, EcsSceneDocument.empty());

        store.delete(file);

        assertThat(Files.exists(file)).isFalse();
        assertThat(file.getParent()).isDirectory();
        assertThatThrownBy(() -> store.delete(file))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("missing or is not a regular file");
    }

    @Test
    void rejectsInvalidComponentEditsWithoutChangingTheDocument() {
        EcsSceneDocument document = EcsSceneDocument.empty().addEntity();
        String entityId = document.entities().get(0).id();
        EcsSceneDocument withComponent = document.addComponent(entityId, "Health");

        assertThatThrownBy(() -> withComponent.updateComponent(entityId, "Health", "[]"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("must be a JSON object");
        assertThat(withComponent.entity(entityId).components()).containsEntry("Health", "{}");
    }

    @Test
    void createsUpdatesAndRemovesEntitiesAndComponents() {
        EcsSceneDocument document = EcsSceneDocument.empty().addEntity();
        String entityId = document.entities().get(0).id();
        EcsSceneDocument updated = document.updateEntity(entityId, "Player", List.of("player"))
                .addComponent(entityId, "Health");

        assertThat(updated.entity(entityId).name()).isEqualTo("Player");
        assertThat(updated.entity(entityId).tags()).containsExactly("player");
        assertThat(updated.entity(entityId).components()).containsKey("Health");

        EcsSceneDocument withoutComponent = updated.removeComponent(entityId, "Health");
        assertThat(withoutComponent.entity(entityId).components()).isEmpty();
        assertThat(withoutComponent.removeEntity(entityId).entities()).isEmpty();
    }

    @Test
    void placementSetsPrefabAndPositionAndTransformIsNotAComponent() {
        EcsSceneDocument document = EcsSceneDocument.empty().addEntity();
        String entityId = document.entities().get(0).id();

        EcsSceneDocument placed = document.updatePlacement(entityId, "  hero ", 2f, 3f);
        assertThat(placed.entity(entityId).prefab()).isEqualTo("hero");
        assertThat(placed.entity(entityId).x()).isEqualTo(2f);
        assertThat(placed.updatePlacement(entityId, " ", 0f, 0f).entity(entityId).prefab()).isNull();
        assertThatThrownBy(() -> document.updatePlacement(entityId, null, Float.NaN, 0f))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> document.addComponent(entityId, "Transform"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Position");
    }

    @Test
    void rejectsDuplicateEntityIds() {
        EcsSceneDocument.EntityDocument entity =
                new EcsSceneDocument.EntityDocument("stable-id", "Entity", List.of(), null, 0f, 0f, Map.of());

        assertThatThrownBy(() -> new EcsSceneDocument(List.of(entity, entity)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Duplicate entity ID");
    }

    // ---- Round-trip guarantee (F-048): nothing the editor reads is dropped; unknown keys are rejected ----

    private static final String FULL_SCENE = """
            { "version": 1,
              "settings": { "map": "map.level1",
                            "camera": { "position": [10, 6.5], "zoom": 2, "bounds": [0, -2, 40, 20] },
                            "music": { "id": "music.theme", "fade": 1.5, "loop": false } },
              "entities": [
                { "id": "a", "name": "Player", "tags": ["player", "hero"], "prefab": "hero", "position": [2, 3.5],
                  "components": {
                    "Health": { "max": 5, "regen": 0.25, "alive": true, "label": "HP",
                                "resist": { "fire": 0.5, "ice": { "base": 1, "bonus": [1, 2, 3] } },
                                "loot": [ { "id": "coin", "count": 3 }, "gem", false, null ],
                                "fieldNoGameUses": "kept" },
                    "Text": { "text": "Hi", "font": "font.pixel", "align": "CENTER" } } },
                { "id": "b", "name": "Sign", "tags": ["sign"], "position": [6, 1], "components": {} } ] }
            """;

    @Test
    void everySupportedKeyAndEveryComponentValueSurvivesLoadAndSave() throws IOException {
        Path file = tempDirectory.resolve("full.scene.json");
        Files.writeString(file, FULL_SCENE);

        store.save(file, store.load(file));

        assertSameJson(new JsonReader().parse(Files.readString(file)), new JsonReader().parse(FULL_SCENE), "$");
    }

    @Test
    void aFileWithAnUnknownKeyIsRejectedAndLeftUntouched() throws IOException {
        Path file = tempDirectory.resolve("future.scene.json");
        Files.writeString(file, "{ \"version\": 1, \"layers\": [\"bg\"], \"entities\": [] }");
        byte[] before = Files.readAllBytes(file);

        assertThatThrownBy(() -> store.load(file)).isInstanceOf(IOException.class).hasMessageContaining("layers");
        assertThat(Files.readAllBytes(file)).isEqualTo(before);
    }

    /** Compares JSON value by value; object key order is ignored, numbers compare as numbers. */
    private static void assertSameJson(JsonValue actual, JsonValue expected, String path) {
        assertThat(actual).as(path).isNotNull();
        if (expected.isObject()) {
            assertThat(actual.isObject()).as(path + " is an object").isTrue();
            assertThat(actual.size).as(path + " key count").isEqualTo(expected.size);
            for (JsonValue child = expected.child; child != null; child = child.next) {
                assertSameJson(actual.get(child.name), child, path + "." + child.name);
            }
        } else if (expected.isArray()) {
            assertThat(actual.isArray()).as(path + " is an array").isTrue();
            assertThat(actual.size).as(path + " length").isEqualTo(expected.size);
            for (int i = 0; i < expected.size; i++) {
                assertSameJson(actual.get(i), expected.get(i), path + "[" + i + "]");
            }
        } else if (expected.isNumber()) {
            assertThat(actual.isNumber()).as(path + " is a number").isTrue();
            assertThat(actual.asDouble()).as(path).isEqualTo(expected.asDouble());
        } else if (expected.isNull()) {
            assertThat(actual.isNull()).as(path + " is null").isTrue();
        } else if (expected.isBoolean()) {
            assertThat(actual.asBoolean()).as(path).isEqualTo(expected.asBoolean());
        } else {
            assertThat(actual.asString()).as(path).isEqualTo(expected.asString());
        }
    }
}
