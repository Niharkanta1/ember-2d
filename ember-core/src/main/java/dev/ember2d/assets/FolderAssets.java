package dev.ember2d.assets;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.Disposable;
import dev.ember2d.assets.internal.AssetManifest;
import dev.ember2d.assets.internal.GdxAssets;
import dev.ember2d.core.PublicApi;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * A game's assets read from its assets folder by a tool outside the running game, such as the editor's Scene View
 * (F-050). It uses the game's {@code manifest.json} and the runtime's own loaders, IDs and fallbacks, so a tool sees
 * the same maps, regions and fonts as the game. Load a group with {@code loadGroup(group).finish()}; {@link #dispose()}
 * releases everything. Games use {@code context.assets()} instead; they never open asset folders.
 */
@PublicApi
public final class FolderAssets implements Assets, Disposable {

    /** The manifest file name at the assets root. */
    public static final String MANIFEST = "manifest.json";

    private final GdxAssets assets;

    private FolderAssets(GdxAssets assets) {
        this.assets = assets;
    }

    /**
     * Reads {@value #MANIFEST} from an absolute assets folder; nothing is loaded yet.
     *
     * @throws AssetLoadException if the folder or the manifest is missing, or the manifest is invalid
     */
    public static FolderAssets open(String assetsDir) {
        return new FolderAssets(GdxAssets.load(MANIFEST, Objects.requireNonNull(assetsDir, "assetsDir")));
    }

    /** The groups that list this ID, in manifest order; empty for an unknown ID. */
    public List<String> groupsOf(String id) {
        AssetManifest.Entry entry = assets.manifest().find(id);
        return entry == null ? List.of() : List.copyOf(entry.groups());
    }

    /** The manifest type of this ID ({@code "texture"}, {@code "atlas"}, {@code "map"}…), or null for an unknown ID. */
    public String typeOf(String id) {
        AssetManifest.Entry entry = assets.manifest().find(id);
        return entry == null ? null : entry.type().name().toLowerCase(Locale.ROOT);
    }

    @Override
    public <T> T get(String id, Class<T> type) {
        return assets.get(id, type);
    }

    @Override
    public TextureRegion region(String id) {
        return assets.region(id);
    }

    @Override
    public AsyncLoad loadGroup(String group) {
        return assets.loadGroup(group);
    }

    @Override
    public void unloadGroup(String group) {
        assets.unloadGroup(group);
    }

    @Override
    public boolean isLoaded(String id) {
        return assets.isLoaded(id);
    }

    @Override
    public boolean contains(String id) {
        return assets.contains(id);
    }

    @Override
    public List<String> ids() {
        return assets.ids();
    }

    @Override
    public String path(String id) {
        return assets.path(id);
    }

    @Override
    public void dispose() {
        assets.dispose();
    }
}
