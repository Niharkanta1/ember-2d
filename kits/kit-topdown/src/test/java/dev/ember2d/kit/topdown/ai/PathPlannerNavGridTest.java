package dev.ember2d.kit.topdown.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.maps.objects.RectangleMapObject;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TiledMapTileLayer;
import com.badlogic.gdx.maps.tiled.TiledMapTileSet;
import com.badlogic.gdx.maps.tiled.tiles.StaticTiledMapTile;
import com.badlogic.gdx.utils.FloatArray;
import dev.ember2d.tilemap.TileMap;
import org.junit.jupiter.api.Test;

/** {@link PathPlanner} on a {@link TileMap#navGrid} finer than the tiles (F-067, I-1356). */
class PathPlannerNavGridTest {

    /**
     * A corridor 5 tiles long between solid rows; the middle tile (2,1) has a collision rectangle over its top 60 %,
     * so only its lower half is open.
     */
    static TileMap corridor() {
        TiledMap tiled = new TiledMap();
        tiled.getProperties().put("orientation", "orthogonal");
        tiled.getProperties().put("width", 5);
        tiled.getProperties().put("height", 3);
        tiled.getProperties().put("tilewidth", 16);
        tiled.getProperties().put("tileheight", 16);
        TiledMapTileSet set = new TiledMapTileSet();
        StaticTiledMapTile wall = new StaticTiledMapTile(new TextureRegion());
        wall.setId(1);
        wall.getProperties().put("solid", true);
        set.putTile(1, wall);
        StaticTiledMapTile ledge = new StaticTiledMapTile(new TextureRegion());
        ledge.setId(2);
        ledge.getObjects().add(new RectangleMapObject(0f, 6.4f, 16f, 9.6f));   // tile pixels, y up
        set.putTile(2, ledge);
        tiled.getTileSets().addTileSet(set);
        TiledMapTileLayer layer = new TiledMapTileLayer(5, 3, 16, 16);
        layer.setName("ground");
        for (int x = 0; x < 5; x++) {
            put(layer, set, x, 0, 1);
            put(layer, set, x, 2, 1);
        }
        put(layer, set, 2, 1, 2);
        tiled.getLayers().add(layer);
        return TileMap.of(tiled, "corridor", 16f);
    }

    private static void put(TiledMapTileLayer layer, TiledMapTileSet set, int x, int y, int id) {
        TiledMapTileLayer.Cell cell = new TiledMapTileLayer.Cell();
        cell.setTile(set.getTile(id));
        layer.setCell(x, y, cell);
    }

    @Test
    void wholeTilesBlockTheCorridor() {
        PathPlanner planner = new PathPlanner(corridor().navGrid(1, true));

        assertThat(planner.find(0.5f, 1.5f, 4.5f, 1.5f, new FloatArray())).isFalse();
    }

    @Test
    void halfTilesLeaveTheLowerHalfOpen() {
        PathPlanner planner = new PathPlanner(corridor().navGrid(2, true));
        FloatArray path = new FloatArray();

        assertThat(planner.find(0.5f, 1.5f, 4.5f, 1.5f, path)).isTrue();
        for (int i = 0; i < path.size; i += 2) {
            if (path.get(i) > 2f && path.get(i) < 3f) {
                assertThat(path.get(i + 1)).as("under the ledge").isLessThan(1.5f);
            }
        }
        assertThat(planner.walkable(2.5f, 1.25f)).isTrue();
        assertThat(planner.walkable(2.5f, 1.75f)).isFalse();
    }

    @Test
    void collisionShapesOnlyBlockWhenAsked() {
        PathPlanner planner = new PathPlanner(corridor().navGrid(1, false));

        assertThat(planner.find(0.5f, 1.5f, 4.5f, 1.5f, new FloatArray())).isTrue();
    }
}
