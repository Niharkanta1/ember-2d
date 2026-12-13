package dev.ember2d.kit.procgen.rooms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TiledMapTileSet;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.ProcgenDataException;
import dev.ember2d.kit.procgen.ProcgenFixtures;
import dev.ember2d.kit.procgen.ProcgenKit;
import dev.ember2d.kit.procgen.StepRegistry;
import dev.ember2d.kit.procgen.state.LevelExport;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * F-077 (I-1450): a level can use several tilesets: room maps may use any of the tile source map's tilesets (same name,
 * first global id and image); a room tileset that is not one of them is a data error naming both; the export writes
 * every tileset.
 */
class TilesetMatchTest {

    static TiledMapTileSet tileset(String name, int firstGid, String image) {
        TiledMapTileSet set = new TiledMapTileSet();
        set.setName(name);
        set.getProperties().put("firstgid", firstGid);
        set.getProperties().put("imagesource", image);
        return set;
    }

    static TiledMap withTilesets(TiledMap map, TiledMapTileSet... sets) {
        for (TiledMapTileSet s : sets) {
            map.getTileSets().addTileSet(s);
        }
        return map;
    }

    final ProcgenFixtures.FakeAssets assets = new ProcgenFixtures.FakeAssets();
    final LevelGenerator generator;

    TilesetMatchTest() {
        StepRegistry steps = new StepRegistry();
        ProcgenKit.register(steps);
        generator = new LevelGenerator(assets, steps);
        assets.objects.put("map.tiles", withTilesets(new TiledMap(), tileset("dungeon", 1, "dungeon.png"),
                tileset("water", 65, "water.png")));
        assets.objects.put("room.start", withTilesets(RoomsTest.room("start", RoomsTest.CROSS, RoomsTest.DOORS),
                tileset("dungeon", 1, "dungeon.png")));
        assets.objects.put("room.exit", withTilesets(RoomsTest.room("exit", RoomsTest.CROSS, RoomsTest.DOORS),
                tileset("dungeon", 1, "dungeon.png"), tileset("water", 65, "water.png")));
        assets.objects.put("room.pool", withTilesets(RoomsTest.room("", RoomsTest.CROSS, RoomsTest.DOORS),
                tileset("dungeon", 1, "dungeon.png"), tileset("water", 65, "water.png")));
        assets.put("rooms/mixed", """
                {"version": 1, "rooms": [{"map": "room.start", "max": 1}, {"map": "room.exit", "max": 1},
                  {"map": "room.pool"}]}
                """);
        assets.put("levelgen/mixed", """
                {"version": 1, "size": [60, 40], "kinds": ["empty", "floor", "wall"], "tiles": "map.tiles",
                 "attempts": 30,
                 "steps": [{"step": "fill", "kind": "empty"},
                           {"step": "rooms_graph", "rooms": "rooms/mixed", "count": 4, "branches": 0}]}
                """);
    }

    @Test
    void roomsMayUseAnyOfTheSourcesTilesets() {
        GeneratedLevel level = generator.generate("levelgen/mixed", 2, null);
        assertThat(level.tilesId()).isEqualTo("map.tiles");
        String tmx = LevelExport.tmx(level, List.of(new LevelExport.Tileset(1, "../tiles/dungeon.tsx"),
                new LevelExport.Tileset(65, "../tiles/water.tsx")), null);
        assertThat(tmx).contains("<tileset firstgid=\"1\" source=\"../tiles/dungeon.tsx\"/>")
                .contains("<tileset firstgid=\"65\" source=\"../tiles/water.tsx\"/>");
        assertThat(RoomSet.load(assets, "rooms/mixed").rooms().get(2).tilesets())
                .containsExactly(new Room.TilesetRef("dungeon", 1, "dungeon.png"),
                        new Room.TilesetRef("water", 65, "water.png"));
    }

    @Test
    void aRoomTilesetThatIsNotTheSourcesNamesBoth() {
        assets.objects.put("room.pool", withTilesets(RoomsTest.room("", RoomsTest.CROSS, RoomsTest.DOORS),
                tileset("dungeon", 1, "dungeon.png"), tileset("water", 70, "water.png")));
        ProcgenDataException e = catchThrowableOfType(ProcgenDataException.class,
                () -> generator.generate("levelgen/mixed", 2, null));
        assertThat(e).hasMessageContaining("rooms/mixed.json");
        assertThat(e.problems()).singleElement().asString()
                .contains("room.pool: tileset \"water\" (first GID 70, image water.png)")
                .contains("\"water\" (first GID 65, image water.png)").contains("map.tiles");
    }
}
