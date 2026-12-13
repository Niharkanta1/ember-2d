package dev.ember2d.editor.levelgen;

import com.badlogic.gdx.assets.loaders.resolvers.AbsoluteFileHandleResolver;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TmjMapLoader;
import com.badlogic.gdx.maps.tiled.TmxMapLoader;
import com.badlogic.gdx.utils.Disposable;
import dev.ember2d.core.Log;
import dev.ember2d.editor.project.GameManifest;
import dev.ember2d.editor.ui.Theme;
import imgui.ImDrawList;
import imgui.ImGui;
import imgui.flag.ImGuiFocusedFlags;
import imgui.flag.ImGuiTableFlags;
import imgui.type.ImInt;
import imgui.type.ImString;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A Room Set tab (F-074) for {@code rooms/<set>.rooms.json}: the rooms in order with their overrides, adding the
 * game's room maps, and a preview stitched by kit-procgen's own steps for a seed, with the checksum the game gets for
 * the same pipeline, and a check over many seeds (rooms never picked, failed levels).
 */
public final class RoomSetPanel implements Disposable {

    private static final Log LOG = Log.get("editor.levelgen");
    private static final String[] STITCHERS = {"rooms_graph (top down)", "rooms_grid (side on, slots)",
        "rooms_chain (runner)"};
    private static final int CHECK_SEEDS = 20;

    /** What the tab needs from the editor. */
    public interface Host {
        /** The game's manifest (read again when it changes). */
        GameManifest manifest();
    }

    private final RoomSetDocument doc;
    private final String saveBlockedReason;
    private final Map<String, LoadedMap> maps = new HashMap<>();
    private boolean focused;
    private String problem;

    // preview
    private final ImInt stitcher = new ImInt(0);
    private boolean stitcherPicked;
    private final ImInt count = new ImInt(8);
    private final int[] slots = {4, 4};
    private final int[] size = {0, 0};
    private final ImString seedInput = new ImString("1", 32);
    private RoomSetPreview.Result preview;
    private Object previewKey;
    private List<String> checked;
    private String addChoice;
    private final Map<String, ImString> inputs = new HashMap<>();
    private int inputsVersion = -1;

    private record LoadedMap(FileTime modified, TiledMap map) {
    }

    private RoomSetPanel(RoomSetDocument doc, String saveBlockedReason) {
        this.doc = doc;
        this.saveBlockedReason = saveBlockedReason;
    }

    /**
     * Opens a room set file.
     *
     * @param saveBlockedReason why saving is refused (a built-in demo), or null
     */
    public static RoomSetPanel open(Path file, String saveBlockedReason) throws IOException {
        return new RoomSetPanel(RoomSetDocument.load(file), saveBlockedReason);
    }

    public Path file() {
        return doc.file();
    }

    public RoomSetDocument document() {
        return doc;
    }

    public boolean dirty() {
        return saveBlockedReason == null && doc.dirty();
    }

    public boolean edited() {
        return doc.dirty();
    }

    public String saveBlockedReason() {
        return saveBlockedReason;
    }

    public boolean focused() {
        return focused;
    }

    public void undo() {
        doc.undo();
    }

    public void redo() {
        doc.redo();
    }

    public boolean canUndo() {
        return doc.canUndo();
    }

    public boolean canRedo() {
        return doc.canRedo();
    }

    /** Saves; returns null on success, otherwise the problem. */
    public String save() {
        if (saveBlockedReason != null) {
            return problem = saveBlockedReason;
        }
        try {
            doc.save();
            problem = null;
            LOG.info("Saved room set " + doc.file());
            return null;
        } catch (IOException e) {
            problem = "not saved: " + e.getMessage();
            LOG.warn("Room set " + doc.file() + " " + problem, e);
            return problem;
        }
    }

    /** Problems for the Problems panel. */
    public List<String> problems() {
        List<String> out = new ArrayList<>();
        String name = doc.file().getFileName().toString();
        if (problem != null) {
            out.add("Room set " + name + ": " + problem);
        }
        if (preview != null && !preview.ok()) {
            out.add("Room set " + name + ": " + preview.problem());
        }
        return out;
    }

    // ------------------------------------------------------------------ drawing

    public void draw(Host host) {
        focused = ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows);
        GameManifest manifest = host.manifest();
        if (saveBlockedReason != null) {
            Theme.warning(saveBlockedReason);
        }
        ImGui.beginDisabled(!dirty());
        if (ImGui.smallButton("Save")) {
            save();
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        ImGui.beginDisabled(!doc.canUndo());
        if (ImGui.smallButton("Undo")) {
            doc.undo();
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        ImGui.beginDisabled(!doc.canRedo());
        if (ImGui.smallButton("Redo")) {
            doc.redo();
        }
        ImGui.endDisabled();
        if (problem != null) {
            Theme.error(problem);
        }
        if (manifest == null) {
            Theme.error("The game's manifest could not be read; the rooms cannot be listed or previewed.");
            return;
        }
        String setId = setId(manifest);
        ImGui.textDisabled("Asset ID: " + (setId == null ? "(not in the manifest yet: save, then run assetManifest)"
                : setId));
        if (ImGui.beginTable("##roomSetSplit", 2, ImGuiTableFlags.Resizable | ImGuiTableFlags.BordersInnerV)) {
            ImGui.tableNextRow();
            ImGui.tableSetColumnIndex(0);
            drawRooms(manifest);
            ImGui.tableSetColumnIndex(1);
            drawPreview(manifest, setId);
            ImGui.endTable();
        }
    }

    /** The set's asset ID: its manifest entry, or null. */
    String setId(GameManifest manifest) {
        Path file = doc.file().toAbsolutePath().normalize();
        for (GameManifest.Entry e : manifest.entries()) {
            if (e.path() != null && manifest.assetsDir().resolve(e.path()).toAbsolutePath().normalize().equals(file)) {
                return e.id();
            }
        }
        return null;
    }

    private void drawRooms(GameManifest manifest) {
        ImGui.text("Rooms");
        ImGui.textDisabled("Empty fields use the room map's own properties.");
        List<RoomSetDocument.Entry> entries = doc.entries();
        if (doc.version() != inputsVersion) {
            inputsVersion = doc.version();
            inputs.clear();
        }
        if (ImGui.beginTable("##rooms", 8, ImGuiTableFlags.RowBg | ImGuiTableFlags.SizingStretchProp
                | ImGuiTableFlags.BordersInnerH)) {
            ImGui.tableSetupColumn("Map");
            for (String k : RoomSetDocument.OVERRIDES) {
                ImGui.tableSetupColumn(k);
            }
            ImGui.tableSetupColumn("");
            ImGui.tableSetupColumn("");
            ImGui.tableHeadersRow();
            for (int i = 0; i < entries.size(); i++) {
                RoomSetDocument.Entry e = entries.get(i);
                int index = i;
                ImGui.pushID(i);
                ImGui.tableNextRow();
                ImGui.tableSetColumnIndex(0);
                String map = e.map() == null ? "(no map)" : e.map();
                if (e.map() == null && e.graph() != null) {   // F-077: generated rooms, made per level
                    ImGui.text("generated: " + e.graph() + " x " + e.count());
                } else if (e.map() == null || manifest.entry(e.map()) == null) {
                    Theme.warning(map + " (missing)");
                } else {
                    ImGui.text(map);
                }
                int col = 1;
                for (String key : RoomSetDocument.OVERRIDES) {
                    ImGui.tableSetColumnIndex(col++);
                    ImString in = inputs.computeIfAbsent(i + ":" + key, k -> new ImString(value(e, key), 256));
                    ImGui.setNextItemWidth(-1f);
                    ImGui.inputTextWithHint("##" + key, own(manifest, e.map(), key), in);
                    if (ImGui.isItemDeactivatedAfterEdit() && !in.get().equals(value(e, key))) {
                        String v = in.get();
                        run(() -> doc.setOverride(index, key, v));
                    }
                }
                ImGui.tableSetColumnIndex(6);
                if (ImGui.arrowButton("##up", imgui.flag.ImGuiDir.Up)) {
                    run(() -> doc.move(index, index - 1));
                }
                ImGui.sameLine();
                if (ImGui.arrowButton("##down", imgui.flag.ImGuiDir.Down)) {
                    run(() -> doc.move(index, index + 1));
                }
                ImGui.tableSetColumnIndex(7);
                if (ImGui.smallButton("Remove")) {
                    run(() -> doc.remove(index));
                }
                ImGui.popID();
            }
            ImGui.endTable();
        }
        List<String> choices = roomMaps(manifest);
        if (addChoice == null || !choices.contains(addChoice)) {
            addChoice = choices.isEmpty() ? null : choices.get(0);
        }
        ImGui.setNextItemWidth(ImGui.getFontSize() * 14f);
        if (ImGui.beginCombo("##addRoom", addChoice == null ? "(no maps)" : addChoice)) {
            for (String id : choices) {
                if (ImGui.selectable(id, id.equals(addChoice))) {
                    addChoice = id;
                }
            }
            ImGui.endCombo();
        }
        ImGui.sameLine();
        ImGui.beginDisabled(addChoice == null);
        if (ImGui.smallButton("Add room")) {
            String id = addChoice;
            run(() -> doc.add(id));
        }
        ImGui.endDisabled();
        ImGui.setItemTooltip("Room maps under rooms/ are listed first");
    }

    /** The game's maps, those in a rooms folder first. */
    static List<String> roomMaps(GameManifest manifest) {
        List<String> rooms = new ArrayList<>();
        List<String> other = new ArrayList<>();
        for (GameManifest.Entry e : manifest.entries()) {
            if (!"map".equals(e.type())) {
                continue;
            }
            String path = e.path() == null ? "" : e.path().replace('\\', '/');
            (path.startsWith("rooms/") || path.contains("/rooms/") ? rooms : other).add(e.id());
        }
        rooms.addAll(other);
        return rooms;
    }

    private static String value(RoomSetDocument.Entry e, String key) {
        Object v = switch (key) {
            case "tags" -> e.tags() == null ? null : String.join(", ", e.tags());
            case "weight" -> e.weight() == null ? null : RoomSetDocument.format(e.weight());
            case "min" -> e.min();
            case "max" -> e.max();
            default -> e.difficulty() == null ? null : RoomSetDocument.format(e.difficulty());
        };
        return v == null ? "" : v.toString();
    }

    /** The map's own value of a room property, as the hint. */
    private String own(GameManifest manifest, String mapId, String key) {
        TiledMap m = mapId == null || manifest.entry(mapId) == null ? null : tryMap(manifest, mapId);
        Object v = m == null ? null : m.getProperties().get(key);
        if (v != null) {
            return v.toString();
        }
        return switch (key) {
            case "weight" -> "1";
            case "min", "difficulty" -> "0";
            case "max" -> "no limit";
            default -> "";
        };
    }

    private void drawPreview(GameManifest manifest, String setId) {
        ImGui.text("Preview");
        if (!stitcherPicked) {
            stitcherPicked = true;
            stitcher.set(guessStitcher(manifest).ordinal());
        }
        ImGui.setNextItemWidth(ImGui.getFontSize() * 14f);
        ImGui.combo("Stitcher", stitcher, STITCHERS);
        RoomSetPreview.Stitcher kind = RoomSetPreview.Stitcher.values()[Math.max(0, Math.min(2, stitcher.get()))];
        ImGui.setNextItemWidth(ImGui.getFontSize() * 8f);
        if (kind == RoomSetPreview.Stitcher.GRID) {
            ImGui.inputInt2("Slots", slots);
        } else {
            ImGui.inputInt("Count", count);
        }
        ImGui.setNextItemWidth(ImGui.getFontSize() * 8f);
        ImGui.inputInt2("Size (0 = auto)", size);
        ImGui.setNextItemWidth(ImGui.getFontSize() * 8f);
        ImGui.inputText("Seed", seedInput);
        ImGui.sameLine();
        if (ImGui.smallButton("New seed")) {
            seedInput.set(Long.toString(Math.abs(new java.util.Random().nextLong() % 1_000_000L)));
        }
        long seed;
        try {
            seed = Long.parseLong(seedInput.get().trim());
        } catch (NumberFormatException e) {
            Theme.warning("The seed is a whole number");
            return;
        }
        if (setId == null) {
            ImGui.textDisabled("The preview needs the set's manifest entry.");
            return;
        }
        RoomSetPreview.Settings settings = new RoomSetPreview.Settings(kind, Math.max(2, count.get()),
                Math.max(1, slots[0]), Math.max(1, slots[1]), Math.max(0, size[0]), Math.max(0, size[1]), seed);
        Object key = List.of(doc.version(), settings, manifest.entries().size());
        if (!key.equals(previewKey)) {
            previewKey = key;
            preview = RoomSetPreview.run(manifest, setId, doc.text(), settings, id -> map(manifest, id));
            checked = null;
        }
        if (!preview.ok()) {
            Theme.error(preview.problem());
        } else {
            ImGui.textDisabled(String.format(Locale.ROOT, "%d x %d cells, %d rooms, attempts %d, checksum %s",
                    preview.width(), preview.height(), preview.rooms().size(), preview.attempts(),
                    Long.toHexString(preview.checksum())));
        }
        if (ImGui.smallButton("Check " + CHECK_SEEDS + " seeds")) {
            checked = RoomSetPreview.problems(manifest, setId, doc.text(), settings, CHECK_SEEDS,
                    id -> map(manifest, id), doc.maps());
        }
        ImGui.setItemTooltip("Rooms never picked and levels that fail, over seeds " + seed + " to "
                + (seed + CHECK_SEEDS - 1));
        if (checked != null) {
            if (checked.isEmpty()) {
                ImGui.textDisabled("Every room was picked; no level failed.");
            }
            for (String p : checked) {
                Theme.warning(p);
            }
        }
        if (preview.ok()) {
            drawGrid(preview);
        }
    }

    /**
     * The stitcher the tab starts with: graph or chain (by the file name) when a room is tagged {@code start}, else
     * the grid (slot rooms need no start room).
     */
    RoomSetPreview.Stitcher guessStitcher(GameManifest manifest) {
        boolean start = false;
        for (RoomSetDocument.Entry e : doc.entries()) {
            String tags = e.tags() != null ? String.join(",", e.tags()) : own(manifest, e.map(), "tags");
            for (String t : tags.split(",")) {
                start |= t.trim().equals("start");
            }
        }
        if (!start) {
            return RoomSetPreview.Stitcher.GRID;
        }
        return doc.file().getFileName().toString().contains("chain") ? RoomSetPreview.Stitcher.CHAIN
                : RoomSetPreview.Stitcher.GRAPH;
    }

    private static void drawGrid(RoomSetPreview.Result r) {
        float availW = Math.max(50f, ImGui.getContentRegionAvailX());
        float availH = Math.max(50f, ImGui.getContentRegionAvailY() - 4f);
        float cell = Math.max(1f, Math.min(availW / r.width(), availH / r.height()));
        float ox = ImGui.getCursorScreenPosX();
        float oy = ImGui.getCursorScreenPosY();
        ImGui.dummy(cell * r.width(), cell * r.height());
        ImDrawList draw = ImGui.getWindowDrawList();
        int[] colors = {color(0.08f, 0.08f, 0.1f, 1f), color(0.78f, 0.74f, 0.62f, 1f), color(0.3f, 0.3f, 0.34f, 1f)};
        for (int y = 0; y < r.height(); y++) {
            for (int x = 0; x < r.width(); x++) {
                int k = r.cells()[y * r.width() + x];
                float sx = ox + x * cell;
                float sy = oy + (r.height() - 1 - y) * cell;   // y up
                draw.addRectFilled(sx, sy, sx + cell, sy + cell, colors[Math.max(0, Math.min(2, k))]);
            }
        }
        for (RoomSetPreview.PlacedRoom room : r.rooms()) {
            float x0 = ox + room.x() * cell;
            float y1 = oy + (r.height() - room.y()) * cell;
            float x1 = x0 + room.width() * cell;
            float y0 = y1 - room.height() * cell;
            draw.addRect(x0, y0, x1, y1, room.main() ? color(0.94f, 0.48f, 0.23f, 1f)
                    : color(0.55f, 0.75f, 1f, 0.9f), 0f, 0, 1.5f);
            if (cell * room.width() > 40f) {
                draw.addText(x0 + 2f, y0 + 1f, color(1f, 1f, 1f, 0.85f), room.map());
            }
        }
        mark(draw, r.start(), r, ox, oy, cell, color(0.4f, 1f, 0.5f, 1f));
        mark(draw, r.exit(), r, ox, oy, cell, color(1f, 0.35f, 0.3f, 1f));
    }

    private static void mark(ImDrawList draw, int[] p, RoomSetPreview.Result r, float ox, float oy, float cell,
            int color) {
        if (p == null) {
            return;
        }
        float cx = ox + (p[0] + 0.5f) * cell;
        float cy = oy + (r.height() - 1 - p[1] + 0.5f) * cell;
        draw.addCircleFilled(cx, cy, Math.max(3f, cell * 0.6f), color);
    }

    private static int color(float r, float g, float b, float a) {
        return (Math.round(a * 255f) << 24) | (Math.round(b * 255f) << 16) | (Math.round(g * 255f) << 8)
                | Math.round(r * 255f);
    }

    // ------------------------------------------------------------------ room maps

    private TiledMap tryMap(GameManifest manifest, String id) {
        try {
            return map(manifest, id);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** A room map as the game loads it (libGDX's Tiled loader), read again when its file changes. */
    TiledMap map(GameManifest manifest, String id) {
        GameManifest.Entry e = manifest.entry(id);
        if (e == null || !"map".equals(e.type())) {
            throw new IllegalArgumentException("no map asset \"" + id + "\"");
        }
        Path file = manifest.assetsDir().resolve(e.path()).toAbsolutePath().normalize();
        FileTime modified;
        try {
            modified = Files.getLastModifiedTime(file);
        } catch (IOException ex) {
            throw new IllegalArgumentException("file not found: " + e.path());
        }
        LoadedMap loaded = maps.get(id);
        if (loaded != null && loaded.modified().equals(modified)) {
            return loaded.map();
        }
        if (loaded != null) {
            loaded.map().dispose();
        }
        String path = file.toString();
        TiledMap map = path.endsWith(".tmj") ? new TmjMapLoader(new AbsoluteFileHandleResolver()).load(path)
                : new TmxMapLoader(new AbsoluteFileHandleResolver()).load(path);
        maps.put(id, new LoadedMap(modified, map));
        previewKey = null;
        return map;
    }

    private void run(Runnable edit) {
        try {
            edit.run();
            problem = null;
        } catch (IllegalArgumentException e) {
            problem = e.getMessage();
        }
    }

    @Override
    public void dispose() {
        for (LoadedMap m : maps.values()) {
            m.map().dispose();
        }
        maps.clear();
    }
}
