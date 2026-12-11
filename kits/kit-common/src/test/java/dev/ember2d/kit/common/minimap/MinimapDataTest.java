package dev.ember2d.kit.common.minimap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TiledMapTileLayer;
import com.badlogic.gdx.maps.tiled.tiles.StaticTiledMapTile;
import dev.ember2d.tilemap.MapWorld;
import dev.ember2d.tilemap.TileMap;
import org.junit.jupiter.api.Test;

class MinimapDataTest {

    final MapWorld world = Maps.castle();
    final MinimapData data = MinimapData.ofWorld(world, 20f, 12f, Maps::room);

    int cell(float x, float y) {
        return data.cellAt(x, y);
    }

    @Test
    void roomsAreCutIntoCellsOverTheWorldsBounds() {
        assertThat(data.kind()).isEqualTo(MinimapData.Kind.ROOM_CELLS);
        // world: x 0..80, y -48..0 (the crypt's bottom is 768 px down)
        assertThat(data.columns()).isEqualTo(4);
        assertThat(data.rows()).isEqualTo(4);
        assertThat(data.originY()).isEqualTo(-48f);
        assertThat(data.room(cell(10f, -6f))).isEqualTo("hall");
        assertThat(data.room(cell(30f, -6f))).isEqualTo("gallery");
        assertThat(data.room(cell(50f, -6f))).isEqualTo("gallery");
        assertThat(data.room(cell(70f, -6f))).isEqualTo("tower");
        assertThat(data.room(cell(70f, -18f))).isEqualTo("tower");
        assertThat(data.room(cell(10f, -42f))).isEqualTo("crypt");
        assertThat(data.room(cell(30f, -42f))).isNull();
        assertThat(data.filled(cell(30f, -42f))).isFalse();
        assertThat(data.cellAt(-1f, 0f)).isEqualTo(-1);
        assertThat(data.rooms()).containsExactly("hall", "gallery", "tower", "crypt");
    }

    @Test
    void wallsAndOpenExitsPerSide() {
        int hall = cell(10f, -6f);
        assertThat(data.doors(hall)).isEqualTo(MinimapData.RIGHT);
        assertThat(data.walls(hall)).isEqualTo(MinimapData.LEFT | MinimapData.UP | MinimapData.DOWN);
        int galleryLeft = cell(30f, -6f);
        assertThat(data.doors(galleryLeft)).isEqualTo(MinimapData.LEFT);
        assertThat(data.walls(galleryLeft)).as("no wall inside the room").isEqualTo(MinimapData.UP | MinimapData.DOWN);
        int galleryRight = cell(50f, -6f);
        assertThat(data.doors(galleryRight)).isEqualTo(MinimapData.RIGHT);
        int towerTop = cell(70f, -6f);
        assertThat(data.doors(towerTop)).isEqualTo(MinimapData.LEFT);
        assertThat(data.walls(towerTop)).isEqualTo(MinimapData.RIGHT | MinimapData.UP);
        int towerBottom = cell(70f, -18f);
        assertThat(data.doors(towerBottom)).isZero();
        assertThat(data.walls(towerBottom)).isEqualTo(MinimapData.LEFT | MinimapData.RIGHT | MinimapData.DOWN);
        int crypt = cell(10f, -42f);
        assertThat(data.walls(crypt)).as("only a door object leads out").isEqualTo(15);
    }

    @Test
    void iconsFromMapPropertiesObjectsAndDoors() {
        assertThat(data.icons()).extracting(MapIcon::icon).containsExactly("save", "chest", "door");
        MapIcon save = data.icons().get(0);
        assertThat(save.cell()).isEqualTo(cell(10f, -6f));
        assertThat(save.x()).isEqualTo(10f);
        MapIcon chest = data.icons().get(1);
        assertThat(chest.x()).isEqualTo(15f);
        assertThat(chest.y()).isEqualTo(-12f + 2f);
        assertThat(chest.label()).isEqualTo("hall/chest");
        data.addIcons(world.room("hall"), Maps.room(world.room("hall")));
        assertThat(data.icons()).as("a room's icons are added once").hasSize(3);
        MinimapData lazy = MinimapData.ofWorld(world, 20f, 12f, null);
        assertThat(lazy.icons()).isEmpty();
        lazy.addIcons(world.room("hall"), Maps.room(world.room("hall")));
        assertThat(lazy.icons()).hasSize(3);
    }

    @Test
    void tileMapsColourEachBlockFromTheTopTile() {
        TiledMap tiled = Maps.blank(6, 4);
        TiledMapTileLayer ground = new TiledMapTileLayer(6, 4, 16, 16);
        ground.setName("ground");
        StaticTiledMapTile floor = Maps.tile(1);
        StaticTiledMapTile wall = Maps.tile(2);
        wall.getProperties().put("solid", true);
        StaticTiledMapTile water = Maps.tile(3);
        water.getProperties().put(MinimapData.MAP_COLOR, "#2050C0");
        StaticTiledMapTile odd = Maps.tile(4);
        odd.getProperties().put(MinimapData.MAP_COLOR, "blue");
        for (int x = 0; x < 6; x++) {
            Maps.put(ground, x, 0, wall);
            Maps.put(ground, x, 1, floor);
        }
        Maps.put(ground, 2, 1, odd);
        tiled.getLayers().add(ground);
        TiledMapTileLayer top = new TiledMapTileLayer(6, 4, 16, 16);
        top.setName("water");
        Maps.put(top, 1, 1, water);
        tiled.getLayers().add(top);
        MapLayer objects = new MapLayer();
        com.badlogic.gdx.maps.MapObject exit = new com.badlogic.gdx.maps.MapObject();
        exit.getProperties().put("x", 80f);
        exit.getProperties().put("y", 24f);
        exit.getProperties().put(MinimapData.MAP_ICON, "exit");
        objects.getObjects().add(exit);
        tiled.getLayers().add(objects);
        TileMap map = TileMap.of(tiled, "cave.tmx", 16f);

        MinimapData d = MinimapData.ofTileMap(map, 1);
        assertThat(d.kind()).isEqualTo(MinimapData.Kind.TILES);
        assertThat(d.columns()).isEqualTo(6);
        assertThat(d.colour(0)).isEqualTo(MinimapData.WALL_COLOUR);
        assertThat(d.colour(6)).isEqualTo(MinimapData.FLOOR_COLOUR);
        assertThat(d.colour(7)).as("the water layer is on top").isEqualTo(0x2050C0FF);
        assertThat(d.colour(8)).as("a bad mapColor is floor").isEqualTo(MinimapData.FLOOR_COLOUR);
        assertThat(d.colour(12)).as("empty").isZero();
        assertThat(d.filled(12)).isFalse();
        assertThat(d.icons()).singleElement().satisfies(i -> {
            assertThat(i.icon()).isEqualTo("exit");
            assertThat(i.cell()).isEqualTo(d.cellAt(5f, 1.5f));
        });

        MinimapData blocks = MinimapData.ofTileMap(map, 2);
        assertThat(blocks.columns()).isEqualTo(3);
        assertThat(blocks.rows()).isEqualTo(2);
        assertThat(blocks.colour(0)).as("a tile with mapColor in the block wins").isEqualTo(0x2050C0FF);
        assertThat(blocks.colour(2)).as("walls and floor: wall").isEqualTo(MinimapData.WALL_COLOUR);
        assertThat(blocks.colour(3)).isZero();
    }

    @Test
    void colourGridsAndBadInput() {
        MinimapData d = MinimapData.ofColours(new int[] {0, 0xFF0000FF, 0, 0x00FF00FF}, 2, 2, 1f, 1f);
        assertThat(d.colour(1)).isEqualTo(0xFF0000FF);
        assertThat(d.cellAt(1.5f, 1.5f)).isEqualTo(3);
        assertThatThrownBy(() -> MinimapData.ofColours(new int[3], 2, 2, 1f, 1f)).hasMessageContaining("3 values");
        assertThatThrownBy(() -> MinimapData.ofColours(new int[0], 0, 0, 1f, 1f)).hasMessageContaining("at least");
        assertThat(MinimapData.parseColour("#FF8000")).isEqualTo(0xFF8000FF);
        assertThat(MinimapData.parseColour("#FF800080")).isEqualTo(0xFF800080);
        assertThat(MinimapData.parseColour("#F80")).isZero();
        assertThat(MinimapData.parseColour("#GG0000")).isZero();
    }
}
