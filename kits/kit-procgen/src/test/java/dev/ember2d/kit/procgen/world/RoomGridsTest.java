package dev.ember2d.kit.procgen.world;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.objects.RectangleMapObject;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TiledMapTileLayer;
import com.badlogic.gdx.maps.tiled.tiles.StaticTiledMapTile;
import dev.ember2d.kit.procgen.check.WalkReachability;
import dev.ember2d.tilemap.MapWorld;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.WorldRoom;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Hand-made worlds: room grids and objects read from Tiled maps (F-080). */
class RoomGridsTest {

    final List<String> asked = new ArrayList<>();

    /** 8 x 6 tiles of 16 px: a wall column at x = 4 with a gap at y = 2; a red key and a gate in the hall. */
    TileMap map(WorldRoom room) {
        asked.add(room.name());
        TiledMap tiled = new TiledMap();
        tiled.getProperties().put("width", 8);
        tiled.getProperties().put("height", 6);
        tiled.getProperties().put("tilewidth", 16);
        tiled.getProperties().put("tileheight", 16);
        tiled.getProperties().put("orientation", "orthogonal");
        TiledMapTileLayer solid = new TiledMapTileLayer(8, 6, 16, 16);
        solid.setName(TileMap.COLLISION_LAYER);
        StaticTiledMapTile tile = new StaticTiledMapTile(new TextureRegion());
        for (int y = 0; y < 6; y++) {
            if (y != 2) {
                TiledMapTileLayer.Cell c = new TiledMapTileLayer.Cell();
                c.setTile(tile);
                solid.setCell(4, y, c);
            }
        }
        tiled.getLayers().add(solid);
        MapLayer objects = new MapLayer();
        if (room.name().equals("hall")) {
            RectangleMapObject key = new RectangleMapObject(16f, 48f, 16f, 16f);
            key.setName("red");
            key.getProperties().put("grants", "key:red");
            key.getProperties().put("type", "key");
            objects.getObjects().add(key);
            RectangleMapObject gate = new RectangleMapObject(112f, 0f, 16f, 96f);
            gate.getProperties().put("requires", "key:red");
            objects.getObjects().add(gate);
        }
        tiled.getLayers().add(objects);
        return TileMap.of(tiled, "maps/" + room.name() + ".tmx", 16f);
    }

    @Test
    void gridsAndObjectsComeFromTheMapsAndTheCheckUsesThem() {
        MapWorld world = MapWorld.builder(16f).room("hall", "map.hall", 0, 0, 128, 96)
                .room("vault", "map.vault", 128, 0, 128, 96).build();
        RoomGrids grids = RoomGrids.fromMaps(this::map);
        WorldRoom hall = world.room("hall");
        assertThat(grids.grid(hall).get(4, 1)).as("solid: wall").isEqualTo(1);
        assertThat(grids.grid(hall).get(4, 2)).as("the gap").isZero();
        assertThat(grids.objects(hall)).hasSize(2);
        RoomObject key = grids.objects(hall).get(0);
        assertThat(key.name()).isEqualTo("red");
        assertThat(key.x()).isEqualTo(1f);
        assertThat(key.y()).isEqualTo(3f);
        assertThat(key.properties()).containsEntry("grants", "key:red").containsEntry("type", "key")
                .doesNotContainKey("x");

        ProgressionCheck.Result r = ProgressionCheck.run(world, grids, AbilityProfiles.of(new WalkReachability()),
                "hall", 0f, 0f);
        assertThat(r.clean()).isTrue();
        assertThat(r.order()).containsExactly("room hall", "take key:red in hall", "open key:red: hall -> vault",
                "room vault");
        assertThat(asked).as("each map once").containsExactly("hall", "vault");
    }
}
