package dev.ember2d.kit.procgen.paint;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TiledMapTileLayer;
import com.badlogic.gdx.maps.tiled.TiledMapTileSet;
import com.badlogic.gdx.maps.tiled.tiles.StaticTiledMapTile;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.ProcgenDataException;
import dev.ember2d.kit.procgen.ProcgenFixtures;
import dev.ember2d.kit.procgen.ProcgenKit;
import dev.ember2d.kit.procgen.RandomXS;
import dev.ember2d.kit.procgen.StepRegistry;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Painting: Wang corner and edge sets from TSX, bitmask tables, decoration, autotiling a map (F-040, I-1220). */
class PaintTest {

    /**
     * A corner set of two colours (1 dirt, 2 rock) with all 16 tiles: tile id = the rock corners as bits (top-right 1,
     * bottom-right 2, bottom-left 4, top-left 8), the way Tiled stores them (wangid: top, top-right, right,
     * bottom-right, bottom, bottom-left, left, top-left). Tile 0 has a second variant, 16, half as likely.
     */
    static String cornerTsx() {
        StringBuilder s = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<tileset name=\"t\" "
                + "tilewidth=\"16\" tileheight=\"16\" tilecount=\"17\" columns=\"17\">\n"
                + " <tile id=\"16\" probability=\"0.5\"/>\n <wangsets>\n"
                + "  <wangset name=\"ground\" type=\"corner\" tile=\"-1\">\n"
                + "   <wangcolor name=\"dirt\" color=\"#aa7700\" tile=\"-1\" probability=\"1\"/>\n"
                + "   <wangcolor name=\"rock\" color=\"#777777\" tile=\"-1\" probability=\"1\"/>\n");
        for (int id = 0; id <= 16; id++) {
            int bits = id == 16 ? 0 : id;
            int tr = (bits & 1) != 0 ? 2 : 1;
            int br = (bits & 2) != 0 ? 2 : 1;
            int bl = (bits & 4) != 0 ? 2 : 1;
            int tl = (bits & 8) != 0 ? 2 : 1;
            s.append("   <wangtile tileid=\"").append(id).append("\" wangid=\"0,").append(tr).append(",0,").append(br)
                    .append(",0,").append(bl).append(",0,").append(tl).append("\"/>\n");
        }
        return s.append("  </wangset>\n </wangsets>\n</tileset>\n").toString();
    }

    /** An edge set (1 grass, 2 path): tile id = the path edges as bits (top 1, right 2, bottom 4, left 8). */
    static String edgeTsx() {
        StringBuilder s = new StringBuilder("<tileset name=\"e\"><wangsets><wangset name=\"roads\" type=\"edge\">"
                + "<wangcolor name=\"grass\"/><wangcolor name=\"path\"/>");
        for (int id = 0; id < 16; id++) {
            int t = (id & 1) != 0 ? 2 : 1;
            int r = (id & 2) != 0 ? 2 : 1;
            int b = (id & 4) != 0 ? 2 : 1;
            int l = (id & 8) != 0 ? 2 : 1;
            s.append("<wangtile tileid=\"").append(id).append("\" wangid=\"").append(t).append(",0,").append(r)
                    .append(",0,").append(b).append(",0,").append(l).append(",0\"/>");
        }
        return s.append("</wangset></wangsets></tileset>").toString();
    }

    static int[] grid(String... rowsTopFirst) {
        int h = rowsTopFirst.length;
        int w = rowsTopFirst[0].length();
        int[] out = new int[w * h];
        for (int row = 0; row < h; row++) {
            for (int x = 0; x < w; x++) {
                char c = rowsTopFirst[row].charAt(x);
                out[(h - 1 - row) * w + x] = c == '.' ? 1 : c == '#' ? 2 : 0;
            }
        }
        return out;
    }

    @Test
    void cornerSetsPickTheTilesTiledWouldForTheCornerColours() {
        TerrainPainter p = TerrainPainter.fromWangSet(cornerTsx(), "ground", "t.tsx");
        assertThat(p.terrains()).containsExactly("dirt", "rock");
        int[] t = grid(
                ".....",
                ".....",
                "..#..",
                ".....",
                ".....");
        int[] out = new int[25];
        p.paint(t, 5, 5, 1, out, new RandomXS(1));
        assertThat(out[2 * 5 + 2] - 1).as("the rock cell: rock on every corner").isEqualTo(15);
        assertThat(out[2 * 5 + 3] - 1).as("right of it: its left corners touch rock").isEqualTo(8 + 4);
        assertThat(out[2 * 5 + 1] - 1).as("left of it").isEqualTo(1 + 2);
        assertThat(out[3 * 5 + 2] - 1).as("above it: its bottom corners").isEqualTo(2 + 4);
        assertThat(out[3 * 5 + 3] - 1).as("up and right: its bottom-left corner").isEqualTo(4);
        assertThat(out[1 * 5 + 1] - 1).as("down and left: its top-right corner").isEqualTo(1);
        assertThat(out[0] - 1).as("far away: plain dirt or its variant").isIn(0, 16);
    }

    @Test
    void variantsFollowTheirProbabilities() {
        TerrainPainter p = TerrainPainter.fromWangSet(cornerTsx(), "ground", "t.tsx");
        int[] t = new int[40 * 40];
        java.util.Arrays.fill(t, 1);
        int[] out = new int[t.length];
        p.paint(t, 40, 40, 1, out, new RandomXS(5));
        int variant = 0;
        for (int v : out) {
            variant += v - 1 == 16 ? 1 : 0;
        }
        assertThat(variant / (float) t.length).as("a third of the cells: 0.5 against 1").isBetween(0.28f, 0.39f);
    }

    @Test
    void edgeSetsJoinPathsToTheirNeighbours() {
        TerrainPainter p = TerrainPainter.fromWangSet(edgeTsx(), "roads", "e.tsx");
        int[] t = grid(
                ".....",
                "..#..",
                "..###",
                ".....");
        int[] out = new int[20];
        p.paint(t, 5, 4, 1, out, new RandomXS(1));
        assertThat(out[2 * 5 + 2] - 1).as("the top of the path: joins down").isEqualTo(4);
        assertThat(out[1 * 5 + 2] - 1).as("the bend: up and right").isEqualTo(1 + 2);
        assertThat(out[1 * 5 + 4] - 1).as("the end at the map's edge: left, and on past the edge").isEqualTo(8 + 2);
        assertThat(out[0] - 1).as("grass").isZero();
    }

    @Test
    void missingWangSetsAndPatternsAreReported() {
        ProcgenDataException e = catchThrowableOfType(ProcgenDataException.class,
                () -> TerrainPainter.fromWangSet(cornerTsx(), "walls", "t.tsx"));
        assertThat(e).hasMessageContaining("t.tsx").hasMessageContaining("no Wang set \"walls\"; sets: [ground]");
        String partial = cornerTsx().replaceAll("   <wangtile tileid=\"12\"[^\n]*\n", "");
        TerrainPainter p = TerrainPainter.fromWangSet(partial, "ground", "t.tsx");
        int[] out = new int[25];
        p.paint(grid(".....", ".....", "..#..", ".....", "....."), 5, 5, 1, out, new RandomXS(1));
        assertThat(out[2 * 5 + 3] - 1).as("no tile 12: the dirt's full tile").isIn(0, 16);
    }

    @Test
    void bitmaskTablesNeedEveryMaskOrAFill() {
        assertThat(TerrainPainter.blob47Masks()).hasSize(47);
        StringBuilder all = new StringBuilder("{\"version\": 1, \"layout\": \"wang16\", \"terrain\": \"wall\", "
                + "\"tiles\": {");
        for (int m = 0; m < 16; m++) {
            all.append(m == 0 ? "" : ", ").append('"').append(m).append("\": ").append(100 + m);
        }
        TerrainPainter p = TerrainPainter.fromBitmaskTable(new JsonReader().parse(all + "}}"), "w.json");
        int[] t = grid(
                ".....",
                ".###.",
                ".#...",
                ".....");
        for (int i = 0; i < t.length; i++) {
            t[i] = t[i] == 2 ? 1 : 0;
        }
        int[] out = new int[20];
        p.paint(t, 5, 4, 0, out, new RandomXS(1));
        assertThat(out[2 * 5 + 1]).as("the corner: east and south").isEqualTo(100 + 2 + 4);
        assertThat(out[2 * 5 + 2]).as("the middle: east and west").isEqualTo(100 + 2 + 8);
        assertThat(out[2 * 5 + 3]).as("the end: west").isEqualTo(100 + 8);
        assertThat(out[1 * 5 + 1]).as("the foot: north").isEqualTo(100 + 1);
        assertThat(out[0]).isZero();

        ProcgenDataException e = catchThrowableOfType(ProcgenDataException.class,
                () -> TerrainPainter.fromBitmaskTable(new JsonReader().parse(
                        "{\"layout\": \"blob47\", \"terrain\": \"wall\", \"tiles\": {\"255\": 1, \"x\": 2}}"), "b.json"));
        assertThat(e.problems()).anyMatch(s -> s.startsWith("tiles: 46 mask(s) missing and no \"fill\""))
                .contains("tiles.x: the key must be a mask number");
    }

    @Test
    void pipelinesPaintDecorateAndAutotile() {
        ProcgenFixtures.FakeAssets assets = new ProcgenFixtures.FakeAssets();
        assets.objects.put("tiles.tsx", cornerTsx());
        assets.put("levelgen/painted", """
                {"version": 1, "size": [20, 14], "kinds": ["empty", "floor", "wall"],
                 "steps": [{"step": "cave", "fill": 0.45},
                           {"step": "paint", "tileset": "tiles.tsx", "wangSet": "ground", "layer": "ground",
                            "terrains": {"floor": "dirt", "wall": "rock"}, "properties": {"renderLayer": "floor"}},
                           {"step": "decorate", "layer": "decor", "tiles": [90, 91], "on": "floor", "nextTo": "wall",
                            "chance": 0.5}]}
                """);
        StepRegistry steps = new StepRegistry();
        ProcgenKit.register(steps);
        GeneratedLevel level = new LevelGenerator(assets, steps).generate("levelgen/painted", 2L, null);
        var ground = level.layers().find("ground");
        var decor = level.layers().find("decor");
        Set<Integer> used = new HashSet<>();
        int decorated = 0;
        for (int y = 0; y < 14; y++) {
            for (int x = 0; x < 20; x++) {
                assertThat(ground.get(x, y)).isBetween(1, 17);
                used.add(ground.get(x, y));
                if (decor.get(x, y) != 0) {
                    decorated++;
                    assertThat(level.grid().get(x, y)).isEqualTo(1);
                }
            }
        }
        assertThat(used.size()).as("transitions, not just two tiles").isGreaterThan(5);
        assertThat(decorated).isPositive();
        assertThat(ground.properties.get("renderLayer")).isEqualTo("floor");

        assets.put("levelgen/badpaint", """
                {"version": 1, "size": [4, 4], "kinds": ["empty"], "steps": [{"step": "paint"},
                  {"step": "autotile", "layer": "x", "kinds": ["lava"], "table": "t"}]}
                """);
        ProcgenDataException e = catchThrowableOfType(ProcgenDataException.class,
                () -> new LevelGenerator(assets, steps).pipeline("levelgen/badpaint"));
        assertThat(e.problems()).contains("steps[0] (paint): needs \"layer\"",
                "steps[1] (autotile): kinds: unknown cell kind \"lava\"; kinds: [empty]");
    }

    @Test
    void handMadeMapsAutotileFromATerrainLayer() {
        TiledMap map = new TiledMap();
        TiledMapTileSet set = new TiledMapTileSet();
        for (int id = 1; id <= 20; id++) {
            StaticTiledMapTile tile = new StaticTiledMapTile(new TextureRegion());
            tile.setId(id);
            set.putTile(id, tile);
        }
        set.getTile(19).getProperties().put("terrain", "dirt");
        set.getTile(20).getProperties().put("terrain", "rock");
        map.getTileSets().addTileSet(set);
        TiledMapTileLayer terrain = new TiledMapTileLayer(3, 3, 16, 16);
        terrain.setName("terrain");
        for (int y = 0; y < 3; y++) {
            for (int x = 0; x < 3; x++) {
                TiledMapTileLayer.Cell cell = new TiledMapTileLayer.Cell();
                cell.setTile(set.getTile(x == 1 && y == 1 ? 20 : 19));
                terrain.setCell(x, y, cell);
            }
        }
        map.getLayers().add(terrain);
        TerrainPainter.fromWangSet(cornerTsx(), "ground", "t.tsx").autotile(map, "terrain", "ground", 1,
                new RandomXS(1));
        TiledMapTileLayer ground = (TiledMapTileLayer) map.getLayers().get("ground");
        assertThat(ground.getCell(1, 1).getTile().getId()).isEqualTo(16);   // local 15 + firstgid 1
        assertThat(ground.getCell(2, 1).getTile().getId()).isEqualTo(13);   // 12 + 1
        assertThat(terrain.isVisible()).isFalse();
    }
}
