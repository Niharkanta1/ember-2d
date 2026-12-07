package dev.ember2d.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
        Path file = tempDirectory.resolve("editor/scenes/main.scene.json");

        EcsSceneDocument document = store.load(file);

        assertThat(document.entities()).isEmpty();
        assertThat(Files.exists(file)).isFalse();
    }

    @Test
    void savesAndReloadsEntityMetadataAndNestedComponentPayloads() throws IOException {
        EcsSceneDocument document = EcsSceneDocument.empty().addEntity();
        String entityId = document.entities().get(0).id();
        document = document.updateEntity(entityId, "Player", List.of("player", "controllable"))
                .addComponent(entityId, "Transform")
                .updateComponent(entityId, "Transform", "{\"position\":{\"x\":2,\"y\":3},\"custom\":true}");
        Path file = tempDirectory.resolve("editor/scenes/main.scene.json");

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

        assertThat(file).isEqualTo(game.root().resolve("editor/scenes/main.scene.json"));
        store.save(file, original);
        store.save(file, replacement);

        assertThat(store.load(file)).isEqualTo(replacement);
    }

    @Test
    void rejectsUnsupportedVersionsAndUnknownFields() throws IOException {
        Path file = tempDirectory.resolve("scene.json");
        Files.writeString(file, "{\"schemaVersion\":2,\"entities\":[]}");

        assertThatThrownBy(() -> store.load(file))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("Unsupported ECS scene schema version");

        Files.writeString(file, "{\"schemaVersion\":1.5,\"entities\":[]}");
        assertThatThrownBy(() -> store.load(file))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("Unsupported ECS scene schema version");

        Files.writeString(file, "{\"schemaVersion\":1,\"entities\":[],\"futureField\":true}");
        assertThatThrownBy(() -> store.load(file))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("Unsupported scene field 'futureField'");
    }

    @Test
    void rejectsComponentPayloadsThatAreNotObjects() throws IOException {
        Path file = tempDirectory.resolve("scene.json");
        Files.writeString(file, """
                {
                  "schemaVersion": 1,
                  "entities": [{
                    "id": "entity-1",
                    "name": "Entity",
                    "tags": [],
                    "components": {"Transform": []}
                  }]
                }
                """);

        assertThatThrownBy(() -> store.load(file))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("component data must be an object");
    }

    @Test
    void deletesOnlyAnExistingRegularSceneFile() throws IOException {
        Path file = tempDirectory.resolve("editor/scenes/main.scene.json");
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
        EcsSceneDocument withComponent = document.addComponent(entityId, "Transform");

        assertThatThrownBy(() -> withComponent.updateComponent(entityId, "Transform", "[]"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("must be a JSON object");
        assertThat(withComponent.entity(entityId).components()).containsEntry("Transform", "{}");
    }

    @Test
    void createsUpdatesAndRemovesEntitiesAndComponents() {
        EcsSceneDocument document = EcsSceneDocument.empty().addEntity();
        String entityId = document.entities().get(0).id();
        EcsSceneDocument updated = document.updateEntity(entityId, "Player", List.of("player"))
                .addComponent(entityId, "Transform");

        assertThat(updated.entity(entityId).name()).isEqualTo("Player");
        assertThat(updated.entity(entityId).tags()).containsExactly("player");
        assertThat(updated.entity(entityId).components()).containsKey("Transform");

        EcsSceneDocument withoutComponent = updated.removeComponent(entityId, "Transform");
        assertThat(withoutComponent.entity(entityId).components()).isEmpty();
        assertThat(withoutComponent.removeEntity(entityId).entities()).isEmpty();
    }

    @Test
    void rejectsDuplicateEntityIds() {
        EcsSceneDocument.EntityDocument entity =
                new EcsSceneDocument.EntityDocument("stable-id", "Entity", List.of(), Map.of());

        assertThatThrownBy(() -> new EcsSceneDocument(List.of(entity, entity)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Duplicate entity ID");
    }
}
