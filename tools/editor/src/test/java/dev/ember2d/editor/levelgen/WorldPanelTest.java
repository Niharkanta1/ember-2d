package dev.ember2d.editor.levelgen;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.editor.map.NewWorldRoom;
import dev.ember2d.editor.project.GameManifest;
import dev.ember2d.editor.project.PreviewResolution;
import dev.ember2d.kit.common.minimap.Exploration;
import dev.ember2d.kit.common.minimap.MinimapData;
import dev.ember2d.kit.procgen.StepRegistry;
import dev.ember2d.tools.assets.ManifestTool;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * F-082 (I-1441): New Room in empty cells (a room map from the template beside the world, sized to the cells, added
 * to the world, its manifest entry asked for), the per-world settings in the game's editor settings file, the minimap
 * preview's cells, and built-in demos edited but never saved.
 */
class WorldPanelTest {

    @TempDir
    Path temp;
    private Path assets;
    private final StepRegistry steps = GameSteps.builtIn().registry();
    private final List<Path> created = new ArrayList<>();

    private final WorldPanel.Host host = new WorldPanel.Host() {
        @Override
        public GameManifest manifest() {
            try {
                return GameManifest.read(assets.resolve("manifest.json"));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }

        @Override
        public StepRegistry steps() {
            return steps;
        }

        @Override
        public void roomCreated(Path file) {
            created.add(file);
        }
    };

    @BeforeEach
    void setUp() throws IOException {
        LevelgenTestSupport.installGdx();
        assets = LevelgenTestSupport.copyDemo("demo-world-view", temp);
    }

    @AfterEach
    void tearDown() {
        LevelgenTestSupport.clearGdx();
    }

    private WorldPanel open(String blocked) throws IOException {
        return WorldPanel.open(assets.resolve("maps/castle.world"), blocked, temp, assets,
                new PreviewResolution(320, 180, 16f));
    }

    @Test
    void newRoomFillsEmptyCellsWithARoomMapBesideTheWorld() throws IOException {
        WorldPanel panel = open(null);
        try {
            panel.refresh(host);
            Path tiles = assets.resolve("maps/tiles.tsx");
            assertThat(panel.newRoom(host, "cellar", 0, 0, 0, 0, NewWorldRoom.Template.FOUR_DOORS, tiles, 3))
                    .isEqualTo("The cells are not empty");
            assertThat(panel.newRoom(host, "hall", 0, 1, 0, 1, NewWorldRoom.Template.FOUR_DOORS, tiles, 3))
                    .contains("already has a room \"hall\"");
            assertThat(panel.newRoom(host, "cellar", 0, 1, 1, 1, NewWorldRoom.Template.FOUR_DOORS, tiles, 3)).isNull();
            Path file = assets.resolve("maps/cellar.tmx").toAbsolutePath().normalize();
            assertThat(created).containsExactly(file);
            String tmx = Files.readString(file, StandardCharsets.UTF_8);
            assertThat(tmx).contains("width=\"40\" height=\"12\"").contains("source=\"tiles.tsx\"");
            assertThat(panel.document().room("cellar"))
                    .isEqualTo(new WorldDocument.Room(6, "cellar.tmx", "cellar", 0, 192, 640, 192));
            assertThat(panel.save()).isNull();
            ManifestTool.update(assets, false);
            panel.refresh(host);
            assertThat(panel.world().room("cellar").mapId()).isEqualTo("map.cellar");
            WorldChecks.Result r = panel.checkNow(host);
            assertThat(r.problems()).extracting(WorldChecks.Problem::text).noneMatch(p -> p.contains("manifest"));
            assertThat(panel.world().neighbours(panel.world().room("cellar"))).isNotEmpty();
        } finally {
            panel.dispose();
        }
    }

    @Test
    void cellStartAndProfilesAreKeptPerWorldInTheEditorSettingsFile() throws IOException {
        WorldPanel panel = open(null);
        try {
            panel.refresh(host);
            panel.setCell(160, 96);
            panel.setStartRoom("crypt");
            panel.setProfiles("walk");
        } finally {
            panel.dispose();
        }
        Path settings = temp.resolve(WorldSettings.FILE);
        assertThat(Files.readString(settings, StandardCharsets.UTF_8)).contains("\"maps/castle.world\"")
                .contains("\"cellWidth\": 160").contains("\"start\": \"crypt\"");
        WorldPanel again = open(null);
        try {
            again.refresh(host);
            assertThat(again.cell()).containsExactly(160, 96);
            assertThat(again.startRoom()).isEqualTo("crypt");
        } finally {
            again.dispose();
        }
        assertThat(WorldSettings.defaultCell(480, 270, 16, 16)).containsExactly(480, 272);
    }

    @Test
    void builtInDemosAreEditedButNeverSaved() throws IOException {
        String before = Files.readString(assets.resolve("maps/castle.world"), StandardCharsets.UTF_8);
        WorldPanel panel = open("Built-in demo: not saved");
        try {
            panel.refresh(host);
            panel.document().move("garden", 1280, 384);
            assertThat(panel.edited()).isTrue();
            assertThat(panel.dirty()).as("nothing to save in a demo").isFalse();
            assertThat(panel.save()).isEqualTo("Built-in demo: not saved");
            assertThat(panel.newRoom(host, "cellar", 0, 1, 0, 1, NewWorldRoom.Template.CLOSED_BOX,
                    assets.resolve("maps/tiles.tsx"), 3)).contains("off for built-in demos");
            panel.setCell(100, 100);
        } finally {
            panel.dispose();
        }
        assertThat(Files.readString(assets.resolve("maps/castle.world"), StandardCharsets.UTF_8)).isEqualTo(before);
        assertThat(assets.resolve("maps/cellar.tmx")).doesNotExist();
        assertThat(temp.resolve(WorldSettings.FILE)).doesNotExist();
    }

    @Test
    void theMinimapPreviewIsTheGamesMinimapOfTheWorld() throws IOException {
        WorldPanel panel = open(null);
        try {
            WorldChecks.Result r = panel.checkNow(host);
            MinimapData data = MinimapData.ofWorld(panel.world(), 20f, 12f, panel::mapOf);
            Exploration all = WorldMinimapPreview.exploration(data, null);
            int filled = 0;
            for (int c = 0; c < data.cellCount(); c++) {
                filled += data.filled(c) ? 1 : 0;
            }
            assertThat(all.visitedCount()).isEqualTo(filled).isEqualTo(8);
            Set<String> first = WorldChecks.entered(r.order(), r.order().indexOf("room crypt") + 1);
            assertThat(first).as("the hall's door leads to the crypt").containsExactly("hall", "crypt");
            assertThat(WorldMinimapPreview.exploration(data, first).visitedCount()).isEqualTo(2);
            assertThat(data.icons()).anyMatch(i -> "key".equals(i.icon()));
        } finally {
            panel.dispose();
        }
    }
}
