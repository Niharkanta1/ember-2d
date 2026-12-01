package dev.ember2d.kit.procgen.build;

import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember2d.core.PublicApi;

/**
 * The objects a generated level places (F-040): prefabs (the object class), lights, places, markers. Positions are in
 * cells (x right, y up; 0.5 is a cell's middle). {@link MapBuilder} writes them as Tiled objects, so {@code MapSpawner}
 * spawns them as for hand-made maps.
 */
@PublicApi
public final class PlacedObjects {

    /** One placed object. */
    public static final class PlacedObject {
        /** The object class: a prefab ID, {@code place}, {@code cover}, ... */
        public final String type;
        public String name;
        public float x;
        public float y;
        /** The object layer it goes on: {@link MapBuilder#MARKERS} (not spawned) for places and cover points. */
        public String layer;
        public final ObjectMap<String, Object> properties = new ObjectMap<>();

        public PlacedObject(String type, float x, float y) {
            this.type = type;
            this.x = x;
            this.y = y;
            layer = "place".equals(type) || "cover".equals(type) ? MapBuilder.MARKERS : "objects";
        }
    }

    private final Array<PlacedObject> objects = new Array<>();

    /** Adds an object at a cell position; returns it. */
    public PlacedObject add(String type, float x, float y) {
        PlacedObject o = new PlacedObject(type, x, y);
        objects.add(o);
        return o;
    }

    public Array<PlacedObject> all() {
        return objects;
    }

    public int size() {
        return objects.size;
    }

    /** How many of a type. */
    public int count(String type) {
        int n = 0;
        for (PlacedObject o : objects) {
            if (o.type.equals(type)) {
                n++;
            }
        }
        return n;
    }

    public void clear() {
        objects.clear();
    }

    public void copyFrom(PlacedObjects other) {
        objects.clear();
        for (PlacedObject o : other.objects) {
            PlacedObject c = add(o.type, o.x, o.y);
            c.name = o.name;
            c.layer = o.layer;
            c.properties.putAll(o.properties);
        }
    }

    /** Adds the objects' types, layers and positions to a {@link Checksum}. */
    public long checksum(long h) {
        for (PlacedObject o : objects) {
            h = Checksum.add(h, o.type);
            h = Checksum.add(h, o.layer);
            h = Checksum.add(h, Math.round(o.x * 16f));
            h = Checksum.add(h, Math.round(o.y * 16f));
        }
        return h;
    }
}
