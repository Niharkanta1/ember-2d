package dev.ember2d.kit.procgen.rooms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TiledMapTileLayer;
import com.badlogic.gdx.maps.tiled.tiles.StaticTiledMapTile;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.ProcgenFixtures;
import dev.ember2d.kit.procgen.ProcgenKit;
import dev.ember2d.kit.procgen.RandomXS;
import dev.ember2d.kit.procgen.StepRegistry;
import dev.ember2d.kit.procgen.build.TileLayers;
import dev.ember2d.kit.procgen.grid.IntGrid;
import dev.ember2d.kit.procgen.paint.TerrainPainter;
import org.junit.jupiter.api.Test;

/**
 * F-077 (I-1450): rooms with a {@code terrain} layer are read as cell kinds and the whole stitched level is painted in
 * one pass, so the level's terrain equals painting its kinds with the same table (no seams); without the parameter the
 * layer is pasted as before; a tile the table does not know is a data error naming the room, cell and GID.
 */
class TerrainStitchTest {

    /** The table's tiles are local ids 10 + mask; the tileset starts at global id 100. */
    static final int FIRST = 100;
    static final String TABLE;

    static {
        StringBuilder tiles = new StringBuilder();
        for (int m = 0; m < 16; m++) {
            tiles.append(m == 0 ? "" : ", ").append('"').append(m).append("\": ").append(10 + m);
        }
        TABLE = "{\"version\": 1, \"layout\": \"wang16\", \"terrain\": \"wall\", \"tiles\": {" + tiles + "}}";
    }

    /** A room whose walls ('#') are on a {@code terrain} layer (full wall tile) over floor. */
    static TiledMap terrainRoom(String tags, String[] rows, int wallGid, String... connectors) {
        String[] floor = new String[rows.length];
        for (int i = 0; i < rows.length; i++) {
            floor[i] = rows[i].replace('#', '.');
        }
        TiledMap map = RoomsTest.room(tags, floor, connectors);
        int h = rows.length;
        int w = rows[0].length();
        TiledMapTileLayer terrain = new TiledMapTileLayer(w, h, 16, 16);
        terrain.setName("terrain");
        terrain.getProperties().put("renderLayer", "walls");
        StaticTiledMapTile wall = new StaticTiledMapTile(new TextureRegion());
        wall.setId(wallGid);
        for (int row = 0; row < h; row++) {
            for (int x = 0; x < w; x++) {
                if (rows[row].charAt(x) == '#') {
                    TiledMapTileLayer.Cell cell = new TiledMapTileLayer.Cell();
                    cell.setTile(wall);
                    terrain.setCell(x, h - 1 - row, cell);
                }
            }
        }
        map.getLayers().add(terrain);
        return map;
    }

    static final int FULL = FIRST + 10 + 15;

    final ProcgenFixtures.FakeAssets assets = new ProcgenFixtures.FakeAssets();
    final LevelGenerator generator;

    TerrainStitchTest() {
        StepRegistry steps = new StepRegistry();
        ProcgenKit.register(steps);
        generator = new LevelGenerator(assets, steps);
        assets.objects.put("room.start", terrainRoom("start", RoomsTest.CROSS, FULL, RoomsTest.DOORS));
        assets.objects.put("room.exit", terrainRoom("exit", RoomsTest.CROSS, FULL, RoomsTest.DOORS));
        assets.objects.put("room.cross", terrainRoom("", RoomsTest.CROSS, FULL, RoomsTest.DOORS));
        assets.put("rooms/walls", """
                {"version": 1, "rooms": [{"map": "room.start", "max": 1}, {"map": "room.exit", "max": 1},
                  {"map": "room.cross"}]}
                """);
        assets.put("tiles/walls", TABLE);
        assets.put("levelgen/seamless", pipeline(", \"terrain\": {\"layer\": \"terrain\", \"table\": \"tiles/walls\", "
                + "\"firstgid\": " + FIRST + "}"));
        assets.put("levelgen/pasted", pipeline(""));
    }

    static String pipeline(String terrain) {
        return "{\"version\": 1, \"size\": [70, 50], \"kinds\": [\"empty\", \"floor\", \"wall\"], \"attempts\": 30, "
                + "\"steps\": [{\"step\": \"fill\", \"kind\": \"empty\"}, {\"step\": \"rooms_graph\", "
                + "\"rooms\": \"rooms/walls\", \"count\": 5, \"branches\": 1, \"corridor\": [2, 3]" + terrain + "}]}";
    }

    @Test
    void theStitchedTerrainEqualsPaintingTheWholeLevelsKinds() {
        TerrainPainter painter = TerrainPainter.fromBitmaskTable(new JsonReader().parse(TABLE), "tiles/walls.json");
        for (long seed = 0; seed < 20; seed++) {
            GeneratedLevel level = generator.generate("levelgen/seamless", seed, null);
            IntGrid g = level.grid();
            int[] terrain = new int[g.cells().length];
            for (int i = 0; i < terrain.length; i++) {
                terrain[i] = g.cells()[i] == 2 ? 1 : 0;
            }
            int[] expected = new int[terrain.length];
            painter.paint(terrain, g.width(), g.height(), FIRST, expected, new RandomXS(0));
            TileLayers.Layer layer = level.layers().find("terrain");
            assertThat(layer.properties.get("renderLayer")).isEqualTo("walls");
            int seams = 0;
            for (int y = 0; y < g.height(); y++) {
                for (int x = 0; x < g.width(); x++) {
                    assertThat(layer.get(x, y)).as("seed %d cell %d,%d", seed, x, y)
                            .isEqualTo(expected[y * g.width() + x]);
                    seams += layer.get(x, y) != 0 && layer.get(x, y) != FULL ? 1 : 0;
                }
            }
            assertThat(seams).as("edge tiles, not the pasted full tile").isPositive();
            RoomGraph graph = level.shared("rooms");
            RoomGraph.Node start = graph.start();
            assertThat(g.get(start.x, start.y)).as("a room's terrain wall is a wall cell").isEqualTo(2);
        }
    }

    @Test
    void withoutTheParameterTheTerrainLayerIsPastedAsBefore() {
        GeneratedLevel level = generator.generate("levelgen/pasted", 3, null);
        TileLayers.Layer layer = level.layers().find("terrain");
        IntGrid g = level.grid();
        boolean any = false;
        for (int y = 0; y < g.height(); y++) {
            for (int x = 0; x < g.width(); x++) {
                assertThat(layer.get(x, y)).isIn(0, FULL);
                any |= layer.get(x, y) == FULL;
            }
        }
        assertThat(any).isTrue();
    }

    @Test
    void aTerrainTileTheTableDoesNotKnowNamesTheRoomCellAndGid() {
        assets.objects.put("room.cross", terrainRoom("", RoomsTest.CROSS, 300, RoomsTest.DOORS));
        assets.generation++;
        Throwable e = catchThrowable(() -> generator.generate("levelgen/seamless", 1, null));
        assertThat(e).isNotNull();
        String all = messages(e);
        assertThat(all).contains("room.cross").contains("terrain cell").contains("tile 300")
                .contains("tiles/walls.json");
    }

    @Test
    void wangTilesAreReadBackAsTheTerrainTheyWerePaintedFor() {
        // a corner set with every combination of two colours: tile id = corners bitmask (1 = rock)
        StringBuilder tsx = new StringBuilder("<tileset name=\"t\" tilewidth=\"16\" tileheight=\"16\" tilecount=\"16\">"
                + "<wangsets><wangset name=\"walls\" type=\"corner\">"
                + "<wangcolor name=\"floor\"/><wangcolor name=\"wall\"/>");
        for (int m = 0; m < 16; m++) {
            int[] c = new int[8];
            for (int k = 0; k < 4; k++) {
                c[1 + 2 * k] = (m >> k & 1) == 1 ? 2 : 1;
            }
            StringBuilder id = new StringBuilder();
            for (int i = 0; i < 8; i++) {
                id.append(i == 0 ? "" : ",").append(c[i]);
            }
            tsx.append("<wangtile tileid=\"").append(m).append("\" wangid=\"").append(id).append("\"/>");
        }
        tsx.append("</wangset></wangsets></tileset>");
        TerrainPainter painter = TerrainPainter.fromWangSet(tsx.toString(), "walls", "t.tsx");
        assertThat(painter.terrainOfTile(0)).isEqualTo(1);
        assertThat(painter.terrainOfTile(15)).isEqualTo(2);
        assertThat(painter.terrainOfTile(3)).as("a floor cell beside walls").isEqualTo(1);
        assertThat(painter.terrainOfTile(99)).isZero();
        // blocks of 2 x 2 cells: painting then reading back gives the cells' terrains
        int w = 12;
        int h = 10;
        int[] terrain = new int[w * h];
        RandomXS rng = new RandomXS(7);
        for (int by = 0; by < h / 2; by++) {
            for (int bx = 0; bx < w / 2; bx++) {
                int t = rng.chance(0.4f) ? 2 : 1;
                for (int k = 0; k < 4; k++) {
                    terrain[(by * 2 + k / 2) * w + bx * 2 + k % 2] = t;
                }
            }
        }
        int[] out = new int[w * h];
        painter.paint(terrain, w, h, 1, out, rng);
        int same = 0;
        for (int i = 0; i < out.length; i++) {
            same += painter.terrainOfTile(out[i] - 1) == terrain[i] ? 1 : 0;
        }
        assertThat(same).as("floor cells between walls on three corners read back as wall at most")
                .isGreaterThan(out.length * 8 / 10);
        for (int i = 0; i < out.length; i++) {
            if (terrain[i] == 2) {
                assertThat(painter.terrainOfTile(out[i] - 1)).isEqualTo(2);
            }
        }
    }

    static String messages(Throwable e) {
        StringBuilder all = new StringBuilder();
        for (Throwable t = e; t != null; t = t.getCause()) {
            all.append(t.getMessage()).append('\n');
        }
        return all.toString();
    }
}
