package dev.ember2d.scene;

import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.core.PublicApi;
import dev.ember2d.data.SceneSettings;
import dev.ember2d.tilemap.TileMap;

/** What {@link SceneLoader#load} applied (F-046). Holds references only; nothing to dispose. */
@PublicApi
public final class LoadedScene {

    private final SceneSettings settings;
    private final TileMap map;
    private final IntArray mapEntities;
    private final IntArray entities;
    private final Rectangle cameraBounds;

    LoadedScene(SceneSettings settings, TileMap map, IntArray mapEntities, IntArray entities, Rectangle cameraBounds) {
        this.settings = settings;
        this.map = map;
        this.mapEntities = mapEntities;
        this.entities = entities;
        this.cameraBounds = cameraBounds;
    }

    /** The scene file's settings. */
    public SceneSettings settings() {
        return settings;
    }

    /** The loaded map (for collision and other game code), or null when the scene names none. */
    public TileMap map() {
        return map;
    }

    /** Entities spawned from the map's objects, in map order (empty without a map). */
    public IntArray mapEntities() {
        return mapEntities;
    }

    /** Entities spawned from the scene file, in file order. */
    public IntArray entities() {
        return entities;
    }

    /**
     * The camera bounds in world units ({@code "map"} resolved to the map's bounds), or null when unset. Give it to
     * a {@code CameraFollow} added later in code; followers that existed at load time already have it.
     */
    public Rectangle cameraBounds() {
        return cameraBounds == null ? null : new Rectangle(cameraBounds);
    }
}
