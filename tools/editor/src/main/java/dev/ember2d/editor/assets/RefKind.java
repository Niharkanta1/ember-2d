package dev.ember2d.editor.assets;

/** What an {@link AssetRef} points at (F-055). */
public enum RefKind {
    /** A manifest asset ID. */
    ID,
    /** A file path relative to the user (Tiled tilesets, images, templates). */
    FILE_PATH,
    /** A prefab ID (an entity's {@code prefab}, a Tiled object's class). */
    PREFAB
}
