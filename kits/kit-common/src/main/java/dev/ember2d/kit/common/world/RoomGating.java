package dev.ember2d.kit.common.world;

import com.badlogic.gdx.maps.MapGroupLayer;
import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.MapLayers;
import com.badlogic.gdx.maps.MapObject;
import com.badlogic.gdx.maps.MapProperties;
import com.badlogic.gdx.maps.objects.RectangleMapObject;
import com.badlogic.gdx.math.Rectangle;
import dev.ember2d.tilemap.MapWorld;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.TileMapException;
import dev.ember2d.tilemap.WorldRoom;
import java.util.ArrayList;
import java.util.List;

/**
 * A room map's gating objects (F-080): edge gates ({@code requires} without {@code exit} or {@code grants}), pickups
 * ({@code grants}) and the {@code requires} of its doors, in the order {@link MapWorld#doors} lists them. Areas are in
 * the room's local world units; a point object gets a one-tile square around the point, as doors do.
 */
final class RoomGating {

    record Gate(Rectangle area, String requires, boolean consumes) { }

    record Pickup(Rectangle area, String grants, String label) { }

    record DoorLock(String requires, boolean consumes) { }

    final List<Gate> gates = new ArrayList<>();
    final List<Pickup> pickups = new ArrayList<>();
    final List<DoorLock> doors = new ArrayList<>();

    RoomGating(WorldRoom room, TileMap map) {
        float unit = unit(map);
        for (MapLayer layer : map.tiled().getLayers()) {
            read(layer, room, map, unit);
        }
    }

    private void read(MapLayer layer, WorldRoom room, TileMap map, float unit) {
        if (layer instanceof MapGroupLayer group) {
            for (MapLayer child : group.getLayers()) {
                read(child, room, map, unit);
            }
            return;
        }
        for (MapObject o : layer.getObjects()) {
            MapProperties p = o.getProperties();
            String requires = text(p, "requires");
            String grants = text(p, "grants");
            boolean consumes = !"false".equalsIgnoreCase(text(p, "consumes"));
            String where = "room \"" + room.name() + "\" object " + label(o);
            try {
                Gates.names(requires);
                Gates.names(grants);
            } catch (IllegalArgumentException e) {
                throw new TileMapException(map.source(), where + ": " + e.getMessage());
            }
            Object exit = p.get(MapWorld.EXIT);
            if (exit instanceof String s && !s.isBlank()) {
                doors.add(new DoorLock(requires, consumes));
            } else if (!grants.isBlank()) {
                pickups.add(new Pickup(area(o, map, unit), grants, label(o)));
            } else if (!requires.isBlank()) {
                gates.add(new Gate(area(o, map, unit), requires, consumes));
            }
        }
    }

    /** Removes the objects of pickups already taken from the map, so they are not spawned again. */
    static void removeTaken(TileMap map, Gates gates, String room) {
        removeTaken(map.tiled().getLayers(), gates, room);
    }

    private static void removeTaken(MapLayers layers, Gates gates, String room) {
        for (MapLayer layer : layers) {
            if (layer instanceof MapGroupLayer group) {
                removeTaken(group.getLayers(), gates, room);
                continue;
            }
            for (int i = layer.getObjects().getCount() - 1; i >= 0; i--) {
                MapObject o = layer.getObjects().get(i);
                if (!text(o.getProperties(), "grants").isBlank() && gates.taken(room, label(o))) {
                    layer.getObjects().remove(i);
                }
            }
        }
    }

    /** The object's name, else its position in map pixels. */
    static String label(MapObject o) {
        if (o.getName() != null && !o.getName().isBlank()) {
            return o.getName();
        }
        MapProperties p = o.getProperties();
        return Math.round(p.get("x", 0f, Float.class)) + "," + Math.round(p.get("y", 0f, Float.class));
    }

    private static String text(MapProperties p, String key) {
        Object v = p.get(key);
        return v == null ? "" : String.valueOf(v);
    }

    private static float unit(TileMap map) {
        return map.tileWidth() / map.tiled().getProperties().get("tilewidth", 1, Integer.class);
    }

    private static Rectangle area(MapObject o, TileMap map, float unit) {
        if (o instanceof RectangleMapObject r && r.getRectangle().width > 0f) {
            Rectangle px = r.getRectangle();
            return new Rectangle(px.x * unit, px.y * unit, px.width * unit, px.height * unit);
        }
        MapProperties p = o.getProperties();
        float x = p.get("x", 0f, Float.class) * unit;
        float y = p.get("y", 0f, Float.class) * unit;
        return new Rectangle(x - map.tileWidth() / 2f, y - map.tileHeight() / 2f, map.tileWidth(), map.tileHeight());
    }
}
