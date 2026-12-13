package dev.ember2d.kit.procgen.build;

import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.MapObject;
import com.badlogic.gdx.maps.MapProperties;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TiledMapTile;
import com.badlogic.gdx.maps.tiled.TiledMapTileLayer;
import com.badlogic.gdx.maps.tiled.TiledMapTileSet;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember2d.core.PublicApi;
import java.util.Objects;

/**
 * Turns painted layers and placed objects into a libGDX {@link TiledMap} (F-040), sharing the tilesets of a loaded
 * tile source map (no new textures): tile layers in painting order with their properties (so tiles keep {@code solid}
 * and {@code oneWay} and {@code TileMap.collision()} works), then object layers whose objects carry {@code type},
 * {@code x}, {@code y} (pixels, y up, as the TMX loader gives them) and their properties, for {@code MapSpawner}. The
 * {@code markers} layer gets {@code spawn = false}.
 *
 * <p>Run it on the render thread; disposing the built map leaves the shared tilesets alone.
 */
@PublicApi
public final class MapBuilder {

    /** The object layer for places and cover points; not spawned. */
    public static final String MARKERS = "markers";

    private MapBuilder() {
    }

    /**
     * @param tiles the loaded map whose tilesets the layers' tile ids refer to (null when nothing is painted)
     * @param tileSize tile size in pixels
     */
    public static TiledMap build(int width, int height, int tileSize, TileLayers layers, PlacedObjects objects,
            TiledMap tiles) {
        TiledMap map = new TiledMap();
        MapProperties p = map.getProperties();
        p.put("orientation", "orthogonal");
        p.put("width", width);
        p.put("height", height);
        p.put("tilewidth", tileSize);
        p.put("tileheight", tileSize);
        if (tiles != null) {
            for (TiledMapTileSet set : tiles.getTileSets()) {
                map.getTileSets().addTileSet(set);
            }
        }
        for (TileLayers.Layer painted : layers.all()) {
            TiledMapTileLayer layer = new TiledMapTileLayer(width, height, tileSize, tileSize);
            layer.setName(painted.name);
            for (ObjectMap.Entry<String, String> e : painted.properties.entries()) {
                layer.getProperties().put(e.key, e.value);
            }
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    int gid = painted.get(x, y);
                    if (gid == 0) {
                        continue;
                    }
                    TiledMapTile tile = Objects.requireNonNull(tiles, "tiles").getTileSets().getTile(gid);
                    if (tile == null) {
                        throw new IllegalArgumentException("layer \"" + painted.name + "\": the tile source has no "
                                + "tile with global id " + gid);
                    }
                    TiledMapTileLayer.Cell cell = new TiledMapTileLayer.Cell();
                    cell.setTile(tile);
                    layer.setCell(x, y, cell);
                }
            }
            map.getLayers().add(layer);
        }
        int id = 1;
        ObjectMap<String, MapLayer> objectLayers = new ObjectMap<>();
        for (PlacedObjects.PlacedObject o : objects.all()) {
            MapLayer layer = objectLayers.get(o.layer);
            if (layer == null) {
                layer = new MapLayer();
                layer.setName(o.layer);
                if (MARKERS.equals(o.layer)) {
                    layer.getProperties().put("spawn", Boolean.FALSE);
                }
                objectLayers.put(o.layer, layer);
                map.getLayers().add(layer);
            }
            MapObject object = new MapObject();
            object.setName(o.name);
            MapProperties op = object.getProperties();
            op.put("id", id++);
            op.put("type", o.type);
            op.put("x", o.x * tileSize);
            op.put("y", o.y * tileSize);
            op.put("width", o.width * tileSize);   // a rectangle from its lower-left corner (F-076), else 0: a point
            op.put("height", o.height * tileSize);
            if (o.genId != null) {
                op.put("genId", o.genId);   // F-073: MapSpawner ignores it; LevelEntities pairs it with the entity
            }
            for (ObjectMap.Entry<String, Object> e : o.properties.entries()) {
                op.put(e.key, e.value);
            }
            layer.getObjects().add(object);
        }
        return map;
    }
}
