package dev.ember2d.kit.common.minimap;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.MapObject;
import com.badlogic.gdx.maps.objects.RectangleMapObject;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TiledMapTileLayer;
import com.badlogic.gdx.maps.tiled.tiles.StaticTiledMapTile;
import dev.ember2d.tilemap.MapWorld;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.WorldRoom;

/** Maps and worlds built in code for the minimap tests. */
final class Maps {

    static final float PPU = 16f;

    private Maps() {
    }

    /**
     * hall 20 x 12 | gallery 40 x 12 (two cells) | tower 20 x 24 (two cells high, the gallery beside its upper half);
     * crypt far below the hall, reached by the hall's door. Cells: 20 x 12 world units.
     */
    static MapWorld castle() {
        return MapWorld.builder(PPU)
                .room("hall", "room.hall", 0, 0, 320, 192)
                .room("gallery", "room.gallery", 320, 0, 640, 192)
                .room("tower", "room.tower", 960, 0, 320, 384)
                .room("crypt", "room.crypt", 0, 576, 320, 192)
                .build();
    }

    /** A room's map: the hall has mapIcon "save", a door to the crypt and a "chest" icon object. */
    static TileMap room(WorldRoom room) {
        TiledMap tiled = blank(room.pixelWidth() / 16, room.pixelHeight() / 16);
        MapLayer markers = new MapLayer();
        markers.setName("markers");
        if (room.name().equals("hall")) {
            tiled.getProperties().put(MinimapData.MAP_ICON, "save");
            RectangleMapObject door = new RectangleMapObject(48f, 16f, 32f, 48f);
            door.setName("door");
            door.getProperties().put("exit", "crypt");
            markers.getObjects().add(door);
            MapObject chest = new MapObject();
            chest.setName("chest");
            chest.getProperties().put("x", 240f);
            chest.getProperties().put("y", 32f);
            chest.getProperties().put(MinimapData.MAP_ICON, "chest");
            markers.getObjects().add(chest);
        }
        tiled.getLayers().add(markers);
        return TileMap.of(tiled, "maps/" + room.name() + ".tmx", PPU);
    }

    static TiledMap blank(int w, int h) {
        TiledMap tiled = new TiledMap();
        tiled.getProperties().put("width", w);
        tiled.getProperties().put("height", h);
        tiled.getProperties().put("tilewidth", 16);
        tiled.getProperties().put("tileheight", 16);
        tiled.getProperties().put("orientation", "orthogonal");
        return tiled;
    }

    static StaticTiledMapTile tile(int id) {
        StaticTiledMapTile t = new StaticTiledMapTile(new TextureRegion());
        t.setId(id);
        return t;
    }

    static void put(TiledMapTileLayer layer, int x, int y, StaticTiledMapTile tile) {
        TiledMapTileLayer.Cell c = new TiledMapTileLayer.Cell();
        c.setTile(tile);
        layer.setCell(x, y, c);
    }
}
