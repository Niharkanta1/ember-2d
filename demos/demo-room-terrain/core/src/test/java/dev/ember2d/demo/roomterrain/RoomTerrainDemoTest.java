package dev.ember2d.demo.roomterrain;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.maps.tiled.TiledMap;
import dev.ember2d.assets.Assets;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import dev.ember2d.kit.procgen.build.TileLayers;
import dev.ember2d.kit.procgen.rooms.Room;
import dev.ember2d.kit.procgen.rooms.RoomSet;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The demo's data (F-077, I-1451): the room maps use the tile source's two tilesets; the seamless level paints the
 * terrain layer where the pasted one keeps each room's own tiles; markers carry their room; the pool's water comes from
 * the second tileset.
 */
class RoomTerrainDemoTest {

    final Assets assets = HeadlessAssets.create();
    final LevelGenerator generator = Levels.generator(assets);

    @Test
    void roomMapsUseTheTileSourcesTilesets() {
        List<Room.TilesetRef> source = Room.fromMap(assets.get("map.tiles_caverns", TiledMap.class),
                "map.tiles_caverns", new ArrayList<>()).tilesets();
        assertThat(source).containsExactly(new Room.TilesetRef("terrain", 1, "terrain.png"),
                new Room.TilesetRef("water", 243, "water.png"));
        RoomSet set = RoomSet.load(assets, "rooms/caverns");
        assertThat(set.rooms()).hasSize(6);
        assertThat(set.generated()).singleElement().satisfies(g -> {
            assertThat(g.graph()).isEqualTo("levelgen/cave_room");
            assertThat(g.count()).isEqualTo(2);
        });
        for (Room r : set.rooms()) {
            assertThat(source).as(r.id()).containsAll(r.tilesets());
            assertThat(r.layer("terrain")).as(r.id()).isNotNull();
        }
        assertThat(set.rooms()).filteredOn(r -> r.id().equals("room.pool")).singleElement()
                .satisfies(r -> assertThat(r.tilesets()).hasSize(2));
    }

    @Test
    void theSeamlessLevelRepaintsTheTerrainWhereThePastedOneShowsTheRoomsEdges() {
        int differing = 0;
        for (long seed = 0; seed < 20; seed++) {
            GeneratedLevel seamless = generator.generate(Levels.SEAMLESS, seed, null);
            GeneratedLevel pasted = generator.generate(Levels.PASTED, seed, null);
            if (seamless.attempts() != pasted.attempts()) {
                continue;
            }
            TileLayers.Layer a = seamless.layers().find("terrain");
            TileLayers.Layer b = pasted.layers().find("terrain");
            int wall = seamless.kinds().id("wall");
            int[] cells = seamless.grid().cells();
            int w = seamless.grid().width();
            for (int i = 0; i < cells.length; i++) {
                int x = i % w;
                int y = i / w;
                assertThat(a.get(x, y) != 0).as("seamless: a terrain tile exactly on walls, " + seed + " " + x + ","
                        + y).isEqualTo(cells[i] == wall);
                differing += a.get(x, y) != b.get(x, y) ? 1 : 0;
            }
        }
        assertThat(differing).as("cells where the pasted rooms' own edges differ from the repainted level")
                .isGreaterThan(100);
    }

    @Test
    void markersKeepTheirRoomAndThePoolsWaterIsTheSecondTileset() {
        Set<Integer> water = Set.of(243, 244, 245, 246);
        int pools = 0;
        for (long seed = 0; seed < 30; seed++) {
            GeneratedLevel level = generator.generate(Levels.SEAMLESS, seed, null);
            List<String> rooms = new ArrayList<>();
            for (PlacedObjects.PlacedObject m : level.markers()) {
                assertThat(m.type).isIn("poi", "enemy_spot");
                rooms.add(String.valueOf(m.properties.get("room")));
            }
            assertThat(new HashSet<>(rooms)).isSubsetOf("room.pool", "room.hall", "room.shaft", "room.crypt");
            if (rooms.contains("room.pool")) {
                pools++;
                TileLayers.Layer floor = level.layers().find("floor");
                boolean any = false;
                for (int y = 0; y < level.grid().height() && !any; y++) {
                    for (int x = 0; x < level.grid().width() && !any; x++) {
                        any = water.contains(floor.get(x, y));
                    }
                }
                assertThat(any).as("seed " + seed + ": the pool's water").isTrue();
            }
        }
        assertThat(pools).as("levels with the pool among 30").isGreaterThan(5);
    }
}
