package dev.ember2d.kit.ai.schedule;

import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.MapObject;
import com.badlogic.gdx.maps.MapProperties;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember2d.core.PublicApi;
import dev.ember2d.tilemap.TileMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Named places across maps (F-038): Tiled objects of class {@code place} (their name is the place ID, for example
 * {@code shop/counter}; optional property {@code radius}), or added from code. Put them on an object layer with
 * {@code spawn = false}. A place with the ID {@code <map>/door} is that map's door: characters leave and enter the
 * map there.
 */
@PublicApi
public final class Places {

    /** The Tiled object class of places. */
    public static final String CLASS = "place";
    /** Suffix of a map's door place: {@code <map>/door}. */
    public static final String DOOR = "/door";

    private static final class Place {
        String map;
        float x;
        float y;
        float radius;
    }

    private final ObjectMap<String, Place> places = new ObjectMap<>();

    /** Adds (or moves) a place. Returns this. */
    public Places add(String id, String mapId, float x, float y, float radius) {
        Place p = places.get(Objects.requireNonNull(id, "id"));
        if (p == null) {
            p = new Place();
            places.put(id, p);
        }
        p.map = Objects.requireNonNull(mapId, "mapId");
        p.x = x;
        p.y = y;
        p.radius = radius;
        return this;
    }

    /** Adds every {@code place} object of a map. Returns how many. */
    public int addFrom(String mapId, TileMap map) {
        float ppu = map.properties().get("tilewidth", 1, Integer.class) / map.tileWidth();
        int n = 0;
        for (MapLayer layer : map.tiled().getLayers()) {
            for (MapObject o : layer.getObjects()) {
                MapProperties p = o.getProperties();
                if (!CLASS.equals(p.get("type", String.class)) || o.getName() == null) {
                    continue;
                }
                add(o.getName(), mapId, number(p, "x") / ppu, number(p, "y") / ppu, number(p, "radius"));
                n++;
            }
        }
        return n;
    }

    private static float number(MapProperties p, String key) {
        Object v = p.get(key);
        return v instanceof Number n ? n.floatValue() : 0f;
    }

    public boolean has(String id) {
        return places.containsKey(id);
    }

    /** The place's point, or null (out untouched) for an unknown place. */
    public Vector2 find(String id, Vector2 out) {
        Place p = places.get(id);
        return p == null ? null : out.set(p.x, p.y);
    }

    /** The map the place is on, or null. */
    public String mapOf(String id) {
        Place p = places.get(id);
        return p == null ? null : p.map;
    }

    public float radius(String id) {
        Place p = places.get(id);
        return p == null ? 0f : p.radius;
    }

    /** The map's door place ID, or null when it has none. */
    public String door(String mapId) {
        String id = mapId + DOOR;
        return places.containsKey(id) ? id : null;
    }

    /** The IDs of every place, in no particular order. */
    public List<String> ids() {
        List<String> out = new ArrayList<>();
        for (String id : places.keys()) {
            out.add(id);
        }
        return out;
    }
}
