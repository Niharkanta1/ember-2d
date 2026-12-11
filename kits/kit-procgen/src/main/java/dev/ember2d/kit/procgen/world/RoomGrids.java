package dev.ember2d.kit.procgen.world;

import com.badlogic.gdx.maps.MapGroupLayer;
import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.MapObject;
import com.badlogic.gdx.maps.MapProperties;
import com.badlogic.gdx.maps.objects.RectangleMapObject;
import com.badlogic.gdx.math.Rectangle;
import dev.ember2d.collision.TileGrid;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.grid.CellKinds;
import dev.ember2d.kit.procgen.grid.IntGrid;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.WorldRoom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * The rooms of a world as the progression check sees them (F-080): a cell grid, its kinds and the objects. Hand-made
 * worlds use {@link #fromMaps}; generated worlds give their levels' grids directly.
 */
@PublicApi
public interface RoomGrids {

    /** The kinds {@link #fromMaps} uses: {@code empty}, {@code wall} (solid tiles), {@code platform} (one-way). */
    CellKinds MAP_KINDS = new CellKinds(List.of("empty", "wall", "platform"));

    IntGrid grid(WorldRoom room);

    CellKinds kinds(WorldRoom room);

    List<RoomObject> objects(WorldRoom room);

    /**
     * From room maps: the grid is the map's collision ({@link TileMap#collision()}: solid cells {@code wall}, one-way
     * cells {@code platform}), the objects every object of every object layer. Each map is asked for once.
     */
    static RoomGrids fromMaps(Function<WorldRoom, TileMap> maps) {
        Map<WorldRoom, TileMap> cache = new HashMap<>();
        Map<WorldRoom, IntGrid> grids = new HashMap<>();
        Map<WorldRoom, List<RoomObject>> objects = new HashMap<>();
        Function<WorldRoom, TileMap> map = r -> cache.computeIfAbsent(r, maps);
        return new RoomGrids() {
            @Override
            public IntGrid grid(WorldRoom room) {
                return grids.computeIfAbsent(room, r -> gridOf(map.apply(r)));
            }

            @Override
            public CellKinds kinds(WorldRoom room) {
                return MAP_KINDS;
            }

            @Override
            public List<RoomObject> objects(WorldRoom room) {
                return objects.computeIfAbsent(room, r -> objectsOf(map.apply(r)));
            }
        };
    }

    /** A map's collision as a grid of {@link #MAP_KINDS}. */
    static IntGrid gridOf(TileMap map) {
        TileGrid c = map.collision();
        IntGrid g = new IntGrid(c.width(), c.height());
        for (int y = 0; y < c.height(); y++) {
            for (int x = 0; x < c.width(); x++) {
                g.set(x, y, c.solid(x, y) ? 1 : c.oneWay(x, y) ? 2 : 0);
            }
        }
        return g;
    }

    /** A map's objects in cells. */
    static List<RoomObject> objectsOf(TileMap map) {
        List<RoomObject> out = new ArrayList<>();
        int tilePx = map.tiled().getProperties().get("tilewidth", 1, Integer.class);
        int tilePy = map.tiled().getProperties().get("tileheight", tilePx, Integer.class);
        for (MapLayer layer : map.tiled().getLayers()) {
            collect(layer, tilePx, tilePy, out);
        }
        return out;
    }

    private static void collect(MapLayer layer, int tilePx, int tilePy, List<RoomObject> out) {
        if (layer instanceof MapGroupLayer group) {
            for (MapLayer child : group.getLayers()) {
                collect(child, tilePx, tilePy, out);
            }
            return;
        }
        for (MapObject o : layer.getObjects()) {
            MapProperties p = o.getProperties();
            Map<String, String> props = new LinkedHashMap<>();
            for (Iterator<String> it = p.getKeys(); it.hasNext(); ) {
                String k = it.next();
                Object v = p.get(k);
                if (v != null && !k.equals("x") && !k.equals("y") && !k.equals("width") && !k.equals("height")
                        && !k.equals("id") && !k.equals("gid") && !k.equals("rotation")) {
                    props.put(k, String.valueOf(v));
                }
            }
            if (o instanceof RectangleMapObject r && r.getRectangle().width > 0f) {
                Rectangle px = r.getRectangle();
                out.add(new RoomObject(o.getName(), px.x / tilePx, px.y / tilePy, px.width / tilePx,
                        px.height / tilePy, props));
            } else {
                out.add(new RoomObject(o.getName(), p.get("x", 0f, Float.class) / tilePx,
                        p.get("y", 0f, Float.class) / tilePy, 0f, 0f, props));
            }
        }
    }
}
