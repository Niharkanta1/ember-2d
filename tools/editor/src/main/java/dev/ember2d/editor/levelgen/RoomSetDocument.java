package dev.ember2d.editor.levelgen;

import dev.ember2d.editor.io.JsonTree;
import dev.ember2d.editor.map.MapFiles;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * A room set file ({@code rooms/<set>.rooms.json}, F-040) as the Room Set tab edits it (F-074): the rooms in order,
 * each a room map asset with optional overrides of the map's own {@code tags}, {@code weight}, {@code min},
 * {@code max} and {@code difficulty}. Other fields and the file's layout are kept; every edit is one undo step; saving
 * writes a temporary file first.
 */
public final class RoomSetDocument {

    /** The overrides an entry can carry, in the order they are written. */
    public static final List<String> OVERRIDES = List.of("tags", "weight", "min", "max", "difficulty");
    private static final Set<String> INTS = Set.of("min", "max");
    private static final int HISTORY = 100;

    /** One room of the set. Null overrides use the map's own value. */
    public record Entry(String map, List<String> tags, Float weight, Integer min, Integer max, Float difficulty) {
    }

    private final Path file;
    private JsonTree.Node root;
    private final Deque<JsonTree.Node> undo = new ArrayDeque<>();
    private final Deque<JsonTree.Node> redo = new ArrayDeque<>();
    private String savedText;
    private int version;

    private RoomSetDocument(Path file, JsonTree.Node root, String savedText) {
        this.file = file;
        this.root = root;
        this.savedText = savedText;
    }

    /**
     * Reads a room set.
     *
     * @throws IOException when the file cannot be read or is not a JSON object (the message names the file)
     */
    public static RoomSetDocument load(Path file) throws IOException {
        String text = Files.readString(file, StandardCharsets.UTF_8);
        JsonTree.Node root = JsonTree.parse(text, file.getFileName().toString());
        if (root.type != JsonTree.Type.OBJECT) {
            throw new IOException(file.getFileName() + ": a room set is a JSON object");
        }
        return new RoomSetDocument(file, root, JsonTree.write(root));
    }

    /** The text of a new, empty set. */
    public static String emptySet() {
        return "{\n \"version\": 1,\n \"rooms\": []\n}\n";
    }

    public Path file() {
        return file;
    }

    /** Changes with every edit, undo and redo. */
    public int version() {
        return version;
    }

    /** The file's text as it would be saved. */
    public String text() {
        return JsonTree.write(root);
    }

    public boolean dirty() {
        return !text().equals(savedText);
    }

    public List<Entry> entries() {
        List<Entry> out = new ArrayList<>();
        JsonTree.Node rooms = root.get("rooms");
        if (rooms == null || rooms.items == null) {
            return out;
        }
        for (JsonTree.Node e : rooms.items) {
            if (e.type != JsonTree.Type.OBJECT) {
                out.add(new Entry(null, null, null, null, null, null));
                continue;
            }
            List<String> tags = null;
            JsonTree.Node t = e.get("tags");
            if (t != null && t.items != null) {
                tags = new ArrayList<>();
                for (JsonTree.Node tag : t.items) {
                    tags.add(tag.text);
                }
            }
            out.add(new Entry(e.string("map", null), tags, floatOf(e.get("weight")), intOf(e.get("min")),
                    intOf(e.get("max")), floatOf(e.get("difficulty"))));
        }
        return out;
    }

    /** The map asset IDs of the set's rooms, in order (entries without a map left out). */
    public List<String> maps() {
        return entries().stream().map(Entry::map).filter(Objects::nonNull).toList();
    }

    // ------------------------------------------------------------------ edits

    /** Adds a room map at the end. */
    public void add(String mapId) {
        if (mapId == null || mapId.isBlank()) {
            throw new IllegalArgumentException("Pick a room map");
        }
        edit(() -> {
            JsonTree.Node e = JsonTree.Node.object();
            e.put("map", JsonTree.Node.string(mapId));
            rooms().items.add(e);
        });
    }

    public void remove(int index) {
        check(index);
        edit(() -> rooms().items.remove(index));
    }

    /** Moves an entry to another place in the list. */
    public void move(int from, int to) {
        check(from);
        int target = Math.max(0, Math.min(entries().size() - 1, to));
        if (target == from) {
            return;
        }
        edit(() -> {
            List<JsonTree.Node> items = rooms().items;
            JsonTree.Node e = items.remove(from);
            items.add(target, e);
        });
    }

    /**
     * Sets an override ({@code weight}, {@code min}, {@code max} or {@code difficulty} as a number, {@code tags} as a
     * comma-separated list) or removes it (value null or blank).
     *
     * @throws IllegalArgumentException for an unknown key or a value the runtime would not read
     */
    public void setOverride(int index, String key, String value) {
        check(index);
        if (!OVERRIDES.contains(key)) {
            throw new IllegalArgumentException("Unknown override " + key);
        }
        JsonTree.Node v = null;
        if (value != null && !value.isBlank()) {
            String s = value.trim();
            if (key.equals("tags")) {
                v = JsonTree.Node.array();
                for (String t : s.split(",")) {
                    if (!t.isBlank()) {
                        v.items.add(JsonTree.Node.string(t.trim()));
                    }
                }
            } else {
                try {
                    if (INTS.contains(key)) {
                        int n = Integer.parseInt(s);
                        if (n < 0) {
                            throw new IllegalArgumentException(key + " must be 0 or more");
                        }
                        v = JsonTree.Node.number(n);
                    } else {
                        float f = Float.parseFloat(s);
                        if (key.equals("weight") && f <= 0f || Float.isNaN(f) || Float.isInfinite(f)) {
                            throw new IllegalArgumentException(key + " must be a number" + (key.equals("weight")
                                    ? " above 0" : ""));
                        }
                        v = JsonTree.Node.number(format(f));
                    }
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException(key + ": not a number (" + value + ")");
                }
            }
        }
        JsonTree.Node value2 = v;
        edit(() -> {
            JsonTree.Node e = rooms().items.get(index);
            if (value2 == null) {
                e.put(key, null);
                return;
            }
            if (e.get(key) != null) {
                e.fields.put(key, value2);   // in place, the key keeps its position
                return;
            }
            // a new key goes after "map" and the overrides before it in OVERRIDES order
            java.util.LinkedHashMap<String, JsonTree.Node> copy = new java.util.LinkedHashMap<>(e.fields);
            e.fields.clear();
            boolean placed = false;
            int rank = OVERRIDES.indexOf(key);
            for (Map.Entry<String, JsonTree.Node> f : copy.entrySet()) {
                int r = OVERRIDES.indexOf(f.getKey());
                if (!placed && r > rank) {
                    e.fields.put(key, value2);
                    placed = true;
                }
                e.fields.put(f.getKey(), f.getValue());
            }
            if (!placed) {
                e.fields.put(key, value2);
            }
        });
    }

    private JsonTree.Node rooms() {
        JsonTree.Node rooms = root.get("rooms");
        if (rooms == null || rooms.type != JsonTree.Type.ARRAY) {
            rooms = JsonTree.Node.array();
            root.put("rooms", rooms);
        }
        return rooms;
    }

    private void check(int index) {
        if (index < 0 || index >= entries().size()) {
            throw new IllegalArgumentException("No room " + index);
        }
    }

    private void edit(Runnable change) {
        JsonTree.Node before = root.copy();
        change.run();
        undo.push(before);
        while (undo.size() > HISTORY) {
            undo.removeLast();
        }
        redo.clear();
        version++;
    }

    public boolean canUndo() {
        return !undo.isEmpty();
    }

    public boolean canRedo() {
        return !redo.isEmpty();
    }

    public boolean undo() {
        if (undo.isEmpty()) {
            return false;
        }
        redo.push(root);
        root = undo.pop();
        version++;
        return true;
    }

    public boolean redo() {
        if (redo.isEmpty()) {
            return false;
        }
        undo.push(root);
        root = redo.pop();
        version++;
        return true;
    }

    /** Writes the file (a temporary file first, then replaced). */
    public void save() throws IOException {
        String text = text();
        MapFiles.writeAll(Map.of(file, text.getBytes(StandardCharsets.UTF_8)));
        savedText = text;
    }

    private static Float floatOf(JsonTree.Node n) {
        if (n == null || n.type != JsonTree.Type.NUMBER) {
            return null;
        }
        return Float.parseFloat(n.text);
    }

    private static Integer intOf(JsonTree.Node n) {
        if (n == null || n.type != JsonTree.Type.NUMBER) {
            return null;
        }
        return (int) Double.parseDouble(n.text);
    }

    static String format(float f) {
        if (f == Math.rint(f) && Math.abs(f) < 1e9) {
            return Long.toString((long) f);
        }
        String s = String.format(Locale.ROOT, "%.4f", f).replaceAll("0+$", "");
        return s.endsWith(".") ? s.substring(0, s.length() - 1) : s;
    }
}
