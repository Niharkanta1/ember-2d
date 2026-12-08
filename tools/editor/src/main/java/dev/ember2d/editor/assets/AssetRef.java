package dev.ember2d.editor.assets;

import java.util.List;

/**
 * One reference from a data file to an asset (F-055).
 *
 * @param user     the file that refers, relative to the assets folder with '/'
 * @param location where in it, for people ("scene main · entity "Coin" (a7) · Sprite.regionId")
 * @param target   the asset ID ({@link RefKind#ID}, {@link RefKind#PREFAB}) or the file path ({@link RefKind#FILE_PATH})
 * @param region   the atlas region for {@code atlas/region} values, else null
 * @param kind     what the target is
 * @param state    whether the target exists
 * @param opener   how to open the user
 * @param pointer  the JSON path of the value in {@code user} ({@code #n} for array items); empty for Tiled XML
 */
public record AssetRef(String user, String location, String target, String region, RefKind kind, State state,
        Opener opener, List<String> pointer) {

    /** Whether the target exists. */
    public enum State { OK, MISSING_ID, MISSING_REGION, MISSING_FILE }

    public AssetRef {
        pointer = List.copyOf(pointer);
    }

    /** Whether a rename can rewrite this reference: a JSON data file, not a Tiled file. */
    public boolean rewritable() {
        return kind != RefKind.FILE_PATH && !AssetReferenceIndex.isTiledFile(user);
    }
}
