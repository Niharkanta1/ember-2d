package dev.ember2d.editor.levelgen;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Rectangle;
import dev.ember2d.editor.project.GameManifest;
import dev.ember2d.editor.project.PreviewResolution;
import dev.ember2d.kit.procgen.StepRegistry;
import dev.ember2d.tilemap.MapWorld;
import dev.ember2d.tilemap.WorldDoor;
import dev.ember2d.tilemap.WorldExit;
import dev.ember2d.tilemap.WorldRoom;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * F-082 (I-1441): what the World tab draws is the runtime's world: its exits ({@link MapWorld#exits}), the openings
 * in them, its doors ({@link MapWorld#doors}) with their targets, the gates and pickups; drags snap to the cell grid
 * (Alt: the tile); moving the tower a cell right cuts the gallery off from it.
 */
class WorldPanelGeometryTest {

    @TempDir
    Path temp;
    private Path assets;
    private WorldPanel panel;
    private final StepRegistry steps = GameSteps.builtIn().registry();

    final WorldPanel.Host host = new WorldPanel.Host() {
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

    @BeforeEach
    void setUp() throws IOException {
        LevelgenTestSupport.installGdx();
        assets = LevelgenTestSupport.copyDemo("demo-world-view", temp);
        panel = WorldPanel.open(assets.resolve("maps/castle.world"), null, temp, assets,
                new PreviewResolution(320, 180, 16f));
    }

    @AfterEach
    void tearDown() {
        panel.dispose();
        LevelgenTestSupport.clearGdx();
    }

    @Test
    void exitsAndDoorsAreTheRuntimesOwn() {
        panel.refresh(host);
        MapWorld world = panel.world();
        WorldGeometry g = panel.geometry();
        List<String> expected = new ArrayList<>();
        List<WorldRoom> rooms = world.rooms();
        for (int i = 0; i < rooms.size(); i++) {
            for (WorldExit e : world.exits(rooms.get(i))) {
                if (rooms.indexOf(e.to()) > i) {
                    expected.add(seg(WorldGeometry.segment(world, e)));
                }
            }
        }
        assertThat(g.exits).extracting(WorldPanelGeometryTest::seg).containsExactlyElementsOf(expected);
        assertThat(g.exits).extracting(WorldPanelGeometryTest::seg).containsExactly(
                "hall|gallery RIGHT 320,0-320,192", "gallery|tower RIGHT 960,0-960,192",
                "tower|garden RIGHT 1280,192-1280,384", "crypt|vault RIGHT 320,480-320,672");
        // every exit of the castle is open somewhere (its walls have a gap), inside the exit's stretch
        for (WorldGeometry.Segment exit : g.exits) {
            List<WorldGeometry.Segment> open = g.openings.stream()
                    .filter(o -> o.from().equals(exit.from()) && o.to().equals(exit.to())).toList();
            assertThat(open).as(seg(exit)).isNotEmpty();
            for (WorldGeometry.Segment o : open) {
                assertThat(o.y0()).isBetween(exit.y0(), exit.y1());
                assertThat(o.y1()).isBetween(exit.y0(), exit.y1());
                assertThat(o.y1() - o.y0()).isLessThan(exit.y1() - exit.y0());
            }
        }
        // doors: MapWorld.doors in world-file pixels, with their targets and arrivals
        List<String> doors = new ArrayList<>();
        for (WorldRoom r : rooms) {
            for (WorldDoor d : MapWorld.doors(r, panel.mapOf(r))) {
                Rectangle a = WorldGeometry.localToPixels(world, r, d.area());
                doors.add(r.name() + " -> " + d.target() + " " + rect(a));
            }
        }
        assertThat(g.doors).extracting(d -> d.room() + " -> " + d.target() + " " + rect(d.area()))
                .containsExactlyElementsOf(doors)
                .containsExactly("hall -> crypt 48,128 32x48", "crypt -> hall 48,608 32x48");
        assertThat(g.doors.get(0).arrival()).as("at crypt's door object").containsExactly(64f, 632f);
        assertThat(g.gates).extracting(m -> m.room() + " " + m.label() + " " + m.names() + " " + rect(m.area()))
                .containsExactly("tower \"red gate\" [key:red] 1264,192 16x192");
        assertThat(g.pickups).extracting(m -> m.room() + " " + m.names()).containsExactly("vault [key:red]");
        assertThat(WorldGeometry.colour("key:red")).isEqualTo(0xE04848);
    }

    @Test
    void movingTheTowerACellRightCutsItOffFromTheGallery() {
        panel.refresh(host);
        WorldChecks.Result before = panel.checkNow(host);
        assertThat(before.unreachable()).isEmpty();
        panel.document().move("tower", 1280, 0);
        panel.document().move("garden", 1600, 192);
        WorldChecks.Result after = panel.checkNow(host);
        assertThat(panel.geometry().exits).extracting(WorldPanelGeometryTest::seg)
                .noneMatch(s -> s.startsWith("gallery|tower"));
        assertThat(after.unreachable()).contains("tower", "garden");
        assertThat(after.problems()).extracting(WorldChecks.Problem::text)
                .contains("room \"tower\": no way in from the reached rooms");
        assertThat(after.problems()).filteredOn(p -> p.text().startsWith("room \"tower\""))
                .extracting(WorldChecks.Problem::room).containsExactly("tower");
        panel.document().undo();
        panel.document().undo();
        assertThat(panel.checkNow(host).unreachable()).isEmpty();
    }

    @Test
    void dragsSnapToTheCellGridOrWithAltToTheTile() {
        Map<String, int[]> from = new java.util.LinkedHashMap<>();
        from.put("tower", new int[] {960, 0});
        from.put("garden", new int[] {1280, 192});
        int[] cell = {320, 192};
        int[] tile = {16, 16};
        Map<String, int[]> cells = WorldPanel.dragged(from, "tower", 170f, -40f, cell, tile, false);
        assertThat(cells.get("tower")).containsExactly(1280, 0);
        assertThat(cells.get("garden")).as("keeps its offset").containsExactly(1600, 192);
        Map<String, int[]> tiles = WorldPanel.dragged(from, "tower", 170f, -40f, cell, tile, true);
        assertThat(tiles.get("tower")).containsExactly(1136, -32);
        assertThat(tiles.get("garden")).containsExactly(1456, 160);
        panel.refresh(host);
        assertThat(panel.cell()).as("320 x 180 in whole 16-pixel tiles").containsExactly(320, 192);
        assertThat(panel.cellAt(330f, 200f)).containsExactly(1, 1);
        assertThat(panel.rangeEmpty(0, 1, 1, 1)).as("between the hall and the crypt").isTrue();
        assertThat(panel.rangeEmpty(0, 0, 0, 0)).isFalse();
    }

    static String seg(WorldGeometry.Segment s) {
        return s.from() + "|" + s.to() + " " + s.side() + " " + (int) s.x0() + "," + (int) s.y0() + "-" + (int) s.x1()
                + "," + (int) s.y1();
    }

    static String rect(Rectangle r) {
        return Math.round(r.x) + "," + Math.round(r.y) + " " + Math.round(r.width) + "x" + Math.round(r.height);
    }
}
