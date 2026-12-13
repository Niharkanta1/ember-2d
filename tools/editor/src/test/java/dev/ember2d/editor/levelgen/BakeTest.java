package dev.ember2d.editor.levelgen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.assets.loaders.resolvers.AbsoluteFileHandleResolver;
import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.MapObject;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TiledMapTileLayer;
import com.badlogic.gdx.maps.tiled.TmxMapLoader;
import dev.ember2d.editor.map.MapFiles;
import dev.ember2d.editor.project.GameManifest;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.build.Checksum;
import dev.ember2d.kit.procgen.build.TileLayers;
import dev.ember2d.kit.procgen.rooms.Room;
import dev.ember2d.kit.procgen.state.LevelExport;
import dev.ember2d.tools.assets.ManifestTool;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * F-076 (I-1440): Bake to Map writes the preview's level as a Tiled map that passes the Map tab's round-trip gate,
 * refers to the project's TSX files, records its source, loads with the same tiles and objects, gets a manifest entry,
 * and asks before replacing a map with other content. Demos cannot bake.
 */
class BakeTest {

    @TempDir
    Path temp;
    private GraphPreview preview;
    private TiledMap loaded;

    @BeforeEach
    void setUp() {
        LevelgenTestSupport.installGdx();
    }

    @AfterEach
    void tearDown() {
        if (loaded != null) {
            loaded.dispose();
        }
        if (preview != null) {
            preview.dispose();
        }
        LevelgenTestSupport.clearGdx();
    }

    @Test
    void aBakedMapIsTheLevelAsAnOrdinaryTiledMap() throws IOException {
        Path assets = LevelgenTestSupport.copyDemo("demo-level-graphs", temp);
        GameManifest manifest = GameManifest.read(assets.resolve("manifest.json"));
        Path graph = assets.resolve("levelgen/flooded_dungeon.graph.json");
        GraphDocument doc = GraphDocument.load(graph);
        preview = new GraphPreview(() -> manifest);
        preview.request(doc, 42L, Map.of("rooms", "6"), 0L);
        preview.finishNow();
        GraphPreview.Result r = preview.result();
        GeneratedLevel level = r.level();

        assertThat(Bake.defaultName(graph, 42L)).isEqualTo("flooded_dungeon_2A");
        Bake.Plan plan = Bake.planMap(manifest, level, r.params(), "flooded_dungeon_2A");
        assertThat(plan.exists()).isFalse();
        Bake.write(plan);
        Path file = assets.resolve("maps/flooded_dungeon_2A.tmx");
        assertThat(file).exists();
        assertThat(MapFiles.roundTripProblems(file)).as("the Map tab's round-trip gate").isEmpty();
        String text = Files.readString(file, StandardCharsets.UTF_8);
        assertThat(text).contains("source=\"dungeon.tsx\"", "source=\"water.tsx\"")
                .doesNotContain("<image");   // the project's tilesets, not copies
        assertThat(text).contains("name=\"" + LevelExport.SOURCE + "\" value=\"levelgen/flooded_dungeon\"",
                "name=\"" + LevelExport.SEED + "\" value=\"000000000000002a\"",
                "name=\"" + LevelExport.CHECKSUM + "\" value=\"" + Checksum.hex(level.checksum()) + "\"",
                "name=\"" + LevelExport.PARAM + "rooms\" value=\"6\"");

        loaded = new TmxMapLoader(new AbsoluteFileHandleResolver()).load(file.toString());
        int w = level.grid().width();
        int h = level.grid().height();
        int objects = 0;
        for (MapLayer layer : loaded.getLayers()) {
            if (layer instanceof TiledMapTileLayer tiles) {
                TileLayers.Layer painted = level.layers().find(layer.getName());
                assertThat(painted).as(layer.getName()).isNotNull();
                for (int y = 0; y < h; y++) {
                    for (int x = 0; x < w; x++) {
                        TiledMapTileLayer.Cell cell = tiles.getCell(x, y);
                        int gid = cell == null || cell.getTile() == null ? 0 : cell.getTile().getId();
                        assertThat(gid).as(layer.getName() + " " + x + "," + y).isEqualTo(painted.get(x, y));
                    }
                }
            } else {
                for (MapObject ignored : layer.getObjects()) {
                    objects++;
                }
            }
        }
        assertThat(objects).isEqualTo(level.objects().size());

        GameManifest updated = GameManifest.read(assets.resolve("manifest.json"));
        assertThat(updated.entries()).noneMatch(e -> e.path().equals("maps/flooded_dungeon_2A.tmx"));
        ManifestTool.update(assets, false);   // what the editor's Update Manifest runs after a bake
        updated = GameManifest.read(assets.resolve("manifest.json"));
        assertThat(updated.entries()).anyMatch(e -> e.path().equals("maps/flooded_dungeon_2A.tmx")
                && e.type().equals("map"));

        // baking the same level again replaces nothing new; an edited map is not replaced without asking
        assertThat(Bake.planMap(manifest, level, r.params(), "flooded_dungeon_2A").replacesOther()).isFalse();
        Files.writeString(file, text.replace("</map>", "<!-- a secret room -->\n</map>"), StandardCharsets.UTF_8);
        Bake.Plan again = Bake.planMap(manifest, level, r.params(), "flooded_dungeon_2A");
        assertThat(again.exists()).isTrue();
        assertThat(again.replacesOther()).isTrue();
        assertThat(Files.list(assets.resolve("maps")).map(p -> p.getFileName().toString()))
                .noneMatch(n -> n.contains("bake-check"));
        assertThatThrownBy(() -> Bake.planMap(manifest, level, r.params(), "../escape"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theTabBakesThroughItsHostAndAsksBeforeReplacing() throws IOException {
        Path assets = LevelgenTestSupport.copyDemo("demo-level-graphs", temp);
        GameManifest manifest = GameManifest.read(assets.resolve("manifest.json"));
        Path[] baked = new Path[1];
        LevelGraphPanel.Host host = new LevelGraphPanel.Host() {
            @Override
            public GameManifest manifest() {
                return manifest;
            }

            @Override
            public void baked(Path file) {
                baked[0] = file;
            }
        };
        LevelGraphPanel panel = LevelGraphPanel.open(assets.resolve("levelgen/dungeon_graph.graph.json"), null);
        try {
            GraphPreview pv = panel.preview(host::manifest);
            panel.requestPreview(0L);
            pv.finishNow();
            assertThat(panel.bakeBlockedReason(pv)).isNull();
            assertThat(panel.bake(host, pv, "level_one")).isNull();
            assertThat(baked[0]).isEqualTo(assets.resolve("maps/level_one.tmx").toAbsolutePath().normalize());
            Files.writeString(baked[0], "edited", StandardCharsets.UTF_8);
            baked[0] = null;
            assertThat(panel.bake(host, pv, "level_one")).isNull();
            assertThat(panel.pendingBake()).as("asks before replacing an edited map").isNotNull();
            assertThat(baked[0]).isNull();
            assertThat(panel.writeBake(host, panel.pendingBake())).isNull();
            assertThat(baked[0]).isNotNull();
            assertThat(Files.readString(baked[0], StandardCharsets.UTF_8)).startsWith("<?xml");
        } finally {
            panel.dispose();
        }
        LevelGraphPanel demo = LevelGraphPanel.open(assets.resolve("levelgen/dungeon_graph.graph.json"),
                "Built-in demo: not saved");
        try {
            GraphPreview pv = demo.preview(host::manifest);
            demo.requestPreview(0L);
            pv.finishNow();
            assertThat(demo.bakeBlockedReason(pv)).contains("demos");
        } finally {
            demo.dispose();
        }
    }

    /** A small room graph: a hall through a 9x7 room, painted with the dungeon tiles, connectors at both ends. */
    static final String ROOM_GRAPH = """
            {"version": 1, "size": [9, 7], "tileSize": 16, "kinds": ["empty", "floor", "wall"],
             "tiles": "map.tiles_dungeon", "room": {"weight": 2, "difficulty": 0.5},
             "nodes": [
              {"id": "walls", "type": "fill", "kind": "wall"},
              {"id": "hall", "type": "rect", "in": "walls", "x": 0, "y": 2, "w": 9, "h": 3, "kind": "floor"},
              {"id": "floor", "type": "tiles", "in": "hall", "layer": "floor", "tiles": {"floor": 13, "wall": 13}},
              {"id": "wallTiles", "type": "tiles", "in": "floor", "layer": "walls", "tiles": {"wall": [43, 44]}},
              {"id": "doors", "type": "connectors", "in": "wallTiles", "width": [3, 3], "sides": ["left", "right"]},
              {"id": "out", "type": "output", "in": "doors"}]}
            """;

    @Test
    void bakeToRoomWritesRoomsThatARoomSetStitches() throws IOException {
        Path assets = LevelgenTestSupport.copyDemo("demo-level-graphs", temp);
        Path graph = assets.resolve("levelgen/hall_room.graph.json");
        Files.writeString(graph, ROOM_GRAPH, StandardCharsets.UTF_8);
        Files.writeString(assets.resolve("rooms/baked.rooms.json"), RoomSetDocument.emptySet(),
                StandardCharsets.UTF_8);
        ManifestTool.update(assets, false);
        GameManifest manifest = GameManifest.read(assets.resolve("manifest.json"));
        List<Path> written = new ArrayList<>();
        Path[] set = new Path[1];
        LevelGraphPanel.Host host = new LevelGraphPanel.Host() {
            @Override
            public GameManifest manifest() {
                return manifest;
            }

            @Override
            public void bakedRooms(List<Path> files, Path roomSet) {
                written.addAll(files);
                set[0] = roomSet;
            }
        };
        LevelGraphPanel panel = LevelGraphPanel.open(graph, null);
        try {
            GraphPreview pv = panel.preview(host::manifest);
            panel.requestPreview(0L);
            pv.finishNow();
            assertThat(pv.problem()).isNull();
            assertThat(panel.roomBakeBlockedReason(pv)).isNull();
            Path setFile = assets.resolve("rooms/baked.rooms.json");
            assertThat(panel.bakeRooms(host, pv, "hall_room", 3, setFile)).isNull();
        } finally {
            panel.dispose();
        }
        assertThat(written).extracting(p -> p.getFileName().toString())
                .containsExactly("hall_room_1.tmx", "hall_room_2.tmx", "hall_room_3.tmx");
        for (Path room : written) {
            assertThat(MapFiles.roundTripProblems(room)).as(room.getFileName().toString()).isEmpty();
            String text = Files.readString(room, StandardCharsets.UTF_8);
            assertThat(text).contains("source=\"../maps/dungeon.tsx\"", "<property name=\"difficulty\" value=\"0.5\"/>",
                    "<property name=\"weight\" value=\"2\"/>", "name=\"connectors\"");
            try (TiledMapHolder map = new TiledMapHolder(room)) {
                List<String> problems = new ArrayList<>();
                Room r = Room.fromMap(map.map, "room", problems);
                assertThat(problems).isEmpty();
                assertThat(r.opens(Room.Side.LEFT)).isTrue();
                assertThat(r.opens(Room.Side.RIGHT)).isTrue();
                assertThat(r.connectors()).allMatch(c -> c.width == 3);
                assertThat(r.tags()).as("middle rooms of rooms_graph are untagged").isEmpty();
            }
        }

        // what the editor does next: the IDs Update Manifest gives, added to the room set
        List<String> ids = Bake.manifestIds(manifest, written);
        assertThat(ids).containsExactly("map.hall_room_1", "map.hall_room_2", "map.hall_room_3");
        RoomSetDocument doc = RoomSetDocument.load(set[0]);
        assertThat(Bake.addToRoomSet(doc, ids)).isEqualTo(3);
        assertThat(Bake.addToRoomSet(doc, ids)).isZero();
        doc.setOverride(0, "tags", "start");   // rooms_graph needs a start and an exit
        doc.setOverride(0, "max", "1");
        doc.setOverride(2, "tags", "exit");
        doc.setOverride(2, "max", "1");
        doc.save();
        ManifestTool.update(assets, false);
        GameManifest updated = GameManifest.read(assets.resolve("manifest.json"));
        for (String id : ids) {
            assertThat(updated.entry(id)).as(id).isNotNull();
        }

        // a level from the baked rooms: stitched the same way twice
        String setId = updated.entries().stream().filter(e -> e.path().equals("rooms/baked.rooms.json"))
                .findFirst().orElseThrow().id();
        Path stitch = assets.resolve("levelgen/baked_halls.graph.json");
        Files.writeString(stitch, """
                {"version": 1, "size": [80, 40], "tileSize": 16, "kinds": ["empty", "floor", "wall"],
                 "tiles": "map.tiles_dungeon",
                 "nodes": [
                  {"id": "walls", "type": "fill", "kind": "wall"},
                  {"id": "rooms", "type": "rooms_graph", "in": "walls", "rooms": "%s", "count": 3,
                   "branches": 0, "corridor": [2, 4], "floorTile": 13, "wallTile": 43, "floorLayer": "floor",
                   "wallLayer": "walls"},
                  {"id": "out", "type": "output", "in": "rooms"}]}
                """.formatted(setId), StandardCharsets.UTF_8);
        long[] checksums = new long[2];
        for (int i = 0; i < 2; i++) {
            GraphPreview stitched = new GraphPreview(() -> updated);
            try {
                stitched.request(GraphDocument.load(stitch), 7L, Map.of(), 0L);
                stitched.finishNow();
                assertThat(stitched.problem()).isNull();
                checksums[i] = stitched.result().checksum();
            } finally {
                stitched.dispose();
            }
        }
        assertThat(checksums[0]).isEqualTo(checksums[1]);
    }

    @Test
    void bakeToRoomNeedsAConnectorsNode() throws IOException {
        Path assets = LevelgenTestSupport.copyDemo("demo-level-graphs", temp);
        GameManifest manifest = GameManifest.read(assets.resolve("manifest.json"));
        LevelGraphPanel panel = LevelGraphPanel.open(assets.resolve("levelgen/dungeon_graph.graph.json"), null);
        try {
            GraphPreview pv = panel.preview(() -> manifest);
            panel.requestPreview(0L);
            pv.finishNow();
            assertThat(panel.bakeBlockedReason(pv)).isNull();
            assertThat(panel.roomBakeBlockedReason(pv)).contains("connectors");
        } finally {
            panel.dispose();
        }
    }

    /** Loads a TMX with its TSX files (disposed after). */
    private static final class TiledMapHolder implements AutoCloseable {
        final TiledMap map;

        TiledMapHolder(Path file) {
            map = new TmxMapLoader(new AbsoluteFileHandleResolver()).load(file.toString());
        }

        @Override
        public void close() {
            map.dispose();
        }
    }
}
