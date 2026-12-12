package dev.ember2d.editor.levelgen;

import com.badlogic.gdx.assets.loaders.resolvers.AbsoluteFileHandleResolver;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TmjMapLoader;
import com.badlogic.gdx.maps.tiled.TmxMapLoader;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.assets.Assets;
import dev.ember2d.assets.AsyncLoad;
import dev.ember2d.editor.project.GameManifest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * The game's assets as the Level Graph preview's generator reads them (F-075): JSON (room sets, tables, pipelines),
 * text (Wang set TSX files) and maps (room maps, tile source maps, samples) by manifest ID, read from the game's files
 * and kept until a file changes ({@link #generation} then increases, so kit-procgen's caches notice). The manifest is
 * asked for each time, so new entries appear.
 */
final class EditorAssets implements Assets, Disposable {

    private final Supplier<GameManifest> manifest;
    private final Map<String, Loaded> cache = new HashMap<>();
    private int generation;

    private record Loaded(Path file, FileTime modified, Object value) {
    }

    EditorAssets(Supplier<GameManifest> manifest) {
        this.manifest = manifest;
    }

    /** Checks the cached files; a changed one is dropped and the generation goes up. */
    void refresh() {
        List<String> stale = new ArrayList<>();
        for (Map.Entry<String, Loaded> e : cache.entrySet()) {
            FileTime now;
            try {
                now = Files.getLastModifiedTime(e.getValue().file());
            } catch (IOException ex) {
                now = null;
            }
            if (!e.getValue().modified().equals(now)) {
                stale.add(e.getKey());
            }
        }
        for (String id : stale) {
            drop(cache.remove(id));
        }
        if (!stale.isEmpty()) {
            generation++;
        }
    }

    @Override
    public <T> T get(String id, Class<T> type) {
        GameManifest m = manifest.get();
        GameManifest.Entry e = m == null ? null : m.entry(id);
        if (e == null) {
            throw new IllegalArgumentException("the manifest has no asset \"" + id + "\"");
        }
        Loaded loaded = cache.get(id);
        if (loaded == null || !type.isInstance(loaded.value())) {
            drop(loaded);
            Path file = m.assetsDir().resolve(e.path()).toAbsolutePath().normalize();
            FileTime modified;
            try {
                modified = Files.getLastModifiedTime(file);
            } catch (IOException ex) {
                throw new IllegalArgumentException("file not found: " + e.path());
            }
            loaded = new Loaded(file, modified, read(file, type));
            cache.put(id, loaded);
        }
        return type.cast(loaded.value());
    }

    private static Object read(Path file, Class<?> type) {
        String path = file.toString();
        if (type == TiledMap.class) {
            return path.endsWith(".tmj") ? new TmjMapLoader(new AbsoluteFileHandleResolver()).load(path)
                    : new TmxMapLoader(new AbsoluteFileHandleResolver()).load(path);
        }
        String text;
        try {
            text = Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new IllegalArgumentException("cannot read " + file.getFileName() + ": " + ex.getMessage());
        }
        if (type == String.class) {
            return text;
        }
        if (type == JsonValue.class) {
            return new JsonReader().parse(text);
        }
        throw new IllegalArgumentException("the preview does not load " + type.getSimpleName() + " assets ("
                + file.getFileName() + ")");
    }

    private static void drop(Loaded l) {
        if (l != null && l.value() instanceof Disposable d) {
            d.dispose();
        }
    }

    @Override
    public TextureRegion region(String id) {
        return null;
    }

    @Override
    public AsyncLoad loadGroup(String group) {
        throw new UnsupportedOperationException("the preview reads files by ID");
    }

    @Override
    public void unloadGroup(String group) {
    }

    @Override
    public boolean isLoaded(String id) {
        return contains(id);
    }

    @Override
    public boolean contains(String id) {
        GameManifest m = manifest.get();
        return m != null && m.entry(id) != null;
    }

    @Override
    public int generation() {
        return generation;
    }

    @Override
    public List<String> ids() {
        GameManifest m = manifest.get();
        return m == null ? List.of() : m.entries().stream().map(GameManifest.Entry::id).toList();
    }

    @Override
    public String path(String id) {
        GameManifest m = manifest.get();
        GameManifest.Entry e = m == null ? null : m.entry(id);
        return e != null ? e.path() : id;
    }

    @Override
    public void dispose() {
        for (Loaded l : cache.values()) {
            drop(l);
        }
        cache.clear();
    }
}
