package dev.ember2d.editor.animation;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.TextureAtlas;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.SerializationException;
import dev.ember2d.assets.Assets;
import dev.ember2d.assets.AsyncLoad;
import dev.ember2d.editor.project.GameManifest;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * The runtime's view of a game for the Animation tab (F-058): an {@link Assets} that serves the open animation files'
 * current, unsaved JSON by manifest ID, and the game's textures, atlases and Aseprite JSON from its assets folder. The
 * runtime's {@code AnimationLibrary} and {@code AsmLibrary} run on it unchanged, so their checks and messages are the
 * game's. Owns the textures and atlases it loads (GL thread); {@link #generation()} increases on every edit, which
 * makes the libraries rebuild (their hot reload).
 */
public final class AnimationAssets implements Assets, Disposable {

    private final Map<String, AnimationDocument> documents = new LinkedHashMap<>();
    private final Map<String, String> documentPaths = new HashMap<>();
    private final Map<String, Object> loaded = new HashMap<>();
    private final Map<AnimationDocument, JsonValue> parsed = new HashMap<>();
    private GameManifest manifest;
    private int generation;

    public AnimationAssets(GameManifest manifest) {
        this.manifest = Objects.requireNonNull(manifest, "manifest");
    }

    public GameManifest manifest() {
        return manifest;
    }

    /** The manifest was read again (a task added entries). Loaded files are kept. */
    public void setManifest(GameManifest updated) {
        manifest = Objects.requireNonNull(updated, "updated");
        generation++;
    }

    /**
     * The manifest ID of an animation file: its manifest entry, or the ID the manifest tool will give it
     * ({@code anim.<name>} for clip sets, {@code asm.<name>} for state machines).
     */
    public String idFor(Path file) {
        String rel = relative(file);
        for (GameManifest.Entry e : manifest.entries()) {
            if (e.path().equals(rel)) {
                return e.id();
            }
        }
        String name = file.getFileName().toString();
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".clips.json")) {
            return "anim." + name.substring(0, name.length() - ".clips.json".length());
        }
        if (lower.endsWith(".asm.json")) {
            return "asm." + name.substring(0, name.length() - ".asm.json".length());
        }
        return name;
    }

    /** The path relative to the assets folder, with '/' (as the manifest writes it). */
    public String relative(Path file) {
        Path abs = file.toAbsolutePath().normalize();
        Path dir = manifest.assetsDir().toAbsolutePath().normalize();
        return abs.startsWith(dir) ? dir.relativize(abs).toString().replace('\\', '/') : abs.toString();
    }

    /** Serves this document's JSON for its ID until {@link #remove}; called again after every edit. */
    public void put(String id, Path file, AnimationDocument doc) {
        AnimationDocument old = documents.put(id, doc);
        documentPaths.put(id, relative(file));
        if (old != doc) {
            parsed.remove(old);
            generation++;
        }
    }

    public void remove(String id) {
        AnimationDocument old = documents.remove(id);
        documentPaths.remove(id);
        if (old != null) {
            parsed.remove(old);
            generation++;
        }
    }

    /** The open document served for an ID, or null. */
    public AnimationDocument document(String id) {
        return documents.get(id);
    }

    /** Forgets loaded textures, atlases and JSON (files changed on disk, a Make Clips run); they load again on use. */
    public void reloadFiles() {
        disposeLoaded();
        generation++;
    }

    // ------------------------------------------------------------------ Assets

    @Override
    public <T> T get(String id, Class<T> type) {
        AnimationDocument doc = documents.get(id);
        if (doc != null) {
            if (type != JsonValue.class) {
                throw new IllegalArgumentException("\"" + id + "\" is JSON, not a " + type.getSimpleName());
            }
            JsonValue json = parsed.computeIfAbsent(doc, d -> new JsonReader().parse(d.toJson()));
            return type.cast(json);
        }
        GameManifest.Entry e = manifest.entry(id);
        if (e == null) {
            throw new IllegalArgumentException("Unknown asset \"" + id + "\"");
        }
        Object asset = loaded.get(id);
        if (asset == null) {
            asset = load(e);
            loaded.put(id, asset);
        }
        if (!type.isInstance(asset)) {
            throw new IllegalArgumentException("Asset \"" + id + "\" is a " + e.type() + ", not a "
                    + type.getSimpleName());
        }
        return type.cast(asset);
    }

    private Object load(GameManifest.Entry e) {
        FileHandle file = new FileHandle(manifest.assetsDir().resolve(e.path()).toFile());
        if (!file.exists()) {
            throw new IllegalArgumentException("file not found: " + e.path());
        }
        return switch (e.type()) {
            case "texture" -> new Texture(file);
            case "atlas" -> new TextureAtlas(file);
            case "json", "clips", "asm" -> {
                try {
                    yield new JsonReader().parse(file);
                } catch (SerializationException ex) {
                    throw new IllegalArgumentException("invalid JSON in " + e.path() + ": " + ex.getMessage(), ex);
                }
            }
            default -> throw new IllegalArgumentException("the Animation tab does not load " + e.type() + " assets");
        };
    }

    @Override
    public TextureRegion region(String id) {
        return new TextureRegion(get(id, Texture.class));
    }

    @Override
    public AsyncLoad loadGroup(String group) {
        throw new UnsupportedOperationException("The Animation tab loads assets on use");
    }

    @Override
    public void unloadGroup(String group) {
        // assets are loaded on use and freed by dispose
    }

    @Override
    public boolean isLoaded(String id) {
        return contains(id);
    }

    @Override
    public boolean contains(String id) {
        return documents.containsKey(id) || manifest.entry(id) != null;
    }

    @Override
    public int generation() {
        return generation;
    }

    @Override
    public List<String> ids() {
        List<String> out = new ArrayList<>();
        for (GameManifest.Entry e : manifest.entries()) {
            out.add(e.id());
        }
        for (String id : documents.keySet()) {
            if (!out.contains(id)) {
                out.add(id);
            }
        }
        return out;
    }

    @Override
    public String path(String id) {
        String p = documentPaths.get(id);
        if (p != null) {
            return p;
        }
        GameManifest.Entry e = manifest.entry(id);
        return e == null ? id : e.path();
    }

    /** Manifest IDs of one type ({@code texture}, {@code atlas}, {@code json}, {@code clips}, {@code asm}). */
    public List<String> ids(String type) {
        return manifest.ids(type);
    }

    private void disposeLoaded() {
        for (Object o : loaded.values()) {
            if (o instanceof Disposable d) {
                d.dispose();
            }
        }
        loaded.clear();
    }

    @Override
    public void dispose() {
        disposeLoaded();
        documents.clear();
        parsed.clear();
    }
}
