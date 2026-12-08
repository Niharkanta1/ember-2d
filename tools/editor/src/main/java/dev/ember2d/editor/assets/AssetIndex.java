package dev.ember2d.editor.assets;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.SerializationException;
import dev.ember2d.tools.assets.ManifestTool;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Stream;

/**
 * A game's assets folder joined with its {@code manifest.json} (F-054): every file and every manifest entry, with a
 * status. For files the manifest does not list, the ID and type come from {@link ManifestTool#suggest}, so they are
 * exactly what Update Manifest would add.
 */
public final class AssetIndex {

    private static final String MANIFEST = "manifest.json";

    private final Path assetsDir;
    private final List<AssetItem> items;
    private final List<String> problems;

    private AssetIndex(Path assetsDir, List<AssetItem> items, List<String> problems) {
        this.assetsDir = assetsDir;
        this.items = List.copyOf(items);
        this.problems = List.copyOf(problems);
    }

    /** An empty index, for a folder that could not be read. */
    public static AssetIndex empty(Path assetsDir, String problem) {
        return new AssetIndex(assetsDir, List.of(), problem == null ? List.of() : List.of(problem));
    }

    /**
     * Reads the folder and the manifest. A missing or invalid manifest is a problem, not a failure: every file is then
     * not in the manifest.
     *
     * @throws IOException when the folder cannot be walked
     */
    public static AssetIndex scan(Path assetsDir) throws IOException {
        List<String> problems = new ArrayList<>();
        Map<String, JsonValue> entries = new LinkedHashMap<>();
        Path manifest = assetsDir.resolve(MANIFEST);
        boolean manifestOk = false;
        if (Files.isRegularFile(manifest, LinkOption.NOFOLLOW_LINKS)) {
            try {
                JsonValue root = new JsonReader().parse(Files.readString(manifest, StandardCharsets.UTF_8));
                JsonValue list = root == null ? null : root.get("assets");
                if (list == null || !list.isArray()) {
                    problems.add(MANIFEST + " has no \"assets\" array");
                } else {
                    manifestOk = true;
                    for (JsonValue e = list.child; e != null; e = e.next) {
                        if (e.isObject() && e.has("path")) {
                            entries.putIfAbsent(e.getString("path", ""), e);
                        }
                    }
                }
            } catch (SerializationException e) {
                problems.add(MANIFEST + " is not valid JSON: " + e.getMessage());
            }
        } else {
            problems.add(MANIFEST + " is missing");
        }

        Map<String, ManifestTool.Suggestion> suggestions = Map.of();
        if (manifestOk) {
            try {
                suggestions = ManifestTool.suggest(assetsDir);
            } catch (IOException e) {
                problems.add("Could not work out what Update Manifest would add: " + e.getMessage());
            }
        }

        List<AssetItem> items = new ArrayList<>();
        for (String path : files(assetsDir)) {
            if (path.equals(MANIFEST)) {
                continue;
            }
            long bytes = Files.size(assetsDir.resolve(path));
            JsonValue entry = entries.remove(path);
            if (entry != null) {
                items.add(new AssetItem(path, entry.getString("id", null), entry.getString("type", null),
                        groups(entry), bytes, AssetStatus.OK, null, fontSize(entry)));
                continue;
            }
            ManifestTool.Suggestion s = suggestions.get(path);
            if (s != null && s.loadedBy() != null) {
                items.add(new AssetItem(path, null, null, List.of(), bytes, AssetStatus.LOADED_BY_OTHER,
                        s.loadedBy(), 0));
            } else if (s != null && s.id() != null) {
                items.add(new AssetItem(path, s.id(), s.type(), List.of(), bytes, AssetStatus.NOT_IN_MANIFEST,
                        null, 0));
            } else if (!manifestOk && s == null) {
                items.add(new AssetItem(path, null, null, List.of(), bytes, AssetStatus.NOT_IN_MANIFEST, null, 0));
            } else {
                items.add(new AssetItem(path, null, null, List.of(), bytes, AssetStatus.OTHER, null, 0));
            }
        }
        for (Map.Entry<String, JsonValue> missing : entries.entrySet()) {
            JsonValue e = missing.getValue();
            items.add(new AssetItem(missing.getKey(), e.getString("id", null), e.getString("type", null), groups(e),
                    0, AssetStatus.MISSING_FILE, null, 0));
            problems.add(MANIFEST + ": " + e.getString("id", "?") + " points to " + missing.getKey()
                    + ", which does not exist");
        }
        items.sort((a, b) -> a.path().compareTo(b.path()));
        return new AssetIndex(assetsDir, items, problems);
    }

    public Path assetsDir() {
        return assetsDir;
    }

    /** Every item, sorted by path. */
    public List<AssetItem> items() {
        return items;
    }

    /** Missing files and manifest errors, for the Problems panel. */
    public List<String> problems() {
        return problems;
    }

    /** How many files Update Manifest would add. */
    public int notInManifest() {
        return (int) items.stream().filter(i -> i.status() == AssetStatus.NOT_IN_MANIFEST).count();
    }

    /** Items whose path or ID contains {@code text} (any case) and whose type is {@code type} (null or blank for any). */
    public List<AssetItem> filter(String text, String type) {
        String t = text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
        return items.stream()
                .filter(i -> t.isEmpty() || i.path().toLowerCase(Locale.ROOT).contains(t)
                        || (i.id() != null && i.id().toLowerCase(Locale.ROOT).contains(t)))
                .filter(i -> type == null || type.isBlank() || type.equals(i.type()))
                .toList();
    }

    /** Every type present, sorted. */
    public List<String> types() {
        TreeSet<String> types = new TreeSet<>();
        for (AssetItem i : items) {
            if (i.type() != null) {
                types.add(i.type());
            }
        }
        return List.copyOf(types);
    }

    /** The item at a path, or null. */
    public AssetItem item(String path) {
        return items.stream().filter(i -> i.path().equals(path)).findFirst().orElse(null);
    }

    private static List<String> groups(JsonValue entry) {
        JsonValue g = entry.get("group");
        if (g == null) {
            return List.of("global");
        }
        if (g.isArray()) {
            List<String> out = new ArrayList<>();
            for (JsonValue c = g.child; c != null; c = c.next) {
                out.add(c.asString());
            }
            return out;
        }
        return List.of(g.asString());
    }

    private static int fontSize(JsonValue entry) {
        JsonValue font = entry.get("font");
        return font != null && font.isObject() ? font.getInt("size", 0) : 0;
    }

    private static List<String> files(Path dir) throws IOException {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            return walk.filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS))
                    .map(p -> dir.relativize(p).toString().replace('\\', '/'))
                    .filter(p -> !p.startsWith(".") && !p.contains("/."))
                    .sorted()
                    .toList();
        }
    }
}
