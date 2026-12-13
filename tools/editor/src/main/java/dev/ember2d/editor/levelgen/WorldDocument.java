package dev.ember2d.editor.levelgen;

import dev.ember2d.editor.io.JsonTree;
import dev.ember2d.editor.map.MapFiles;
import dev.ember2d.tilemap.MapWorld;
import dev.ember2d.tilemap.TileMapException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * A Tiled {@code .world} file in the World tab (F-082): the rooms ({@code maps}) with their places and sizes in pixels
 * (y down, as Tiled has them), moved and added in place. Every other field and the order of keys are kept, so the file
 * round-trips through Tiled; every edit is one undo step; overlapping rooms are refused on save.
 */
public final class WorldDocument {

    private static final int HISTORY = 200;

    /** A room of the world: its map file (relative to the world's folder) and its rectangle in pixels. */
    public record Room(int index, String fileName, String name, int x, int y, int width, int height) {

        public boolean overlaps(Room o) {
            return x < o.x + o.width && o.x < x + width && y < o.y + o.height && o.y < y + height;
        }

        public boolean contains(float px, float py) {
            return px >= x && px < x + width && py >= y && py < y + height;
        }
    }

    private final Path file;
    private JsonTree.Node root;
    private final Deque<JsonTree.Node> undo = new ArrayDeque<>();
    private final Deque<JsonTree.Node> redo = new ArrayDeque<>();
    private String savedText;
    private int version;

    private WorldDocument(Path file, JsonTree.Node root) {
        this.file = file.toAbsolutePath().normalize();
        this.root = root;
        this.savedText = JsonTree.write(root);
    }

    /**
     * Reads a world file.
     *
     * @throws IOException when it cannot be read, is not a JSON object or its {@code maps} is malformed
     */
    public static WorldDocument load(Path file) throws IOException {
        return parse(file, Files.readString(file, StandardCharsets.UTF_8));
    }

    /** A world from its text ({@code file} is where it is saved). */
    public static WorldDocument parse(Path file, String text) throws IOException {
        JsonTree.Node root = JsonTree.parse(text, file.getFileName().toString());
        if (root.type != JsonTree.Type.OBJECT) {
            throw new IOException(file.getFileName() + ": a world file is a JSON object");
        }
        JsonTree.Node maps = root.get("maps");
        if (maps == null) {
            root.put("maps", maps = JsonTree.Node.array());
        }
        if (maps.type != JsonTree.Type.ARRAY) {
            throw new IOException(file.getFileName() + ": \"maps\" must be a list");
        }
        int i = 0;
        for (JsonTree.Node m : maps.items) {
            if (m.type != JsonTree.Type.OBJECT || m.string("fileName", "").isBlank()) {
                throw new IOException(file.getFileName() + ": maps[" + i + "] needs a \"fileName\"");
            }
            for (String key : new String[] {"x", "y", "width", "height"}) {
                JsonTree.Node n = m.get(key);
                if (n == null || n.type != JsonTree.Type.NUMBER) {
                    throw new IOException(file.getFileName() + ": maps[" + i + "] " + m.string("fileName", "")
                            + ": \"" + key + "\" must be a number");
                }
            }
            i++;
        }
        return new WorldDocument(file, root);
    }

    /** The text of a new world with one room. */
    public static String newWorld(String fileName, int width, int height) {
        JsonTree.Node root = JsonTree.Node.object();
        JsonTree.Node maps = JsonTree.Node.array();
        maps.items.add(entry(fileName, 0, 0, width, height));
        root.put("maps", maps);
        root.put("onlyShowAdjacentMaps", JsonTree.Node.bool(false));
        root.put("type", JsonTree.Node.string("world"));
        return JsonTree.write(root);
    }

    public Path file() {
        return file;
    }

    /** The world's folder: room file names are relative to it. */
    public Path folder() {
        return file.getParent();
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

    /** Why the runtime cannot read the world as it is (Tiled world {@code patterns}), or null. */
    public String unsupported() {
        JsonTree.Node p = root.get("patterns");
        return p != null && p.items != null && !p.items.isEmpty()
                ? "world \"patterns\" are not supported (list the maps under \"maps\")" : null;
    }

    /** The rooms in file order. */
    public List<Room> rooms() {
        List<Room> out = new ArrayList<>();
        List<JsonTree.Node> items = root.get("maps").items;
        for (int i = 0; i < items.size(); i++) {
            JsonTree.Node m = items.get(i);
            String fileName = m.string("fileName", "");
            out.add(new Room(i, fileName, name(fileName), (int) Math.round(m.number("x", 0)),
                    (int) Math.round(m.number("y", 0)), (int) Math.round(m.number("width", 0)),
                    (int) Math.round(m.number("height", 0))));
        }
        return out;
    }

    /** The room with this name (its map's file name without the extension), or null. */
    public Room room(String name) {
        for (Room r : rooms()) {
            if (r.name().equals(name)) {
                return r;
            }
        }
        return null;
    }

    /** A room's map file. */
    public Path mapFile(Room room) {
        return folder().resolve(room.fileName()).normalize();
    }

    /**
     * Moves a room (pixels, y down).
     *
     * @throws IllegalArgumentException for an unknown room
     */
    public void move(String room, int x, int y) {
        moveAll(Map.of(room, new int[] {x, y}));
    }

    /** Moves several rooms in one undo step; rooms already in place are left alone (no step when none moves). */
    public void moveAll(Map<String, int[]> places) {
        List<JsonTree.Node> items = root.get("maps").items;
        for (String name : places.keySet()) {
            if (room(name) == null) {
                throw new IllegalArgumentException("No room \"" + name + "\" in " + file.getFileName());
            }
        }
        boolean changes = false;
        for (Map.Entry<String, int[]> e : places.entrySet()) {
            Room r = room(e.getKey());
            changes |= r.x() != e.getValue()[0] || r.y() != e.getValue()[1];
        }
        if (!changes) {
            return;
        }
        edit(() -> {
            for (Map.Entry<String, int[]> e : places.entrySet()) {
                JsonTree.Node m = items.get(room(e.getKey()).index());
                m.put("x", JsonTree.Node.number(e.getValue()[0]));
                m.put("y", JsonTree.Node.number(e.getValue()[1]));
            }
        });
    }

    /**
     * Adds a room for a map file (pixels, y down); its file name is written relative to the world's folder.
     *
     * @throws IllegalArgumentException for a size not above 0 or a room of that name already in the world
     */
    public Room addRoom(Path map, int x, int y, int width, int height) {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("A room's size must be > 0 (was " + width + "x" + height + ")");
        }
        String fileName = MapFiles.relative(folder(), map);
        if (room(name(fileName)) != null) {
            throw new IllegalArgumentException("The world already has a room \"" + name(fileName) + "\"");
        }
        edit(() -> root.get("maps").items.add(entry(fileName, x, y, width, height)));
        return rooms().get(rooms().size() - 1);
    }

    /** Sets a room's size (after its map was resized); one undo step. */
    public void resize(String room, int width, int height) {
        Room r = room(room);
        if (r == null || width <= 0 || height <= 0 || r.width() == width && r.height() == height) {
            return;
        }
        edit(() -> {
            JsonTree.Node m = root.get("maps").items.get(r.index());
            m.put("width", JsonTree.Node.number(width));
            m.put("height", JsonTree.Node.number(height));
        });
    }

    private static JsonTree.Node entry(String fileName, int x, int y, int width, int height) {
        JsonTree.Node m = JsonTree.Node.object();
        m.put("fileName", JsonTree.Node.string(fileName));
        m.put("height", JsonTree.Node.number(height));
        m.put("width", JsonTree.Node.number(width));
        m.put("x", JsonTree.Node.number(x));
        m.put("y", JsonTree.Node.number(y));
        return m;
    }

    /** Pairs of rooms that overlap, as "a and b overlap" (empty when none do). */
    public List<String> overlaps() {
        List<String> out = new ArrayList<>();
        List<Room> rooms = rooms();
        for (int i = 0; i < rooms.size(); i++) {
            for (int j = i + 1; j < rooms.size(); j++) {
                if (rooms.get(i).overlaps(rooms.get(j))) {
                    out.add("rooms \"" + rooms.get(i).name() + "\" and \"" + rooms.get(j).name() + "\" overlap");
                }
            }
        }
        return out;
    }

    /** The names of rooms that overlap another. */
    public Set<String> overlapping() {
        Set<String> out = new LinkedHashSet<>();
        List<Room> rooms = rooms();
        for (int i = 0; i < rooms.size(); i++) {
            for (int j = i + 1; j < rooms.size(); j++) {
                if (rooms.get(i).overlaps(rooms.get(j))) {
                    out.add(rooms.get(i).name());
                    out.add(rooms.get(j).name());
                }
            }
        }
        return out;
    }

    /** Why the world cannot be saved (overlapping rooms), or null. */
    public String saveProblem() {
        List<String> overlaps = overlaps();
        return overlaps.isEmpty() ? null : "not saved: " + String.join("; ", overlaps)
                + " (move them apart; the game cannot tell which room the player is in)";
    }

    /**
     * Writes the file (a temporary file first, then replaced).
     *
     * @throws IOException when rooms overlap ({@link #saveProblem}) or the write fails
     */
    public void save() throws IOException {
        String problem = saveProblem();
        if (problem != null) {
            throw new IOException(problem);
        }
        String text = text();
        MapFiles.writeAll(Map.of(file, text.getBytes(StandardCharsets.UTF_8)));
        savedText = text;
    }

    /**
     * The world as the game reads it ({@link MapWorld}, pixels per unit as the game's), with every room: a room whose
     * map the manifest does not list keeps its path as its map ID and gets a problem, as {@link MapWorld#load} would
     * refuse it. A room named like an earlier one is left out with a problem.
     *
     * @param assetsDir the game's assets folder
     * @param idOfPath  the manifest ID of an assets-relative path ({@code maps/hall.tmx}), or null
     * @param problems  receives the load problems
     */
    public MapWorld toMapWorld(Path assetsDir, Function<String, String> idOfPath, float pixelsPerUnit,
            List<String> problems) {
        String worldPath = MapFiles.relative(assetsDir, file);
        MapWorld.Builder b = MapWorld.builder(pixelsPerUnit).source(worldPath);
        String unsupported = unsupported();
        if (unsupported != null) {
            problems.add(worldPath + ": " + unsupported);
        }
        Set<String> names = new LinkedHashSet<>();
        int added = 0;
        for (Room r : rooms()) {
            String path = MapFiles.relative(assetsDir, mapFile(r));
            if (!names.add(r.name())) {
                problems.add(worldPath + ": two rooms are named \"" + r.name() + "\" (" + path
                        + " is left out; map file names must differ)");
                continue;
            }
            String id = idOfPath.apply(path);
            if (!Files.isRegularFile(mapFile(r))) {
                problems.add("room \"" + r.name() + "\": " + path + " not found");
            } else if (id == null) {
                problems.add("room \"" + r.name() + "\": " + path + " is not in the asset manifest (add it as a map,"
                        + " in its own group)");
            }
            try {
                b.room(r.name(), id != null ? id : path, r.x(), r.y(), r.width(), r.height());
                added++;
            } catch (TileMapException e) {
                problems.add("room \"" + r.name() + "\": " + e.getMessage());
            }
        }
        return added == 0 ? null : b.build();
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

    /** A room's name: its map's file name without the extension (as {@link MapWorld} names it). */
    static String name(String fileName) {
        String base = fileName.replace('\\', '/');
        base = base.substring(base.lastIndexOf('/') + 1);
        int dot = base.lastIndexOf('.');
        return dot > 0 ? base.substring(0, dot) : base;
    }
}
