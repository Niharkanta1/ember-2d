package dev.ember2d.kit.procgen.state;

import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.MapLayers;
import com.badlogic.gdx.maps.MapObject;
import com.badlogic.gdx.maps.MapGroupLayer;
import com.badlogic.gdx.maps.tiled.TiledMapImageLayer;
import com.badlogic.gdx.maps.tiled.TiledMapTileLayer;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntMap;
import com.badlogic.gdx.utils.ObjectIntMap;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.GeneratedLevel;
import java.util.ArrayList;
import java.util.List;

/**
 * Generated object IDs and the entities {@code MapSpawner} made from them (F-073): after
 * {@code spawned = new MapSpawner(prefabs).spawn(world, level.map())}, {@code LevelEntities.of(level, spawned)} pairs
 * them, so a game can record "this coin was picked up" as {@code changes.removeObject(ids.genId(entity))}.
 */
@PublicApi
public final class LevelEntities {

    private final ObjectIntMap<String> entities = new ObjectIntMap<>();
    private final IntMap<String> ids = new IntMap<>();

    private LevelEntities() {
    }

    /**
     * @param level a finished level ({@link GeneratedLevel#map()} built)
     * @param spawned what {@code MapSpawner.spawn(world, level.map())} returned (entities in map order)
     * @throws IllegalArgumentException if {@code spawned} does not match the map's spawnable objects
     */
    public static LevelEntities of(GeneratedLevel level, IntArray spawned) {
        List<MapObject> spawnable = new ArrayList<>();
        collect(level.map().tiled().getLayers(), spawnable);
        if (spawnable.size() != spawned.size) {
            throw new IllegalArgumentException("LevelEntities: " + spawned.size + " entities for " + spawnable.size()
                    + " spawnable objects (pass exactly what MapSpawner.spawn returned for this level's map)");
        }
        LevelEntities out = new LevelEntities();
        for (int i = 0; i < spawned.size; i++) {
            Object id = spawnable.get(i).getProperties().get("genId");
            if (id instanceof String s) {
                out.entities.put(s, spawned.get(i));
                out.ids.put(spawned.get(i), s);
            }
        }
        return out;
    }

    /** The entity made from a generated or added object, or -1. */
    public int entity(String genId) {
        return entities.get(genId, -1);
    }

    /** The generated object ID an entity was made from, or null. */
    public String genId(int entity) {
        return ids.get(entity);
    }

    /** Pairs taken out when the game destroys an entity (optional; keeps lookups exact). */
    public void forget(int entity) {
        String id = ids.remove(entity);
        if (id != null) {
            entities.remove(id, -1);
        }
    }

    public int size() {
        return ids.size;
    }

    /** The objects MapSpawner spawns, in its order: object layers (groups included) not marked spawn = false. */
    private static void collect(MapLayers layers, List<MapObject> out) {
        for (MapLayer layer : layers) {
            if (layer instanceof MapGroupLayer group) {
                collect(group.getLayers(), out);
            } else if (!(layer instanceof TiledMapTileLayer) && !(layer instanceof TiledMapImageLayer)
                    && !Boolean.FALSE.equals(layer.getProperties().get("spawn"))
                    && !"false".equals(layer.getProperties().get("spawn"))) {
                for (MapObject object : layer.getObjects()) {
                    String type = object.getProperties().get("type", String.class);
                    if (type != null && !type.isBlank()) {
                        out.add(object);
                    }
                }
            }
        }
    }
}
