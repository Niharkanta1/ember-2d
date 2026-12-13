package dev.ember2d.editor.levelgen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.JsonReader;
import dev.ember2d.assets.Assets;
import dev.ember2d.editor.project.GameManifest;
import dev.ember2d.tilemap.MapWorld;
import dev.ember2d.tilemap.WorldRoom;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * F-082 (I-1441): a {@code .world} file loaded, rooms moved and added, saved: the file is what Tiled writes (golden
 * text, unknown fields kept) and the runtime's {@link MapWorld} reads it; overlapping rooms are refused on save.
 */
class WorldDocumentTest {

    @TempDir
    Path temp;
    private Path assets;
    private Path world;

    @BeforeEach
    void setUp() throws IOException {
        assets = LevelgenTestSupport.copyDemo("demo-world-view", temp);
        world = assets.resolve("maps/castle.world");
    }

    @Test
    void anUneditedWorldWritesBackTheSameText() throws IOException {
        WorldDocument doc = WorldDocument.load(world);
        assertThat(doc.text()).isEqualTo(Files.readString(world, StandardCharsets.UTF_8));
        assertThat(doc.dirty()).isFalse();
        assertThat(doc.rooms()).extracting(WorldDocument.Room::name)
                .containsExactly("hall", "gallery", "tower", "garden", "crypt", "vault");
        assertThat(doc.room("tower")).isEqualTo(new WorldDocument.Room(2, "tower.tmx", "tower", 960, 0, 320, 384));
    }

    @Test
    void movesAndANewRoomSaveAsTiledWritesThemAndTheRuntimeReadsTheWorld() throws IOException {
        String text = Files.readString(world, StandardCharsets.UTF_8)
                .replace("\"onlyShowAdjacentMaps\": false,", "\"onlyShowAdjacentMaps\": false,\n \"editorNote\": "
                        + "{\"by\": \"someone\", \"n\": 1.50},");
        Files.writeString(world, text, StandardCharsets.UTF_8);
        WorldDocument doc = WorldDocument.load(world);
        doc.move("garden", 1280, 0);
        doc.moveAll(Map.of("crypt", new int[] {0, 192}, "vault", new int[] {320, 192}));
        Files.copy(assets.resolve("maps/garden.tmx"), assets.resolve("maps/attic.tmx"));
        doc.addRoom(assets.resolve("maps/attic.tmx"), 1280, 192, 320, 192);
        assertThat(doc.dirty()).isTrue();
        assertThat(doc.saveProblem()).isNull();
        doc.save();
        assertThat(doc.dirty()).isFalse();
        String golden = """
                {
                 "type": "world",
                 "onlyShowAdjacentMaps": false,
                 "editorNote": {
                  "by": "someone",
                  "n": 1.50
                 },
                 "maps": [
                  {
                   "fileName": "hall.tmx",
                   "x": 0,
                   "y": 0,
                   "width": 320,
                   "height": 192
                  },
                  {
                   "fileName": "gallery.tmx",
                   "x": 320,
                   "y": 0,
                   "width": 640,
                   "height": 192
                  },
                  {
                   "fileName": "tower.tmx",
                   "x": 960,
                   "y": 0,
                   "width": 320,
                   "height": 384
                  },
                  {
                   "fileName": "garden.tmx",
                   "x": 1280,
                   "y": 0,
                   "width": 320,
                   "height": 192
                  },
                  {
                   "fileName": "crypt.tmx",
                   "x": 0,
                   "y": 192,
                   "width": 320,
                   "height": 192
                  },
                  {
                   "fileName": "vault.tmx",
                   "x": 320,
                   "y": 192,
                   "width": 320,
                   "height": 192
                  },
                  {
                   "fileName": "attic.tmx",
                   "height": 192,
                   "width": 320,
                   "x": 1280,
                   "y": 192
                  }
                 ]
                }
                """;
        assertThat(Files.readString(world, StandardCharsets.UTF_8)).isEqualTo(golden);

        // the runtime reads it (the world and its maps listed in the manifest, attic added as Update Manifest would)
        dev.ember2d.tools.assets.ManifestTool.update(assets, false);
        GameManifest manifest = GameManifest.read(assets.resolve("manifest.json"));
        MapWorld read = MapWorld.parse(new JsonReader().parse(golden), "maps/castle.world", new ManifestIds(manifest),
                16f);
        assertThat(read.rooms()).extracting(WorldRoom::name)
                .containsExactly("hall", "gallery", "tower", "garden", "crypt", "vault", "attic");
        assertThat(read.neighbours(read.room("attic"))).extracting(WorldRoom::name)
                .containsExactlyInAnyOrder("tower", "garden");
        // and the editor's own reading gives the same rooms
        List<String> problems = new ArrayList<>();
        MapWorld mine = doc.toMapWorld(assets, p -> manifest.entries().stream().filter(e -> e.path().equals(p))
                .map(GameManifest.Entry::id).findFirst().orElse(null), 16f, problems);
        assertThat(problems).isEmpty();
        assertThat(mine.rooms()).isEqualTo(read.rooms());
    }

    @Test
    void undoAndRedoStepThroughTheEdits() throws IOException {
        WorldDocument doc = WorldDocument.load(world);
        doc.move("tower", 1280, 0);
        doc.move("tower", 1600, 0);
        assertThat(doc.room("tower").x()).isEqualTo(1600);
        doc.undo();
        assertThat(doc.room("tower").x()).isEqualTo(1280);
        doc.undo();
        assertThat(doc.room("tower").x()).isEqualTo(960);
        assertThat(doc.dirty()).isFalse();
        doc.redo();
        assertThat(doc.room("tower").x()).isEqualTo(1280);
        doc.move("tower", 1280, 0);
        assertThat(doc.canRedo()).as("a move to the same place is no step").isTrue();
    }

    @Test
    void overlappingRoomsAreShownAndRefusedOnSave() throws IOException {
        WorldDocument doc = WorldDocument.load(world);
        doc.move("tower", 640, 0);
        assertThat(doc.overlapping()).containsExactlyInAnyOrder("gallery", "tower");
        assertThat(doc.overlaps()).containsExactly("rooms \"gallery\" and \"tower\" overlap");
        assertThat(doc.saveProblem()).startsWith("not saved: rooms \"gallery\" and \"tower\" overlap");
        assertThatThrownBy(doc::save).hasMessageContaining("overlap");
        assertThat(Files.readString(world, StandardCharsets.UTF_8)).contains("\"x\": 960");
        assertThatThrownBy(() -> doc.move("cellar", 0, 0)).hasMessageContaining("No room \"cellar\"");
        assertThatThrownBy(() -> doc.addRoom(assets.resolve("maps/hall.tmx"), 0, 900, 320, 192))
                .hasMessageContaining("already has a room \"hall\"");
    }

    @Test
    void aRoomTheManifestDoesNotListIsAProblemButStillDrawn() throws IOException {
        WorldDocument doc = WorldDocument.load(world);
        doc.addRoom(assets.resolve("maps/cellar.tmx"), 0, 900, 320, 192);
        List<String> problems = new ArrayList<>();
        MapWorld w = doc.toMapWorld(assets, p -> p.equals("maps/cellar.tmx") ? null : "map." + WorldDocument.name(p),
                16f, problems);
        assertThat(w.rooms()).hasSize(7);
        assertThat(problems).containsExactly("room \"cellar\": maps/cellar.tmx not found");
    }

    /** The manifest's IDs and paths as the runtime's {@link Assets} answers them for {@link MapWorld#parse}. */
    private record ManifestIds(GameManifest manifest) implements Assets {
        @Override
        public <T> T get(String id, Class<T> type) {
            throw new UnsupportedOperationException();
        }

        @Override
        public com.badlogic.gdx.graphics.g2d.TextureRegion region(String id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public dev.ember2d.assets.AsyncLoad loadGroup(String group) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void unloadGroup(String group) {
        }

        @Override
        public boolean isLoaded(String id) {
            return false;
        }

        @Override
        public boolean contains(String id) {
            return manifest.entry(id) != null;
        }

        @Override
        public List<String> ids() {
            return manifest.entries().stream().map(GameManifest.Entry::id).toList();
        }

        @Override
        public String path(String id) {
            return manifest.entry(id).path();
        }
    }
}
