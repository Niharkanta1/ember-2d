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
        /**
         * The size in cells (F-076): 0 by 0 is a point at (x, y); otherwise a rectangle whose lower-left corner is
         * (x, y), such as a room's connector. Part of the checksum only when not 0.
         */
        public float width;
        public float height;
        /** The object layer it goes on: {@link MapBuilder#MARKERS} (not spawned) for places and cover points. */
        public String layer;
        /**
         * A stable ID within the level, {@code "<nodeId>/<k>"} (F-072): set by the generator after the step or graph
         * node that placed the object; kept through copies and merges; not part of the checksum.
         */
        public String genId;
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
            addCopy(o);
        }
    }

    /** Adds a copy of an object (type, name, position, layer, properties and {@code genId}); returns the copy. */
    public PlacedObject addCopy(PlacedObject o) {
        PlacedObject c = add(o.type, o.x, o.y);
        c.name = o.name;
        c.width = o.width;
        c.height = o.height;
        c.layer = o.layer;
        c.genId = o.genId;
        c.properties.putAll(o.properties);
        return c;
    }

    /**
     * Gives every object without a {@code genId} the ID {@code "<owner>/<k>"}, k counting from 0 in list order (F-072).
     */
    public void assignGenIds(String owner) {
        int k = 0;
        for (PlacedObject o : objects) {
            if (o.genId == null) {
                o.genId = owner + "/" + k++;
            }
        }
    }

    /** Adds the objects' types, layers and positions to a {@link Checksum}. */
    public long checksum(long h) {
        for (PlacedObject o : objects) {
            h = Checksum.add(h, o.type);
            h = Checksum.add(h, o.layer);
            h = Checksum.add(h, Math.round(o.x * 16f));
            h = Checksum.add(h, Math.round(o.y * 16f));
            if (o.width != 0f || o.height != 0f) {   // sized objects (F-076); points keep their old checksums
                h = Checksum.add(h, Math.round(o.width * 16f));
                h = Checksum.add(h, Math.round(o.height * 16f));
            }
        }
        return h;
    }
}
