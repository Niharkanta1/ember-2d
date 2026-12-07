package dev.ember2d.editor.project;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.SerializationException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A game's {@code core/assets/manifest.json} read as plain data (F-046): the editor offers map and music IDs from it
 * and shows a map's asset group. No game classes are loaded.
 */
public record GameManifest(Path assetsDir, List<Entry> entries) {

    /** One manifest entry; {@code group} is the first group when the entry lists several. */
    public record Entry(String id, String type, String group, String path) {
    }

    public GameManifest {
        Objects.requireNonNull(assetsDir, "assetsDir");
        entries = List.copyOf(entries);
    }

    static Path fileFor(ProjectInspector.GameProject game) {
        return assetsDirFor(game).resolve("manifest.json");
    }

    public static Path assetsDirFor(ProjectInspector.GameProject game) {
        return Objects.requireNonNull(game, "game").root().resolve("core/assets");
    }

    /** Reads the manifest of a game. */
    public static GameManifest read(ProjectInspector.GameProject game) throws IOException {
        return read(fileFor(game));
    }

    public static GameManifest read(Path file) throws IOException {
        if (!Files.isRegularFile(file)) {
            throw new IOException("Asset manifest not found: " + file);
        }
        JsonValue root;
        try {
            root = new JsonReader().parse(Files.readString(file, StandardCharsets.UTF_8));
        } catch (SerializationException e) {
            throw new IOException("Invalid JSON in " + file + ": " + e.getMessage(), e);
        }
        JsonValue assets = root == null ? null : root.get("assets");
        if (assets == null || !assets.isArray()) {
            throw new IOException("Asset manifest has no \"assets\" array: " + file);
        }
        List<Entry> entries = new ArrayList<>();
        for (JsonValue e = assets.child; e != null; e = e.next) {
            if (!e.isObject() || !e.has("id") || !e.has("type")) {
                continue;   // the runtime reports malformed entries; the editor only offers valid ones
            }
            JsonValue group = e.get("group");
            String first = group == null ? "global"
                    : group.isArray() ? (group.child == null ? "global" : group.child.asString())
                    : group.asString();
            entries.add(new Entry(e.getString("id"), e.getString("type"), first, e.getString("path", "")));
        }
        return new GameManifest(file.getParent(), entries);
    }

    /** IDs of every entry of this type, in manifest order. */
    public List<String> ids(String type) {
        return entries.stream().filter(e -> e.type().equals(type)).map(Entry::id).toList();
    }

    /** The entry with this ID, or null. */
    public Entry entry(String id) {
        return id == null ? null : entries.stream().filter(e -> e.id().equals(id)).findFirst().orElse(null);
    }
}
