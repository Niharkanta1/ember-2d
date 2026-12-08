package dev.ember2d.data;

import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import dev.ember2d.core.PublicApi;

/**
 * The validated {@code settings} of a scene file (F-046): the map to load, the camera's start, zoom and bounds, the
 * music, and the scene's lighting (F-060). Every part is optional; null (or false) means "not set". Read with {@link SceneSpawner#settings} and
 * applied by {@code ember.scene.SceneLoader}.
 */
@PublicApi
public final class SceneSettings {

    static final SceneSettings NONE = new SceneSettings(null, null, null, false, null, null, 0f, true, null);

    private final String map;
    private final Vector2 cameraPosition;
    private final Float cameraZoom;
    private final boolean cameraBoundsFromMap;
    private final Rectangle cameraBounds;
    private final String music;
    private final float musicFade;
    private final boolean musicLoop;
    private final SceneLightingData lighting;

    SceneSettings(String map, Vector2 cameraPosition, Float cameraZoom, boolean cameraBoundsFromMap,
                  Rectangle cameraBounds, String music, float musicFade, boolean musicLoop,
                  SceneLightingData lighting) {
        this.map = map;
        this.cameraPosition = cameraPosition == null ? null : new Vector2(cameraPosition);
        this.cameraZoom = cameraZoom;
        this.cameraBoundsFromMap = cameraBoundsFromMap;
        this.cameraBounds = cameraBounds == null ? null : new Rectangle(cameraBounds);
        this.music = music;
        this.musicFade = musicFade;
        this.musicLoop = musicLoop;
        this.lighting = lighting;
    }

    /** Manifest ID of the Tiled map to load, or null. */
    public String map() {
        return map;
    }

    /** Where the camera starts (a copy), or null to leave it where it is. */
    public Vector2 cameraPosition() {
        return cameraPosition == null ? null : new Vector2(cameraPosition);
    }

    /** The camera zoom, or null to leave it unchanged. */
    public Float cameraZoom() {
        return cameraZoom;
    }

    /** Whether the camera bounds are the map's bounds ({@code "bounds": "map"}). */
    public boolean cameraBoundsFromMap() {
        return cameraBoundsFromMap;
    }

    /** Custom camera bounds in world units (a copy), or null. Null too when the bounds come from the map. */
    public Rectangle cameraBounds() {
        return cameraBounds == null ? null : new Rectangle(cameraBounds);
    }

    /** Manifest ID of the music to play, or null to leave the music alone. */
    public String music() {
        return music;
    }

    /** Fade-in of the music in seconds (default 0). */
    public float musicFade() {
        return musicFade;
    }

    /** Whether the music loops (default true). */
    public boolean musicLoop() {
        return musicLoop;
    }

    /**
     * The scene's {@code lighting} block (F-060), or null when the file has none. Apply it with
     * {@code ember.light.SceneLighting}.
     */
    public SceneLightingData lighting() {
        return lighting;
    }

    @Override
    public String toString() {
        return "SceneSettings[map=" + map + ", cameraPosition=" + cameraPosition + ", cameraZoom=" + cameraZoom
                + ", bounds=" + (cameraBoundsFromMap ? "map" : cameraBounds) + ", music=" + music + "]";
    }
}
