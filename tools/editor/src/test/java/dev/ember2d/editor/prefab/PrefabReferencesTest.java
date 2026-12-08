package dev.ember2d.editor.prefab;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.editor.scene.EcsSceneDocument;
import dev.ember2d.editor.scene.EcsSceneDocumentStore;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Where prefabs are used, and renaming them in scene files (F-053). */
class PrefabReferencesTest {

    private static final String SCENE = """
            {"version": 1, "entities": [
              {"id": "a1", "name": "Slime A", "tags": [], "prefab": "enemy/slime", "position": [1, 2], "components": {}},
              {"id": "a2", "name": "Coin", "tags": [], "prefab": "coin", "position": [0, 0], "components": {}},
              {"id": "a3", "name": "Slime B", "tags": [], "prefab": "enemy/slime", "position": [3, 4],
               "components": {"Health": {"max": 9}}}]}
            """;
    private static final String TMX = """
            <?xml version="1.0" encoding="UTF-8"?>
            <map version="1.10" orientation="orthogonal" width="4" height="4" tilewidth="16" tileheight="16">
             <properties><property name="p" type="class" propertytype="enemy/slime"/></properties>
             <objectgroup id="2" name="Objects">
              <object id="14" type="enemy/slime" x="0" y="0"/>
              <object id="15" type="coin" x="0" y="0"/>
             </objectgroup>
             <group id="3" name="g"><objectgroup id="4"><object id="22" class="enemy/slime" x="1" y="1"/></objectgroup></group>
            </map>
            """;
    private static final String TMJ = """
            {"layers": [{"type": "group", "layers": [{"type": "objectgroup", "objects": [
              {"id": 7, "type": "enemy/slime"}, {"id": 8, "class": "coin"}]}]}]}
            """;

    @TempDir
    Path assets;

    @BeforeEach
    void setUp() throws IOException {
        write("scenes/main.scene.json", SCENE);
        write("scenes/other.scene.json", SCENE);
        write("maps/level1.tmx", TMX);
        write("maps/level2.tmj", TMJ);
        write("maps/broken.tmx", "<map");
    }

    private void write(String rel, String text) throws IOException {
        Path file = assets.resolve(rel);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text, StandardCharsets.UTF_8);
    }

    @Test
    void findsSceneEntitiesAndMapObjectsByTypeAndClass() throws IOException {
        List<PrefabReferences.PrefabUse> uses = PrefabReferences.find(assets, "enemy/slime");

        assertThat(uses).filteredOn(u -> !u.where().startsWith("could not"))
                .extracting(u -> u.file() + ": " + u.where() + (u.map() ? " (map)" : ""))
                .containsExactly(
                        "maps/level1.tmx: object 14 (map)",
                        "maps/level1.tmx: object 22 (map)",
                        "maps/level2.tmj: object 7 (map)",
                        "scenes/main.scene.json: entity Slime A",
                        "scenes/main.scene.json: entity Slime B",
                        "scenes/other.scene.json: entity Slime A",
                        "scenes/other.scene.json: entity Slime B");
        assertThat(uses).filteredOn(u -> u.where().startsWith("could not"))
                .extracting(PrefabReferences.PrefabUse::file).containsExactly("maps/broken.tmx");
        assertThat(PrefabReferences.find(assets, "nothing")).allMatch(u -> u.where().startsWith("could not"));
    }

    @Test
    void renameInScenesChangesOnlyMatchingPrefabValuesAndSkipsTheOpenScene() throws IOException {
        Path open = assets.resolve("scenes/main.scene.json");
        List<Path> changed = PrefabReferences.renameInScenes(assets, "enemy/slime", "enemy/blob", open);

        assertThat(changed).containsExactly(assets.resolve("scenes/other.scene.json"));
        EcsSceneDocument other = new EcsSceneDocumentStore().load(assets.resolve("scenes/other.scene.json"));
        assertThat(other.entities()).extracting(EcsSceneDocument.EntityDocument::prefab)
                .containsExactly("enemy/blob", "coin", "enemy/blob");
        assertThat(other.entity("a3").components()).containsKey("Health");
        assertThat(other.entity("a1").x()).isEqualTo(1f);
        assertThat(Files.readString(open)).isEqualTo(SCENE);
        assertThat(PrefabReferences.renameInScenes(assets, "nothing", "x", null)).isEmpty();
    }
}
