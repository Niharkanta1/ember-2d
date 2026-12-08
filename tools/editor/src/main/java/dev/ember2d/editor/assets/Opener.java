package dev.ember2d.editor.assets;

/**
 * How to open the user of a reference (F-055).
 *
 * @param kind what to open
 * @param file the file, relative to the assets folder
 * @param key  the entity ID ({@link Kind#SCENE_ENTITY}) or prefab ID ({@link Kind#PREFAB}); else null
 */
public record Opener(Kind kind, String file, String key) {

    /** What to open. */
    public enum Kind { SCENE_ENTITY, PREFAB, MAP, ANIMATION, MATERIAL, ASSET }

    public static Opener asset(String file) {
        return new Opener(Kind.ASSET, file, null);
    }
}
