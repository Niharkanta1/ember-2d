package dev.ember2d.demo.mapworld;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.maps.tiled.TiledMapTileLayer;
import dev.ember2d.assets.Assets;
import dev.ember2d.tilemap.MapWorld;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.WorldDoor;
import dev.ember2d.tilemap.WorldExit;
import dev.ember2d.tilemap.WorldRoom;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The stored world (F-079): rooms, exits, doors, and wall openings that match the exits. */
class WorldDataTest {

    static final float PPU = 16f;
    final Assets assets = HeadlessAssets.create();
    final MapWorld world = MapWorld.load(assets, "world.castle", PPU);

    @Test
    void sixRoomsWithTheirMapsAndSizes() {
        assertThat(world.rooms()).extracting(WorldRoom::name)
                .containsExactly("hall", "gallery", "tower", "garden", "crypt", "vault");
        assertThat(world.room("gallery").width()).isEqualTo(40f);
        assertThat(world.room("tower").height()).isEqualTo(24f);
        for (WorldRoom r : world.rooms()) {
            assertThat(r.mapId()).isEqualTo("room." + r.name());
            TileMap map = TileMap.load(assets, r.mapId(), PPU);
            assertThat(map.worldWidth()).as(r.name()).isEqualTo(r.width());
            assertThat(map.worldHeight()).as(r.name()).isEqualTo(r.height());
        }
    }

    @Test
    void exitsJoinTheRoomsAsDrawn() {
        assertThat(sides("hall")).containsExactly("RIGHT gallery 0-12");
        assertThat(sides("gallery")).containsExactly("LEFT hall 0-12", "RIGHT tower 0-12");
        assertThat(sides("tower")).containsExactlyInAnyOrder("LEFT gallery 12-24", "RIGHT garden 0-12");
        assertThat(sides("garden")).as("a dead end").containsExactly("LEFT tower 0-12");
        assertThat(sides("crypt")).containsExactly("RIGHT vault 0-12");
        assertThat(sides("vault")).as("a dead end").containsExactly("LEFT crypt 0-12");
    }

    List<String> sides(String room) {
        List<String> out = new ArrayList<>();
        for (WorldExit e : world.exits(world.room(room))) {
            out.add(e.side() + " " + e.to().name() + " " + (int) e.start() + "-" + (int) e.end());
        }
        return out;
    }

    @Test
    void everyDoorLeadsToARoomWithItsArrivalObject() {
        int doors = 0;
        for (WorldRoom r : world.rooms()) {
            for (WorldDoor d : MapWorld.doors(r, TileMap.load(assets, r.mapId(), PPU))) {
                doors++;
                WorldRoom target = world.room(d.target());
                assertThat(target).as(r.name() + " door").isNotNull();
                TileMap there = TileMap.load(assets, target.mapId(), PPU);
                assertThat(MapWorld.doors(target, there)).as("the arrival object in " + target.name())
                        .anyMatch(o -> o.name().equals(d.arrive()));
            }
        }
        assertThat(doors).as("one door pair").isEqualTo(2);
    }

    /** A gap in a room's outer wall is only where the world has a neighbour, so the hero never walks into nothing. */
    @Test
    void wallGapsAreExits() {
        for (WorldRoom r : world.rooms()) {
            TiledMapTileLayer ground = (TiledMapTileLayer) TileMap.load(assets, r.mapId(), PPU).tiled().getLayers()
                    .get("ground");
            int w = ground.getWidth();
            int h = ground.getHeight();
            int gaps = 0;
            for (int y = 0; y < h; y++) {
                gaps += gap(r, ground, 0, y, WorldExit.Side.LEFT, y + 0.5f);
                gaps += gap(r, ground, w - 1, y, WorldExit.Side.RIGHT, y + 0.5f);
            }
            for (int x = 0; x < w; x++) {
                gaps += gap(r, ground, x, 0, WorldExit.Side.DOWN, x + 0.5f);
                gaps += gap(r, ground, x, h - 1, WorldExit.Side.UP, x + 0.5f);
            }
            assertThat(gaps).as(r.name() + " has openings").isPositive();
        }
    }

    int gap(WorldRoom r, TiledMapTileLayer ground, int x, int y, WorldExit.Side side, float along) {
        if (ground.getCell(x, y) != null) {
            return 0;
        }
        assertThat(world.exitAt(r, side, along)).as(r.name() + " gap at " + x + ", " + y + " (" + side + ")")
                .isNotNull();
        return 1;
    }
}
