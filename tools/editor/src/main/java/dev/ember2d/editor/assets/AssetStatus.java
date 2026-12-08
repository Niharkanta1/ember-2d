package dev.ember2d.editor.assets;

/** Where an asset file stands against the manifest (F-054). */
public enum AssetStatus {
    /** Listed in the manifest and present. */
    OK,
    /** An asset file Update Manifest would add. */
    NOT_IN_MANIFEST,
    /** A manifest entry whose file does not exist. */
    MISSING_FILE,
    /** A file another asset loads itself (an atlas page, a particle image, a tileset image). */
    LOADED_BY_OTHER,
    /** A file that is not an asset of its own (notes, licences, Tiled project files). */
    OTHER
}
