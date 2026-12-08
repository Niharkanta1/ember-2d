package dev.ember2d.editor.assets;

import java.util.List;

/**
 * One file or manifest entry in the Assets panel (F-054).
 *
 * @param path     the path under the assets folder, with '/'
 * @param id       the manifest ID; for a file not in the manifest, the ID Update Manifest would give it; else null
 * @param type     the manifest type, or the suggested one, or null
 * @param groups   the manifest groups (empty when not in the manifest)
 * @param bytes    the file size (0 for a missing file)
 * @param loadedBy the asset file that loads this one (status {@code LOADED_BY_OTHER}), else null
 * @param fontSize the manifest's {@code font.size} for a FreeType font, else 0
 */
public record AssetItem(String path, String id, String type, List<String> groups, long bytes, AssetStatus status,
                        String loadedBy, int fontSize) {

    public AssetItem {
        groups = List.copyOf(groups);
    }

    /** The file name. */
    public String name() {
        return path.substring(path.lastIndexOf('/') + 1);
    }

    /** The folder, with a trailing '/', or "" at the root. */
    public String folder() {
        int slash = path.lastIndexOf('/');
        return slash < 0 ? "" : path.substring(0, slash + 1);
    }
}
