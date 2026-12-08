package dev.ember2d.editor.prefab;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.ember2d.editor.io.JsonTree;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Prefab files on disk (F-053). */
class PrefabStoreTest {

    @TempDir
    Path assets;

    private final List<Path> trashed = new ArrayList<>();
    private PrefabStore store;

    @BeforeEach
    void setUp() {
        store = new PrefabStore(assets, trashed::add);
    }

    private Path write(String rel, String text) throws IOException {
        Path file = assets.resolve(rel);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text, StandardCharsets.UTF_8);
        return file;
    }

    @Test
    void listsIdsByPathUnderPrefabs() throws IOException {
        write("prefabs/player.json", "{\"version\": 1, \"components\": {}}");
        write("prefabs/enemy/pig.json", "{\"version\": 1, \"components\": {}}");
        write("prefabs/notes.txt", "x");
        write("scenes/main.scene.json", "{}");

        assertThat(store.ids()).containsExactly("enemy/pig", "player");
        assertThat(new PrefabStore(assets.resolve("none"), trashed::add).ids()).isEmpty();
    }

    @Test
    void roundTripKeepsValuesLineEndingAndSkipsUnchangedFiles() throws IOException {
        String text = "{\r\n  \"version\": 2,\r\n  \"components\": {\r\n    \"Health\": { \"max\": 3, \"armor\": 1.50 },"
                + "\r\n    \"Tag\": { \"names\": [\"a\", \"b\"] }\r\n  }\r\n}\r\n";
        Path file = write("prefabs/slime.json", text);
        Files.setLastModifiedTime(file, FileTime.from(Instant.parse("2020-01-01T00:00:00Z")));

        PrefabDocument loaded = store.load("slime");
        assertThat(store.save(loaded)).as("unchanged: not rewritten").isFalse();
        assertThat(Files.readString(file)).isEqualTo(text);

        PrefabDocument edited = loaded.updateComponent("Health", "{\"max\": 4, \"armor\": 1.50}");
        assertThat(store.save(edited)).isTrue();
        String saved = Files.readString(file);
        assertThat(saved).contains("\r\n").doesNotContain("\r\r").doesNotContain("\n\n");
        assertThat(store.load("slime")).isEqualTo(edited);
        assertThat(JsonTree.parse(saved, "s").get("components").get("Tag")
                .sameAs(JsonTree.parse(text, "t").get("components").get("Tag"))).isTrue();
        assertThat(Files.list(file.getParent())).as("no temporary file left").hasSize(1);
    }

    @Test
    void aFileBreakingTheRuntimeRulesIsRejectedAndLeftAlone() throws IOException {
        String text = "{\"components\": {}}";
        Path file = write("prefabs/bad.json", text);

        assertThatThrownBy(() -> store.load("bad")).isInstanceOf(IOException.class)
                .hasMessageContaining("prefabs/bad.json").hasMessageContaining("version");
        assertThat(Files.readString(file)).isEqualTo(text);
        assertThatThrownBy(() -> store.load("missing")).hasMessageContaining("does not exist");
    }

    @Test
    void createDuplicateRenameAndDelete() throws IOException {
        PrefabDocument created = store.create("enemies/slime", 3);
        assertThat(created.version()).isEqualTo(3);
        assertThat(Files.readString(store.fileOf("enemies/slime"))).isEqualTo(created.toJson("\n"));
        assertThatThrownBy(() -> store.create("enemies/slime", 1)).hasMessageContaining("already exists");

        assertThat(store.duplicate("enemies/slime", "enemies/blob").id()).isEqualTo("enemies/blob");
        assertThatThrownBy(() -> store.duplicate("enemies/slime", "enemies/blob"))
                .hasMessageContaining("already exists");

        store.rename("enemies/slime", "monsters/slime");
        assertThat(store.ids()).containsExactly("enemies/blob", "monsters/slime");
        assertThatThrownBy(() -> store.rename("enemies/blob", "monsters/slime")).hasMessageContaining("already exists");
        assertThatThrownBy(() -> store.rename("enemies/blob", "Bad Name")).hasMessageContaining("Invalid prefab ID");

        store.delete("enemies/blob");
        assertThat(trashed).containsExactly(assets.resolve("prefabs/enemies/blob.json").toAbsolutePath().normalize());
    }

    @Test
    void renameRemovesFoldersItLeavesEmpty() throws IOException {
        store.create("a/b/c", 1);
        store.rename("a/b/c", "d");
        assertThat(Files.exists(assets.resolve("prefabs/a"))).isFalse();
        assertThat(Files.exists(assets.resolve("prefabs"))).isTrue();
    }

    @Test
    void idRules() {
        assertThat(PrefabStore.idProblem("enemies/slime")).isNull();
        assertThat(PrefabStore.idProblem("coin_2-b")).isNull();
        assertThat(PrefabStore.idProblem("")).isNotNull();
        assertThat(PrefabStore.idProblem("Enemies/slime")).isNotNull();
        assertThat(PrefabStore.idProblem("a//b")).isNotNull();
        assertThat(PrefabStore.idProblem("../x")).isNotNull();
        assertThat(PrefabStore.idProblem("/x")).isNotNull();
        assertThat(PrefabStore.idProblem("x.json")).isNotNull();
    }
}
