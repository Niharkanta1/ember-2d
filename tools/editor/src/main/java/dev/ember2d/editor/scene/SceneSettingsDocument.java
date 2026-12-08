package dev.ember2d.editor.scene;

/**
 * The editable {@code settings} of a scene file (F-046): map, camera start/zoom/bounds, music and the
 * {@code lighting} block (F-060, null when the file has none). Values that are
 * not set are null ({@code map}, {@code zoom}, {@code music}), false ({@code cameraPositionSet}) or
 * {@link BoundsMode#NONE}. Fade and loop only matter when {@code music} is set; the custom rectangle only when the
 * bounds mode is {@link BoundsMode#CUSTOM}.
 */
public record SceneSettingsDocument(String map, boolean cameraPositionSet, float cameraX, float cameraY, Float zoom,
                             BoundsMode bounds, float boundsX, float boundsY, float boundsWidth, float boundsHeight,
                             String music, float musicFade, boolean musicLoop,
                             SceneLightingDocument lighting) {

    public enum BoundsMode { NONE, MAP, CUSTOM }

    static final SceneSettingsDocument NONE = new SceneSettingsDocument(null, false, 0f, 0f, null, BoundsMode.NONE,
            0f, 0f, 0f, 0f, null, 0f, true, null);

    public SceneSettingsDocument {
        map = optional(map);
        music = optional(music);
        bounds = bounds == null ? BoundsMode.NONE : bounds;
        finite(cameraX, "camera x");
        finite(cameraY, "camera y");
        if (zoom != null && (!(zoom > 0f) || zoom.isInfinite())) {
            throw new IllegalArgumentException("Camera zoom must be a number > 0.");
        }
        finite(boundsX, "bounds x");
        finite(boundsY, "bounds y");
        finite(boundsWidth, "bounds width");
        finite(boundsHeight, "bounds height");
        if (bounds == BoundsMode.CUSTOM && (!(boundsWidth > 0f) || !(boundsHeight > 0f))) {
            throw new IllegalArgumentException("Camera bounds width and height must be > 0.");
        }
        if (!(musicFade >= 0f) || Float.isInfinite(musicFade)) {
            throw new IllegalArgumentException("Music fade must be a number of seconds >= 0.");
        }
    }

    public SceneSettingsDocument withMap(String id) {
        return new SceneSettingsDocument(id, cameraPositionSet, cameraX, cameraY, zoom, bounds, boundsX, boundsY,
                boundsWidth, boundsHeight, music, musicFade, musicLoop, lighting);
    }

    public SceneSettingsDocument withCameraPosition(boolean set, float x, float y) {
        return new SceneSettingsDocument(map, set, x, y, zoom, bounds, boundsX, boundsY, boundsWidth, boundsHeight,
                music, musicFade, musicLoop, lighting);
    }

    public SceneSettingsDocument withZoom(Float value) {
        return new SceneSettingsDocument(map, cameraPositionSet, cameraX, cameraY, value, bounds, boundsX, boundsY,
                boundsWidth, boundsHeight, music, musicFade, musicLoop, lighting);
    }

    public SceneSettingsDocument withBounds(BoundsMode mode, float x, float y, float width, float height) {
        return new SceneSettingsDocument(map, cameraPositionSet, cameraX, cameraY, zoom, mode, x, y, width, height,
                music, musicFade, musicLoop, lighting);
    }

    public SceneSettingsDocument withMusic(String id, float fade, boolean loop) {
        return new SceneSettingsDocument(map, cameraPositionSet, cameraX, cameraY, zoom, bounds, boundsX, boundsY,
                boundsWidth, boundsHeight, id, fade, loop, lighting);
    }

    /** Sets the lighting block (F-060); null removes it. */
    public SceneSettingsDocument withLighting(SceneLightingDocument value) {
        return new SceneSettingsDocument(map, cameraPositionSet, cameraX, cameraY, zoom, bounds, boundsX, boundsY,
                boundsWidth, boundsHeight, music, musicFade, musicLoop, value);
    }

    /** Whether nothing is set, so the file needs no {@code settings} block. */
    boolean isEmpty() {
        return map == null && !cameraPositionSet && zoom == null && bounds == BoundsMode.NONE && music == null
                && lighting == null;
    }

    /** A problem the game would report, or null: bounds "map" needs a map. */
    public String problem() {
        return bounds == BoundsMode.MAP && map == null ? "Camera bounds \"map\" needs a map." : null;
    }

    private static String optional(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static void finite(float value, String description) {
        if (!Float.isFinite(value)) {
            throw new IllegalArgumentException("The " + description + " must be a finite number.");
        }
    }
}
