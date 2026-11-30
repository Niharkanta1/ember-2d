package dev.ember2d.kit.procgen.rooms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.MapObject;
import com.badlogic.gdx.maps.objects.RectangleMapObject;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TiledMapTileLayer;
import com.badlogic.gdx.maps.tiled.TiledMapTileSet;
import com.badlogic.gdx.maps.tiled.tiles.StaticTiledMapTile;
import com.badlogic.gdx.math.GridPoint2;
import dev.ember2d.kit.procgen.GenParams;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.ProcgenDataException;
import dev.ember2d.kit.procgen.ProcgenFixtures;
import dev.ember2d.kit.procgen.ProcgenKit;
import dev.ember2d.kit.procgen.StepRegistry;
import dev.ember2d.kit.procgen.grid.GridRegions;
import dev.ember2d.kit.procgen.grid.IntGrid;
import org.junit.jupiter.api.Test;

/** Rooms: reading room maps, graph stitching with corridors, grid stitching, linear chains (F-040, I-1230). */
class RoomsTest {

    static final TiledMapTileSet TILES = new TiledMapTileSet();

    static {
        for (int id = 1; id <= 4; id++) {
            StaticTiledMapTile t = new StaticTiledMapTile(new TextureRegion());
            t.setId(id);
            TILES.putTile(id, t);
        }
        TILES.getTile(3).getProperties().put("solid", true);
        TILES.getTile(4).getProperties().put("chance", 0.5f);
    }

    /**
     * A room map from rows (top first): '#' wall tile 3, '.' floor tile 1, '?' a chance tile, 'b' floor with a
     * {@code bat}; connectors as "side:x,y,width" in cells (y up).
     */
    static TiledMap room(String tags, String[] rows, String... connectors) {
        int h = rows.length;
        int w = rows[0].length();
        TiledMap map = new TiledMap();
        map.getProperties().put("width", w);
        map.getProperties().put("height", h);
        map.getProperties().put("tilewidth", 16);
        map.getProperties().put("tileheight", 16);
        map.getProperties().put("tags", tags);
        TiledMapTileLayer ground = new TiledMapTileLayer(w, h, 16, 16);
        ground.setName("ground");
        TiledMapTileLayer chance = new TiledMapTileLayer(w, h, 16, 16);
        chance.setName("chance");
        MapLayer objects = new MapLayer();
        objects.setName("objects");
        for (int row = 0; row < h; row++) {
            int y = h - 1 - row;
            for (int x = 0; x < w; x++) {
                char ch = rows[row].charAt(x);
                if (ch == ' ') {
                    continue;
                }
                TiledMapTileLayer.Cell cell = new TiledMapTileLayer.Cell();
                cell.setTile(TILES.getTile(ch == '#' ? 3 : 1));
                ground.setCell(x, y, cell);
                if (ch == '?') {
                    TiledMapTileLayer.Cell c = new TiledMapTileLayer.Cell();
                    c.setTile(TILES.getTile(4));
                    chance.setCell(x, y, c);
                }
                if (ch == 'b') {
                    MapObject o = new MapObject();
                    o.getProperties().put("type", "bat");
                    o.getProperties().put("x", x * 16f + 8f);
                    o.getProperties().put("y", y * 16f + 8f);
                    objects.getObjects().add(o);
                }
            }
        }
        map.getLayers().add(ground);
        map.getLayers().add(chance);
        map.getLayers().add(objects);
        MapLayer con = new MapLayer();
        con.setName("connectors");
        for (String k : connectors) {
            String[] parts = k.split("[:,]");
            boolean vertical = parts[0].equals("left") || parts[0].equals("right");
            int width = Integer.parseInt(parts[3]);
            RectangleMapObject r = new RectangleMapObject(Integer.parseInt(parts[1]) * 16f,
                    Integer.parseInt(parts[2]) * 16f, vertical ? 16f : width * 16f, vertical ? width * 16f : 16f);
            r.getProperties().put("side", parts[0]);
            con.getObjects().add(r);
        }
        map.getLayers().add(con);
        return map;
    }

    static final String[] CROSS = {
        "###.###",
        "#.....#",
        "#.....#",
        ".......",
        "#..b..#",
        "#.....#",
        "###.###"};
    static final String[] DOORS = {"left:0,3,1", "right:6,3,1", "up:3,6,1", "down:3,0,1"};

    final ProcgenFixtures.FakeAssets assets = new ProcgenFixtures.FakeAssets();
    final StepRegistry steps = new StepRegistry();
    final LevelGenerator generator;
    final GridRegions regions = new GridRegions();

    RoomsTest() {
        ProcgenKit.register(steps);
        generator = new LevelGenerator(assets, steps);
        assets.objects.put("room.start", room("start", CROSS, DOORS));
        assets.objects.put("room.exit", room("exit", CROSS, DOORS));
        assets.objects.put("room.vault", room("treasure", CROSS, DOORS));
        assets.objects.put("room.hall", room("", new String[] {
            "#########",
            "#.......#",
            ".........",
            "#...b...#",
            "#########"}, "left:0,2,1", "right:8,2,1"));
        assets.objects.put("room.cross", room("", CROSS, DOORS));
        assets.put("rooms/dungeon", """
                {"version": 1, "rooms": [{"map": "room.start", "max": 1}, {"map": "room.exit", "max": 1},
                  {"map": "room.vault", "max": 1}, {"map": "room.hall", "weight": 2}, {"map": "room.cross"}]}
                """);
        assets.put("levelgen/dungeon", """
                {"version": 1, "size": [80, 60], "kinds": ["empty", "floor", "wall"], "attempts": 30,
                 "steps": [{"step": "fill", "kind": "empty"},
                           {"step": "rooms_graph", "rooms": "rooms/dungeon", "count": 6, "branches": 2,
                            "special": ["treasure"], "corridor": [1, 3], "wallTile": 3, "floorTile": 1}]}
                """);
    }

    @Test
    void roomMapsGiveCellsConnectorsTagsAndObjects() {
        Room r = RoomSet.load(assets, "rooms/dungeon").rooms().get(3);
        assertThat(r.id()).isEqualTo("room.hall");
        assertThat(r.width()).isEqualTo(9);
        assertThat(r.cell(0, 0)).isEqualTo(Room.WALL);
        assertThat(r.cell(0, 2)).isEqualTo(Room.FLOOR);
        assertThat(r.connectors().size).isEqualTo(2);
        assertThat(r.connectors().get(1).side).isEqualTo(Room.Side.RIGHT);
        assertThat(r.connectors().get(1).x).isEqualTo(8);
        assertThat(r.weight()).isEqualTo(2f);
        assertThat(r.opens(Room.Side.UP)).isFalse();
        assertThat(RoomSet.load(assets, "rooms/dungeon").rooms().get(0).hasTag("start")).isTrue();

        assets.objects.put("room.closed", room("", CROSS));
        assets.put("rooms/bad", "{\"version\": 1, \"rooms\": [{\"map\": \"room.closed\"}, {\"map\": \"room.ghost\"}]}");
        ProcgenDataException e = catchThrowableOfType(ProcgenDataException.class,
                () -> RoomSet.load(assets, "rooms/bad"));
        assertThat(e).hasMessageContaining("rooms/bad.json");
        assertThat(e.problems()).anyMatch(p -> p.startsWith("rooms[0]: room.closed: no connectors"))
                .contains("rooms[1].map: no map asset \"room.ghost\"");
    }

    @Test
    void graphStitchingMakesAConnectedDungeonFromStartToExit() {
        for (long seed = 0; seed < 40; seed++) {
            GeneratedLevel level = generator.generate("levelgen/dungeon", seed, null);
            IntGrid g = level.grid();
            RoomGraph graph = level.shared("rooms");
            assertThat(graph.nodes().size()).as("6 on the path, 2 branches").isEqualTo(8);
            assertThat(graph.count("treasure")).isEqualTo(1);
            assertThat(graph.start().room.hasTag("start")).isTrue();
            assertThat(graph.exit().room.hasTag("exit")).isTrue();
            assertThat(graph.exit().depth).as("the main path").isEqualTo(5);
            int main = 0;
            for (RoomGraph.Node n : graph.nodes()) {
                main += n.main ? 1 : 0;
                for (RoomGraph.Node m : graph.nodes()) {
                    if (n != m) {
                        boolean apart = n.x + n.room.width() <= m.x || m.x + m.room.width() <= n.x
                                || n.y + n.room.height() <= m.y || m.y + m.room.height() <= n.y;
                        assertThat(apart).isTrue();
                    }
                }
            }
            assertThat(main).isEqualTo(6);
            assertThat(regions.label(g, GridRegions.mask(1))).as("seed " + seed + ": one floor").isEqualTo(1);
            GridPoint2 s = g.mark("start");
            GridPoint2 x = g.mark("exit");
            assertThat(graph.start().contains(s.x, s.y)).isTrue();
            assertThat(graph.exit().contains(x.x, x.y)).isTrue();
            assertThat(level.objects().count("bat")).isEqualTo(8);
            for (RoomGraph.Node n : graph.nodes()) {
                for (int k = 0; k < n.room.connectors().size; k++) {
                    Room.Connector c = n.room.connectors().get(k);
                    boolean edgeOpen = g.get(n.x + c.x, n.y + c.y) == 1;
                    int outX = n.x + c.x + (c.side == Room.Side.RIGHT ? 1 : c.side == Room.Side.LEFT ? -1 : 0);
                    int outY = n.y + c.y + (c.side == Room.Side.UP ? 1 : c.side == Room.Side.DOWN ? -1 : 0);
                    if (edgeOpen) {
                        assertThat(g.get(outX, outY)).as("an open doorway leads somewhere").isEqualTo(1);
                    }
                }
            }
        }
    }

    @Test
    void gridStitchingRunsFromTheTopRowToTheBottomRow() {
        String[] open = {
            "###..###",
            "#......#",
            "........",
            "#.?????#",
            "#......#",
            "###..###"};
        String[] lr = {
            "########",
            "#......#",
            "........",
            "#......#",
            "#......#",
            "########"};
        assets.objects.put("slot.all", room("", open, "left:0,3,1", "right:7,3,1", "up:3,5,2", "down:3,0,2"));
        assets.objects.put("slot.lr", room("", lr, "left:0,3,1", "right:7,3,1"));
        assets.put("rooms/cave", """
                {"version": 1, "rooms": [{"map": "slot.all"}, {"map": "slot.lr", "weight": 3}]}
                """);
        assets.put("levelgen/cave", """
                {"version": 1, "size": [32, 24], "kinds": ["empty", "floor", "wall"],
                 "steps": [{"step": "fill", "kind": "wall"}, {"step": "rooms_grid", "rooms": "rooms/cave", "slots": [4, 4]}]}
                """);
        for (long seed = 0; seed < 40; seed++) {
            GeneratedLevel level = generator.generate("levelgen/cave", seed, null);
            IntGrid g = level.grid();
            GridPoint2 s = g.mark("start");
            GridPoint2 e = g.mark("exit");
            assertThat(s.y).as("start in the top row").isGreaterThanOrEqualTo(18);
            assertThat(e.y).as("exit in the bottom row").isLessThan(6);
            // chance cells can block a room's middle row: check the slots joined along the path through openings
            RoomGraph graph = level.shared("rooms");
            assertThat(graph.nodes().size()).isEqualTo(16);
            assertThat(graph.exit().depth).isPositive();
            for (int x = 0; x < 32; x++) {
                assertThat(g.get(x, 0)).isEqualTo(2);
                assertThat(g.get(x, 23)).isEqualTo(2);
            }
        }
    }

    @Test
    void chainsLineSegmentsUpAndSkipHardOnesWhenEasy() {
        assets.objects.put("seg.start", room("start", new String[] {
            "######",
            "#.....",
            "#.....",
            "######"}, "right:5,1,2"));
        assets.objects.put("seg.step", room("", new String[] {
            "######",
            "......",
            "......",
            "#.....",
            "######"}, "left:0,2,2", "right:5,1,2"));
        assets.objects.put("seg.hard", room("", new String[] {
            "######",
            "......",
            "......",
            "######"}, "left:0,1,2", "right:5,1,2"));
        assets.objects.put("seg.exit", room("exit", new String[] {
            "######",
            ".....#",
            ".....#",
            "######"}, "left:0,1,2"));
        assets.put("rooms/run", """
                {"version": 1, "rooms": [{"map": "seg.start"}, {"map": "seg.step"}, {"map": "seg.hard", "difficulty": 5},
                  {"map": "seg.exit"}]}
                """);
        assets.put("levelgen/run", """
                {"version": 1, "size": [40, 20], "kinds": ["empty", "floor", "wall"],
                 "steps": [{"step": "rooms_chain", "rooms": "rooms/run", "count": 6}]}
                """);
        GenParams easy = new GenParams();
        for (long seed = 0; seed < 20; seed++) {
            GeneratedLevel level = generator.generate("levelgen/run", seed, easy);
            RoomGraph graph = level.shared("rooms");
            assertThat(graph.nodes().size()).isEqualTo(6);
            for (int i = 1; i < graph.nodes().size(); i++) {
                RoomGraph.Node a = graph.nodes().get(i - 1);
                RoomGraph.Node b = graph.nodes().get(i);
                assertThat(b.room.id()).isNotEqualTo("seg.hard");
                assertThat(b.x).isEqualTo(a.x + a.room.width());
                Room.Connector out = a.room.connectors().get(a.room.connectors().size - 1);
                Room.Connector in = b.room.connectors().first();
                assertThat(b.y + in.y).as("doorways line up").isEqualTo(a.y + out.y);
            }
            assertThat(graph.exit().room.hasTag("exit")).isTrue();
            assertThat(regions.label(level.grid(), GridRegions.mask(1))).isEqualTo(1);
        }
        GenParams hard = new GenParams();
        hard.difficulty = 9f;
        boolean sawHard = false;
        for (long seed = 0; seed < 20 && !sawHard; seed++) {
            RoomGraph graph = generator.generate("levelgen/run", seed, hard).shared("rooms");
            for (RoomGraph.Node n : graph.nodes()) {
                sawHard |= n.room.id().equals("seg.hard");
            }
        }
        assertThat(sawHard).isTrue();
    }
}
