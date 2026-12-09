package dev.ember2d.kit.procgen.state;

import dev.ember2d.core.Log;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import dev.ember2d.kit.procgen.build.TileLayers;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Changes made to a generated level in play (F-073), by layer cell and by generated object ID ({@code genId}): tiles
 * set or cleared, objects removed, moved, changed or added. A later change replaces an earlier one for the same cell
 * or object. Games record them as play goes on; {@link LevelState} saves them and a restore applies them again.
 */
@PublicApi
public final class LevelChanges {

    private static final Log LOG = Log.get("procgen");

    /** Value types of a changed object property. */
    enum ValueType { STRING, INT, FLOAT, BOOL }

    /** One object's changes. */
    static final class ObjectChange {
        final String genId;
        boolean removed;
        boolean moved;
        float x;
        float y;
        /** For added objects: type and layer (null otherwise). */
        String addedType;
        String addedLayer;
        final Map<String, Object> properties = new LinkedHashMap<>();

        ObjectChange(String genId) {
            this.genId = genId;
        }

        boolean added() {
            return addedType != null;
        }
    }

    /** "layer" + '\u0000' + x + ',' + y to gid, in recording order (a later change for a cell moves it to the end). */
    final Map<String, Integer> tiles = new LinkedHashMap<>();
    final Map<String, ObjectChange> objects = new LinkedHashMap<>();
    int nextAdded = 1;

    /** Sets a cell of a tile layer; {@code gid} 0 clears it. */
    public void setTile(String layer, int x, int y, int gid) {
        String key = tileKey(layer, x, y);
        tiles.remove(key);
        tiles.put(key, gid);
    }

    /** Removes a generated (or added) object. Removing an added object forgets it. */
    public void removeObject(String genId) {
        ObjectChange c = change(genId);
        if (c.added()) {
            objects.remove(genId);
            return;
        }
        c.removed = true;
        c.moved = false;
        c.properties.clear();
    }

    /** Moves an object, in cells as placed (y up). */
    public void moveObject(String genId, float x, float y) {
        ObjectChange c = change(genId);
        c.moved = true;
        c.x = x;
        c.y = y;
    }

    public void setProperty(String genId, String key, String value) {
        change(genId).properties.put(key, value);
    }

    public void setProperty(String genId, String key, int value) {
        change(genId).properties.put(key, value);
    }

    public void setProperty(String genId, String key, float value) {
        change(genId).properties.put(key, value);
    }

    public void setProperty(String genId, String key, boolean value) {
        change(genId).properties.put(key, value);
    }

    /**
     * Adds an object (a dropped item, a placed bomb); returns its ID {@code "+<k>"} for the other calls.
     *
     * @param layer its object layer, or null for the type's default ({@code objects}, or {@code markers} for places)
     */
    public String addObject(String type, String layer, float x, float y) {
        String id = "+" + nextAdded++;
        ObjectChange c = new ObjectChange(id);
        c.addedType = type;
        c.addedLayer = layer;
        c.moved = true;
        c.x = x;
        c.y = y;
        objects.put(id, c);
        return id;
    }

    public boolean isEmpty() {
        return tiles.isEmpty() && objects.isEmpty();
    }

    /** Recorded changes: changed cells plus changed, removed or added objects. */
    public int size() {
        return tiles.size() + objects.size();
    }

    /** Whether the object was removed in play. */
    public boolean isRemoved(String genId) {
        ObjectChange c = objects.get(genId);
        return c != null && c.removed;
    }

    /** IDs of the objects added in play, in order. */
    public List<String> added() {
        List<String> out = new ArrayList<>();
        for (ObjectChange c : objects.values()) {
            if (c.added()) {
                out.add(c.genId);
            }
        }
        return Collections.unmodifiableList(out);
    }

    /**
     * Applies the changes to a generated level's data, before {@link GeneratedLevel#finish} builds the map. A change for
     * a layer or object the level does not have is skipped and logged.
     */
    public void applyTo(GeneratedLevel level) {
        TileLayers layers = level.layers();
        int w = level.grid().width();
        int h = level.grid().height();
        for (Map.Entry<String, Integer> e : tiles.entrySet()) {
            String key = e.getKey();
            int sep = key.indexOf('\u0000');
            int comma = key.indexOf(',', sep);
            String name = key.substring(0, sep);
            int x = Integer.parseInt(key.substring(sep + 1, comma));
            int y = Integer.parseInt(key.substring(comma + 1));
            TileLayers.Layer layer = layers.find(name);
            if (layer == null || x < 0 || y < 0 || x >= w || y >= h) {
                LOG.warn(level.sourceId() + ": skipped a saved tile change at " + name + " " + x + "," + y
                        + " (no such layer or cell)");
                continue;
            }
            layer.set(x, y, e.getValue());
        }
        PlacedObjects placed = level.objects();
        Map<String, PlacedObjects.PlacedObject> byId = new LinkedHashMap<>();
        for (PlacedObjects.PlacedObject o : placed.all()) {
            if (o.genId != null) {
                byId.put(o.genId, o);
            }
        }
        for (ObjectChange c : objects.values()) {
            PlacedObjects.PlacedObject o;
            if (c.added()) {
                o = placed.add(c.addedType, c.x, c.y);
                if (c.addedLayer != null) {
                    o.layer = c.addedLayer;   // else the default layer for the type
                }
                o.genId = c.genId;
            } else {
                o = byId.get(c.genId);
                if (o == null) {
                    LOG.warn(level.sourceId() + ": skipped a saved change of object " + c.genId + " (not in the level)");
                    continue;
                }
                if (c.removed) {
                    placed.all().removeValue(o, true);
                    continue;
                }
                if (c.moved) {
                    o.x = c.x;
                    o.y = c.y;
                }
            }
            for (Map.Entry<String, Object> p : c.properties.entrySet()) {
                o.properties.put(p.getKey(), p.getValue());
            }
        }
    }

    private ObjectChange change(String genId) {
        if (genId == null || genId.isEmpty()) {
            throw new IllegalArgumentException("genId: an object ID is required");
        }
        ObjectChange c = objects.get(genId);
        if (c == null) {
            c = new ObjectChange(genId);
            objects.put(genId, c);
        }
        return c;
    }

    static String tileKey(String layer, int x, int y) {
        if (layer == null || layer.isEmpty() || layer.indexOf('\u0000') >= 0) {
            throw new IllegalArgumentException("layer: a layer name is required");
        }
        return layer + '\u0000' + x + ',' + y;
    }
}
