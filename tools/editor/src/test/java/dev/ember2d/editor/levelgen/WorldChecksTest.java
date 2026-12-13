package dev.ember2d.editor.levelgen;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.assets.internal.GdxAssets;
import dev.ember2d.editor.project.GameManifest;
import dev.ember2d.editor.project.PreviewResolution;
import dev.ember2d.kit.procgen.StepRegistry;
import dev.ember2d.kit.procgen.world.ProgressionCheck;
import dev.ember2d.kit.procgen.world.RoomGrids;
import dev.ember2d.tilemap.MapWorld;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.WorldRoom;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * F-082 (I-1441): the World tab's problems are kit-procgen's progression check run as a game runs it (the world and
 * its maps through the game's own asset loader, {@link RoomGrids#fromMaps}) for the demo worlds; a broken world adds
 * its load problems (a missing map, a door to a room that is not in the world), each with its room to click through.
 */
class WorldChecksTest {

    @TempDir
    Path temp;
    private Path assets;
    private final StepRegistry steps = GameSteps.builtIn().registry();

    private WorldPanel.Host host() {
        return new WorldPanel.Host() {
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
        };
    }

    @BeforeEach
    void setUp() {
        LevelgenTestSupport.installGdx();
    }

    @AfterEach
    void tearDown() {
        LevelgenTestSupport.clearGdx();
    }

    @Test
    void theProblemsAreTheProgressionChecksForTheDemoWorlds() throws IOException {
        for (String demo : List.of("demo-map-world", "demo-world-view")) {
            Path dir = temp.resolve(demo);
            assets = LevelgenTestSupport.copyDemo(demo, dir);
            WorldPanel panel = WorldPanel.open(assets.resolve("maps/castle.world"), null, dir, assets,
                    new PreviewResolution(320, 180, 16f));
            GdxAssets game = LevelgenTestSupport.gameAssets(assets);
            try {
                WorldChecks.Result mine = panel.checkNow(host());
                // as a game does it
                MapWorld world = MapWorld.load(game, "world.castle", 16f);
                RoomGrids grids = RoomGrids.fromMaps(r -> TileMap.load(game, r.mapId(), 16f));
                WorldRoom start = world.rooms().get(0);
                float[] at = WorldChecks.startCell(grids.grid(start), grids.objects(start));
                ProgressionCheck.Result theirs = ProgressionCheck.run(world, grids, steps.profiles("walk"),
                        start.name(), at[0], at[1]);
                assertThat(mine.problems()).extracting(WorldChecks.Problem::text).as(demo)
                        .containsExactlyElementsOf(theirs.problems());
                assertThat(mine.order()).as(demo).isEqualTo(theirs.order());
                assertThat(mine.unreachable()).as(demo).isEqualTo(theirs.unreachableRooms());
                assertThat(mine.finishable()).as(demo).isEqualTo(theirs.finishable());
                assertThat(panel.profilesName(steps)).isEqualTo("walk");
            } finally {
                game.dispose();
                panel.dispose();
            }
        }
    }

    @Test
    void aBrokenWorldListsItsLoadProblemsWithTheirRooms() throws IOException {
        assets = LevelgenTestSupport.copyDemo("demo-world-view", temp);
        Files.delete(assets.resolve("maps/garden.tmx"));
        Path crypt = assets.resolve("maps/crypt.tmx");
        Files.writeString(crypt, Files.readString(crypt, StandardCharsets.UTF_8)
                .replace("<property name=\"exit\" value=\"hall\"/>", "<property name=\"exit\" value=\"attic\"/>"),
                StandardCharsets.UTF_8);
        WorldPanel panel = WorldPanel.open(assets.resolve("maps/castle.world"), null, temp, assets,
                new PreviewResolution(320, 180, 16f));
        try {
            WorldChecks.Result r = panel.checkNow(host());
            assertThat(r.problems()).extracting(WorldChecks.Problem::text).contains(
                    "room \"garden\": maps/garden.tmx not found",
                    "door \"door\" in \"crypt\" leads to \"attic\", which is not in the world",
                    "room \"garden\": no way in from the reached rooms");
            assertThat(r.problems()).filteredOn(p -> p.text().startsWith("door"))
                    .extracting(WorldChecks.Problem::room, WorldChecks.Problem::object)
                    .containsExactly(org.assertj.core.groups.Tuple.tuple("crypt", "\"door\""));
            assertThat(r.unreachable()).containsExactly("garden");
            assertThat(panel.geometry().doors).filteredOn(d -> d.room().equals("crypt"))
                    .extracting(WorldGeometry.Door::arrival).containsOnlyNulls();
            assertThat(panel.problems()).anyMatch(p -> p.equals("World castle.world: room \"garden\": "
                    + "maps/garden.tmx not found"));
        } finally {
            panel.dispose();
        }
    }

    @Test
    void theStartIsTheStartObjectOrFloorNearTheMiddle() {
        dev.ember2d.kit.procgen.grid.IntGrid g = new dev.ember2d.kit.procgen.grid.IntGrid(5, 3);
        for (int x = 0; x < 5; x++) {
            g.set(x, 0, 1);
        }
        assertThat(WorldChecks.startCell(g, List.of())).containsExactly(2.5f, 1.5f);
        assertThat(WorldChecks.startCell(g, List.of(new dev.ember2d.kit.procgen.world.RoomObject("start", 4f, 2f, 0f,
                0f, java.util.Map.of())))).containsExactly(4f, 2f);
        assertThat(WorldChecks.entered(List.of("room a", "take key:red in a", "room b"), 2)).containsExactly("a");
    }
}
