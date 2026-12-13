package dev.ember2d.editor.levelgen;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.assets.loaders.resolvers.AbsoluteFileHandleResolver;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TmjMapLoader;
import com.badlogic.gdx.maps.tiled.TmxMapLoader;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.Disposable;
import dev.ember2d.core.Log;
import dev.ember2d.core.Time;
import dev.ember2d.editor.map.MapFiles;
import dev.ember2d.editor.map.NewWorldRoom;
import dev.ember2d.editor.map.TiledLauncher;
import dev.ember2d.editor.project.GameManifest;
import dev.ember2d.editor.project.PreviewResolution;
import dev.ember2d.editor.sceneview.PreviewRenderer;
import dev.ember2d.editor.ui.Theme;
import dev.ember2d.kit.common.minimap.MinimapData;
import dev.ember2d.kit.procgen.StepRegistry;
import dev.ember2d.kit.procgen.world.AbilityProfiles;
import dev.ember2d.kit.procgen.world.RoomGrids;
import dev.ember2d.render.MaterialLibrary;
import dev.ember2d.tilemap.MapWorld;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.TileMapRenderer;
import dev.ember2d.tilemap.WorldRoom;
import imgui.ImDrawList;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.flag.ImGuiButtonFlags;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiFocusedFlags;
import imgui.flag.ImGuiKey;
import imgui.flag.ImGuiMouseButton;
import imgui.type.ImBoolean;
import imgui.type.ImInt;
import imgui.type.ImString;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * A World tab (F-082) for a Tiled {@code .world} file: every room drawn with the runtime's {@link TileMapRenderer} at
 * its place (far out: outlines and names), a grid of screen cells, rooms dragged on it (Alt: to the tile), New Room in
 * empty cells, the exits, openings and doors of {@link MapWorld}, gates and pickups, kit-procgen's progression check
 * with the game's ability profiles (in the background after edits) and the game's minimap. Built-in demos can be
 * edited but are never saved.
 */
public final class WorldPanel implements Disposable {

    private static final Log LOG = Log.get("editor.levelgen");
    /** Seconds after the last edit before the check runs. */
    static final double CHECK_DELAY = 0.3;
    /** Rooms narrower than this on screen are drawn as outlines with their names. */
    static final float DETAIL_PIXELS = 40f;
    private static final int THUMB_MAX = 1024;
    private static final String NEW_ROOM_POPUP = "New Room##worldNewRoom";
    private static final String ROOM_MENU = "##worldRoomMenu";

    /** What the tab needs from the editor. */
    public interface Host {
        /** The game's manifest (read again when it changes). */
        GameManifest manifest();

        /** The game's steps and ability profiles (its {@code StepSetup} classes). */
        StepRegistry steps();

        /** Opens a room's map in a Map tab. */
        default void openMap(Path file) {
        }

        /** A room map was written by New Room: add it to the manifest (its own group) and open it. */
        default void roomCreated(Path file) {
        }

        /** The configured Tiled executable, or null for the PATH. */
        default String tiledPath() {
            return null;
        }
    }

    private final WorldDocument doc;
    private final String saveBlockedReason;
    private final Path assetsDir;
    private final Path settingsFile;
    private final String worldKey;
    private final PreviewResolution resolution;
    private boolean focused;
    private String problem;

    // world as the game reads it
    private record LoadedMap(FileTime modified, TileMap map, String problem) {
    }

    private final Map<Path, LoadedMap> maps = new HashMap<>();
    private MapWorld world;
    private final List<String> loadProblems = new ArrayList<>();
    private WorldGeometry geometry;
    private Object builtKey;
    private int[] cell;
    private String startRoom;
    private String profilesName;

    // checks
    private final ExecutorService checker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ember-world-check");
        t.setDaemon(true);
        return t;
    });
    private Future<WorldChecks.Result> running;
    private Object runningKey;
    private Object checkedKey;
    private Object wantedKey;
    private double wantedAt;
    private WorldChecks.Result checks;
    private RoomGrids grids;

    // view
    private float panX = 20f;
    private float panY = 20f;
    private float zoom = 0.5f;
    private boolean framePending = true;
    /** Until the user zooms or pans, the view keeps the whole world framed as the canvas changes size (docking). */
    private boolean autoFrame = true;
    private float framedW;
    private float framedH;
    private final Set<String> selection = new LinkedHashSet<>();
    private String focusObject;
    private String dragPrimary;
    private float dragStartX;
    private float dragStartY;
    private final Map<String, int[]> dragFrom = new LinkedHashMap<>();
    private final Map<String, int[]> dragTo = new LinkedHashMap<>();
    private int[] rangeStart;
    private int[] rangeEnd;
    private String menuRoom;

    // new room
    private final ImString newName = new ImString("room", 64);
    private final ImInt newTemplate = new ImInt(1);
    private final ImInt newTileset = new ImInt(0);
    private final ImInt newDoor = new ImInt(3);
    private int[] newRange;

    // drawing
    private SpriteBatch batch;
    private MaterialLibrary materials;
    private final Time time = new StillTime();

    private record Thumb(TileMap map, FrameBuffer buffer) {
    }

    private final Map<Path, Thumb> thumbs = new HashMap<>();
    private final ImBoolean showMinimap = new ImBoolean(true);
    private final ImInt minimapStep = new ImInt(0);
    private final WorldMinimapPreview minimap = new WorldMinimapPreview();
    private MinimapData minimapData;
    private Object minimapKey;
    private String minimapProblem;

    private WorldPanel(WorldDocument doc, String saveBlockedReason, Path gameRoot, Path assetsDir,
            PreviewResolution resolution) {
        this.doc = doc;
        this.saveBlockedReason = saveBlockedReason;
        this.assetsDir = assetsDir.toAbsolutePath().normalize();
        this.settingsFile = gameRoot == null ? null : WorldSettings.fileFor(gameRoot);
        this.worldKey = MapFiles.relative(this.assetsDir, doc.file());
        this.resolution = resolution == null ? PreviewResolution.DEFAULT : resolution;
        WorldSettings.Entry saved = WorldSettings.read(settingsFile, worldKey);
        if (saved != null) {
            if (saved.cellWidth() > 0 && saved.cellHeight() > 0) {
                cell = new int[] {saved.cellWidth(), saved.cellHeight()};
            }
            startRoom = saved.start();
            profilesName = saved.profiles();
        }
    }

    /**
     * Opens a world file.
     *
     * @param saveBlockedReason why saving is refused (a built-in demo), or null
     * @param gameRoot          the game's folder (its editor settings file), or null
     * @param assetsDir         the game's assets folder
     * @param resolution        the game's virtual screen and pixels per unit
     */
    public static WorldPanel open(Path file, String saveBlockedReason, Path gameRoot, Path assetsDir,
            PreviewResolution resolution) throws IOException {
        return new WorldPanel(WorldDocument.load(file.toAbsolutePath().normalize()), saveBlockedReason, gameRoot,
                assetsDir, resolution);
    }

    public Path file() {
        return doc.file();
    }

    public WorldDocument document() {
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

    /** Saves; returns null on success, otherwise the problem (overlapping rooms, a demo, a failed write). */
    public String save() {
        if (saveBlockedReason != null) {
            return problem = saveBlockedReason;
        }
        try {
            doc.save();
            problem = null;
            LOG.info("Saved world " + doc.file());
            return null;
        } catch (IOException e) {
            problem = e.getMessage().startsWith("not saved") ? e.getMessage() : "not saved: " + e.getMessage();
            LOG.warn("World " + doc.file() + " " + problem);
            return problem;
        }
    }

    /** Problems for the Problems panel. */
    public List<String> problems() {
        List<String> out = new ArrayList<>();
        String name = doc.file().getFileName().toString();
        if (problem != null) {
            out.add("World " + name + ": " + problem);
        }
        for (String o : doc.overlaps()) {
            out.add("World " + name + ": " + o);
        }
        if (checks != null) {
            for (WorldChecks.Problem p : checks.problems()) {
                out.add("World " + name + ": " + p.text());
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ world, maps, checks (no ImGui)

    /** The world as the game reads it after the last {@link #refresh}, or null without rooms. */
    public MapWorld world() {
        return world;
    }

    WorldGeometry geometry() {
        return geometry;
    }

    /** The last finished check, or null. */
    WorldChecks.Result checks() {
        return checks;
    }

    /** Whether a check has finished since the tab opened. */
    public boolean checked() {
        return checks != null;
    }

    /** The screen cell size in pixels (the game's virtual screen in whole tiles unless set for this world). */
    public int[] cell() {
        if (cell == null) {
            int[] tile = tileSize();
            return WorldSettings.defaultCell(resolution.virtualWidth(), resolution.virtualHeight(), tile[0], tile[1]);
        }
        return cell.clone();
    }

    /** Sets the cell size and keeps it in the editor settings file (not for demos). */
    public void setCell(int width, int height) {
        cell = new int[] {Math.max(1, width), Math.max(1, height)};
        minimapKey = null;
        builtKey = null;
        storeSettings();
    }

    /** The room the checks start in (the first room unless set). */
    public String startRoom() {
        if (world != null && (startRoom == null || world.room(startRoom) == null)) {
            return world.rooms().get(0).name();
        }
        return startRoom;
    }

    public void setStartRoom(String room) {
        startRoom = room;
        wantedKey = null;
        storeSettings();
    }

    /** The ability profiles the checks use: the set name, else the game's first, else {@code walk}. */
    public String profilesName(StepRegistry steps) {
        if (profilesName != null && steps.profiles(profilesName) != null) {
            return profilesName;
        }
        for (String n : steps.profileNames()) {
            if (!n.equals("walk")) {
                return n;
            }
        }
        return steps.profileNames().isEmpty() ? null : steps.profileNames().iterator().next();
    }

    public void setProfiles(String name) {
        profilesName = name;
        wantedKey = null;
        storeSettings();
    }

    private void storeSettings() {
        if (saveBlockedReason != null || settingsFile == null) {
            return;
        }
        try {
            WorldSettings.write(settingsFile, worldKey, new WorldSettings.Entry(cell()[0], cell()[1], startRoom,
                    profilesName));
        } catch (IOException e) {
            LOG.warn("World settings not saved: " + e.getMessage());
        }
    }

    /** The tile size of the first room map that loads (16 x 16 without one). */
    int[] tileSize() {
        for (WorldDocument.Room r : doc.rooms()) {
            LoadedMap m = maps.get(doc.mapFile(r));
            if (m != null && m.map() != null) {
                Integer tw = m.map().tiled().getProperties().get("tilewidth", Integer.class);
                Integer th = m.map().tiled().getProperties().get("tileheight", Integer.class);
                if (tw != null && th != null && tw > 0 && th > 0) {
                    return new int[] {tw, th};
                }
            }
        }
        return new int[] {16, 16};
    }

    /**
     * Brings the world, maps and geometry up to date with the document, the manifest and the room files, and asks
     * for a check when anything changed. Loads maps on this thread (they hold textures).
     */
    public void refresh(Host host) {
        GameManifest manifest = host.manifest();
        List<Object> mapKeys = new ArrayList<>();
        for (WorldDocument.Room r : doc.rooms()) {
            Path f = doc.mapFile(r);
            mapKeys.add(f + "@" + modified(f));
        }
        Object key = List.of(doc.version(), manifest == null ? 0 : manifest.entries().hashCode(), mapKeys,
                resolution.pixelsPerUnit());
        if (key.equals(builtKey)) {
            return;
        }
        builtKey = key;
        loadProblems.clear();
        Map<String, String> ids = new HashMap<>();
        if (manifest != null) {
            for (GameManifest.Entry e : manifest.entries()) {
                ids.putIfAbsent(e.path().replace('\\', '/'), e.id());
            }
        }
        world = doc.toMapWorld(assetsDir, ids::get, resolution.pixelsPerUnit(), loadProblems);
        if (world == null) {
            geometry = null;
            grids = null;
            minimapData = null;
            wantedKey = List.of(key, "none");
            return;
        }
        for (WorldRoom r : world.rooms()) {
            LoadedMap m = load(doc.folder().resolve(doc.room(r.name()).fileName()).normalize());
            if (m.problem() != null && m.modified() != null) {   // a missing file is already a problem
                loadProblems.add("room \"" + r.name() + "\": " + m.problem());
            }
        }
        geometry = WorldGeometry.of(world, this::mapOf);
        grids = WorldChecks.snapshot(world, this::mapOf);
        try {
            int[] c = cell();
            float ppu = world.pixelsPerUnit();
            minimapData = MinimapData.ofWorld(world, c[0] / ppu, c[1] / ppu, room -> {
                TileMap map = mapOf(room);
                if (map == null) {
                    throw new IllegalStateException("no map for " + room.name());
                }
                return map;
            });
            minimapProblem = null;
        } catch (RuntimeException e) {
            minimapData = null;
            minimapProblem = e.getMessage();
        }
        minimapKey = null;
        wantedKey = key;
    }

    /** A room's loaded map, or null when it could not be loaded. */
    TileMap mapOf(WorldRoom room) {
        WorldDocument.Room r = doc.room(room.name());
        if (r == null) {
            return null;
        }
        LoadedMap m = maps.get(doc.mapFile(r));
        return m == null ? null : m.map();
    }

    private LoadedMap load(Path file) {
        FileTime now = modified(file);
        LoadedMap m = maps.get(file);
        if (m != null && Objects.equals(m.modified(), now)) {
            return m;
        }
        if (m != null && m.map() != null) {
            dropThumb(file);
            m.map().tiled().dispose();
        }
        if (now == null) {
            m = new LoadedMap(null, null, MapFiles.relative(assetsDir, file) + " not found");
        } else {
            try {
                String path = file.toString();
                TiledMap tiled = path.endsWith(".tmj") ? new TmjMapLoader(new AbsoluteFileHandleResolver()).load(path)
                        : new TmxMapLoader(new AbsoluteFileHandleResolver()).load(path);
                m = new LoadedMap(now, TileMap.of(tiled, MapFiles.relative(assetsDir, file),
                        resolution.pixelsPerUnit()), null);
            } catch (RuntimeException e) {
                m = new LoadedMap(now, null, "cannot load " + file.getFileName() + ": " + e.getMessage());
            }
        }
        maps.put(file, m);
        return m;
    }

    private static FileTime modified(Path file) {
        try {
            return Files.getLastModifiedTime(file);
        } catch (IOException e) {
            return null;
        }
    }

    /** Starts the check if the world changed and the delay passed; takes a finished result. */
    void updateChecks(Host host, double now) {
        if (running != null && running.isDone()) {
            try {
                checks = running.get();
            } catch (Exception e) {
                checks = new WorldChecks.Result(List.of(new WorldChecks.Problem("progression check failed: " + e,
                        null, null)), Set.of(), List.of(), false, String.valueOf(e));
            }
            checkedKey = runningKey;
            running = null;
            minimapKey = null;
        }
        Object key = checkKey(host);
        if (key.equals(checkedKey) || key.equals(runningKey) && running != null) {
            return;
        }
        if (!key.equals(wantedKey)) {
            wantedKey = key;
            wantedAt = now;
            return;
        }
        if (running == null && now - wantedAt >= CHECK_DELAY) {
            MapWorld w = world;
            RoomGrids g = grids;
            AbilityProfiles profiles = profilesFor(host);
            String start = startRoom();
            List<String> load = List.copyOf(loadProblems);
            runningKey = key;
            running = checker.submit(() -> WorldChecks.run(w, g, profiles, start, load));
        }
    }

    private Object checkKey(Host host) {
        return List.of(String.valueOf(builtKey), String.valueOf(startRoom()), String.valueOf(profilesName(host.steps())));
    }

    private AbilityProfiles profilesFor(Host host) {
        String name = profilesName(host.steps());
        return name == null ? null : host.steps().profiles(name);
    }

    /** Refreshes and runs the check on this thread (tests, and right after opening). */
    WorldChecks.Result checkNow(Host host) {
        refresh(host);
        checks = WorldChecks.run(world, grids, profilesFor(host), startRoom(), List.copyOf(loadProblems));
        checkedKey = checkKey(host);
        minimapKey = null;
        return checks;
    }

    /** {@code v} on the nearest multiple of {@code step}. */
    static int snap(float v, int step) {
        return Math.round(v / step) * step;
    }

    /**
     * Moves rooms by a drag of {@code (dx, dy)} pixels: the primary room snaps to the cell grid (or, with
     * {@code toTile}, the tile grid) and the others keep their offsets from it; one undo step.
     */
    static Map<String, int[]> dragged(Map<String, int[]> from, String primary, float dx, float dy, int[] cell,
            int[] tile, boolean toTile) {
        int[] p = from.get(primary);
        int sx = toTile ? tile[0] : cell[0];
        int sy = toTile ? tile[1] : cell[1];
        int nx = snap(p[0] + dx, sx);
        int ny = snap(p[1] + dy, sy);
        int ox = nx - p[0];
        int oy = ny - p[1];
        Map<String, int[]> out = new LinkedHashMap<>();
        for (Map.Entry<String, int[]> e : from.entrySet()) {
            out.put(e.getKey(), new int[] {e.getValue()[0] + ox, e.getValue()[1] + oy});
        }
        return out;
    }

    /** Cells (column, row) of a world-file pixel position on the cell grid. */
    int[] cellAt(float px, float py) {
        int[] c = cell();
        return new int[] {(int) Math.floor(px / c[0]), (int) Math.floor(py / c[1])};
    }

    /** Whether no room overlaps the cell range (inclusive). */
    boolean rangeEmpty(int c0, int r0, int c1, int r1) {
        int[] c = cell();
        WorldDocument.Room probe = new WorldDocument.Room(-1, "", "", Math.min(c0, c1) * c[0], Math.min(r0, r1) * c[1],
                (Math.abs(c1 - c0) + 1) * c[0], (Math.abs(r1 - r0) + 1) * c[1]);
        for (WorldDocument.Room r : doc.rooms()) {
            if (r.overlaps(probe)) {
                return false;
            }
        }
        return true;
    }

    /**
     * New Room in a cell range: a room map from the template beside the world file, sized to the cells in whole
     * tiles, added to the world; the host adds its manifest entry and opens it. Returns null or the problem.
     */
    public String newRoom(Host host, String name, int c0, int r0, int c1, int r1, NewWorldRoom.Template template,
            Path tileset, int doorWidth) {
        if (saveBlockedReason != null) {
            return problem = "New Room is off for built-in demos (" + saveBlockedReason + ")";
        }
        if (tileset == null) {
            return problem = "Pick a tileset";
        }
        if (doc.room(name) != null) {
            return problem = "The world already has a room \"" + name + "\"";
        }
        if (!rangeEmpty(c0, r0, c1, r1)) {
            return problem = "The cells are not empty";
        }
        int[] tile = NewWorldRoom.tileSize(tileset);
        if (tile == null) {
            return problem = "Cannot read the tileset " + tileset.getFileName();
        }
        int[] c = cell();
        int widthPx = (Math.abs(c1 - c0) + 1) * c[0];
        int heightPx = (Math.abs(r1 - r0) + 1) * c[1];
        int w = (widthPx + tile[0] - 1) / tile[0];
        int h = (heightPx + tile[1] - 1) / tile[1];
        List<String> problems = NewWorldRoom.problems(name, w, h, tileset, template, doorWidth);
        if (!problems.isEmpty()) {
            return problem = String.join("; ", problems);
        }
        try {
            Path file = NewWorldRoom.create(assetsDir, doc.folder(), name, w, h, tileset, template, doorWidth);
            doc.addRoom(file, Math.min(c0, c1) * c[0], Math.min(r0, r1) * c[1], w * tile[0], h * tile[1]);
            problem = null;
            LOG.info("New room " + file + " in world " + doc.file());
            host.roomCreated(file);
            return null;
        } catch (IOException | IllegalArgumentException e) {
            return problem = "New Room: " + e.getMessage();
        }
    }

    /** Shows a room (and an object in it) in the canvas: selects it and centres the view on it. */
    public void focus(String room, String object) {
        WorldDocument.Room r = doc.room(room);
        if (r == null) {
            return;
        }
        selection.clear();
        selection.add(room);
        focusObject = object;
        float w = Math.max(1f, ImGui.getContentRegionAvailX());
        float h = Math.max(1f, ImGui.getContentRegionAvailY());
        panX = w / 2f - (r.x() + r.width() / 2f) * zoom;
        panY = h / 2f - (r.y() + r.height() / 2f) * zoom;
        autoFrame = false;
    }

    // ------------------------------------------------------------------ drawing

    /** Draws the tab's contents (inside the tab's window). */
    public void draw(Host host) {
        focused = ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows);
        try {
            refresh(host);
        } catch (RuntimeException e) {
            problem = "world not loaded: " + e.getMessage();
            LOG.warn("World " + doc.file() + ": " + e, e);
        }
        updateChecks(host, ImGui.getTime());
        drawToolbar(host);
        if (saveBlockedReason != null) {
            Theme.warning(saveBlockedReason);
        }
        if (problem != null) {
            Theme.errorWrapped(problem);
        }
        float sideWidth = 300f;
        float canvasWidth = Math.max(100f, ImGui.getContentRegionAvailX() - sideWidth - 8f);
        float height = Math.max(100f, ImGui.getContentRegionAvailY());
        if (ImGui.beginChild("##worldCanvas", canvasWidth, height, false)) {
            drawCanvas(host);
        }
        ImGui.endChild();
        ImGui.sameLine();
        if (ImGui.beginChild("##worldSide", 0f, height, true)) {
            drawSide(host);
        }
        ImGui.endChild();
    }

    private void drawToolbar(Host host) {
        if (ImGui.button("Save") && saveBlockedReason == null) {
            save();
        }
        ImGui.sameLine();
        if (ImGui.button("Undo") && canUndo()) {
            undo();
        }
        ImGui.sameLine();
        if (ImGui.button("Redo") && canRedo()) {
            redo();
        }
        ImGui.sameLine();
        if (ImGui.button("Frame All")) {
            framePending = true;
        }
        ImGui.sameLine();
        if (ImGui.button("Open in Tiled")) {
            problem = TiledLauncher.open(doc.file(), host.tiledPath());
        }
        ImGui.sameLine();
        int[] c = cell();
        ImGui.setNextItemWidth(140f);
        if (ImGui.inputInt2("Cell (px)", c) && c[0] > 0 && c[1] > 0) {
            setCell(c[0], c[1]);
        }
        if (ImGui.isItemHovered()) {
            ImGui.setTooltip("One screen of the game: rooms snap to it (Alt: to the tile). Default: the game's virtual "
                    + "screen in whole tiles; kept in " + WorldSettings.FILE + ".");
        }
        ImGui.sameLine();
        ImGui.setNextItemWidth(130f);
        String start = startRoom();
        if (ImGui.beginCombo("Start", start == null ? "-" : start)) {
            for (WorldDocument.Room r : doc.rooms()) {
                if (ImGui.selectable(r.name(), r.name().equals(start))) {
                    setStartRoom(r.name());
                }
            }
            ImGui.endCombo();
        }
        ImGui.sameLine();
        ImGui.setNextItemWidth(130f);
        String profiles = profilesName(host.steps());
        if (ImGui.beginCombo("Abilities", profiles == null ? "-" : profiles)) {
            for (String n : host.steps().profileNames()) {
                if (ImGui.selectable(n, n.equals(profiles))) {
                    setProfiles(n);
                }
            }
            ImGui.endCombo();
        }
        if (ImGui.isItemHovered()) {
            ImGui.setTooltip("The ability profiles the game's StepSetup registers (StepRegistry.profiles); walk is "
                    + "built in.");
        }
    }

    private float sx(float x0, float px) {
        return x0 + panX + px * zoom;
    }

    private float sy(float y0, float py) {
        return y0 + panY + py * zoom;
    }

    private void frameAll(float w, float h) {
        List<WorldDocument.Room> rooms = doc.rooms();
        if (rooms.isEmpty()) {
            return;
        }
        float minX = Float.MAX_VALUE;
        float minY = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE;
        float maxY = -Float.MAX_VALUE;
        for (WorldDocument.Room r : rooms) {
            minX = Math.min(minX, r.x());
            minY = Math.min(minY, r.y());
            maxX = Math.max(maxX, r.x() + r.width());
            maxY = Math.max(maxY, r.y() + r.height());
        }
        zoom = Math.max(0.02f, Math.min(4f, Math.min((w - 40f) / (maxX - minX), (h - 40f) / (maxY - minY))));
        panX = (w - (maxX - minX) * zoom) / 2f - minX * zoom;
        panY = (h - (maxY - minY) * zoom) / 2f - minY * zoom;
    }

    private void drawCanvas(Host host) {
        float w = Math.max(10f, ImGui.getContentRegionAvailX());
        float h = Math.max(10f, ImGui.getContentRegionAvailY());
        if (framePending || autoFrame && (w != framedW || h != framedH)) {
            frameAll(w, h);
            framePending = false;
            framedW = w;
            framedH = h;
        }
        float x0 = ImGui.getCursorScreenPosX();
        float y0 = ImGui.getCursorScreenPosY();
        ImGui.invisibleButton("##worldArea", w, h, ImGuiButtonFlags.MouseButtonLeft
                | ImGuiButtonFlags.MouseButtonRight | ImGuiButtonFlags.MouseButtonMiddle);
        boolean hovered = ImGui.isItemHovered();
        boolean active = ImGui.isItemActive();
        ImGuiIO io = ImGui.getIO();
        float mx = io.getMousePosX();
        float my = io.getMousePosY();
        float wx = (mx - x0 - panX) / zoom;
        float wy = (my - y0 - panY) / zoom;
        Theme.Palette pal = Theme.palette();
        ImDrawList draw = ImGui.getWindowDrawList();
        draw.pushClipRect(x0, y0, x0 + w, y0 + h, true);
        draw.addRectFilled(x0, y0, x0 + w, y0 + h, Theme.u32(pal.bg0(), 1f));
        drawGrid(draw, x0, y0, w, h, pal);
        Set<String> overlapping = doc.overlapping();
        Set<String> unreachable = checks == null ? Set.of() : checks.unreachable();
        for (WorldDocument.Room r : doc.rooms()) {
            int[] at = dragTo.getOrDefault(r.name(), new int[] {r.x(), r.y()});
            drawRoom(draw, x0, y0, r, at[0], at[1], overlapping.contains(r.name()), unreachable.contains(r.name()));
        }
        if (geometry != null && dragTo.isEmpty()) {
            drawGeometry(draw, x0, y0);
        }
        if (rangeStart != null && rangeEnd != null) {
            int[] c = cell();
            int c0 = Math.min(rangeStart[0], rangeEnd[0]);
            int r0 = Math.min(rangeStart[1], rangeEnd[1]);
            int c1 = Math.max(rangeStart[0], rangeEnd[0]);
            int r1 = Math.max(rangeStart[1], rangeEnd[1]);
            boolean empty = rangeEmpty(c0, r0, c1, r1);
            draw.addRectFilled(sx(x0, c0 * c[0]), sy(y0, r0 * c[1]), sx(x0, (c1 + 1) * c[0]), sy(y0, (r1 + 1) * c[1]),
                    empty ? Theme.u32(pal.accent(), 0.25f) : Theme.u32(0xE04848, 0.25f));
        }
        draw.addText(x0 + 6f, y0 + h - 18f, Theme.u32(pal.textDim(), 0.9f), Math.round(zoom * 100f) + " %   drag: "
                + "move (Alt: to the tile), Ctrl: select more, right-drag on empty cells: New Room, double-click: open");
        draw.popClipRect();
        handleInput(host, io, hovered, active, x0, y0, wx, wy);
        drawNewRoomPopup(host);
        drawRoomMenu(host);
    }

    private void drawGrid(ImDrawList draw, float x0, float y0, float w, float h, Theme.Palette pal) {
        int[] c = cell();
        float gw = c[0] * zoom;
        float gh = c[1] * zoom;
        if (gw < 6f || gh < 6f) {
            return;
        }
        int col = Theme.u32(pal.text(), 0.07f);
        for (float x = ((panX % gw) + gw) % gw; x < w; x += gw) {
            draw.addLine(x0 + x, y0, x0 + x, y0 + h, col);
        }
        for (float y = ((panY % gh) + gh) % gh; y < h; y += gh) {
            draw.addLine(x0, y0 + y, x0 + w, y0 + y, col);
        }
    }

    private void drawRoom(ImDrawList draw, float x0, float y0, WorldDocument.Room r, int x, int y, boolean overlap,
            boolean unreachable) {
        Theme.Palette pal = Theme.palette();
        float ax = sx(x0, x);
        float ay = sy(y0, y);
        float bx = sx(x0, x + r.width());
        float by = sy(y0, y + r.height());
        Path file = doc.mapFile(r);
        LoadedMap m = maps.get(file);
        boolean detail = bx - ax >= DETAIL_PIXELS;
        draw.addRectFilled(ax, ay, bx, by, Theme.u32(pal.bg2(), 1f));
        if (m != null && m.map() != null && detail) {
            try {
                Thumb t = thumb(file, m.map());
                draw.addImage(t.buffer().getColorBufferTexture().getTextureObjectHandle(), ax, ay, bx, by, 0f, 1f, 1f,
                        0f);
            } catch (RuntimeException e) {
                LOG.debug("Room thumbnail " + file + ": " + e.getMessage());
            }
        }
        if (unreachable) {
            draw.addRectFilled(ax, ay, bx, by, Theme.u32(0xE04848, 0.28f));
        }
        if (overlap) {
            draw.addRectFilled(ax, ay, bx, by, Theme.u32(0xE04848, 0.35f));
        }
        boolean missing = m == null || m.map() == null;
        int outline = missing || overlap ? Theme.u32(0xE04848, 1f)
                : selection.contains(r.name()) ? Theme.u32(pal.accent(), 1f) : Theme.u32(pal.text(), 0.55f);
        draw.addRect(ax, ay, bx, by, outline, 0f, 0, selection.contains(r.name()) || missing ? 2.5f : 1f);
        String label = missing ? r.name() + " (" + r.fileName() + " missing)" : r.name();
        draw.addText(ax + 4f, ay + 3f, Theme.u32(0x000000, 0.7f), label);
        draw.addText(ax + 3f, ay + 2f, missing ? Theme.u32(0xFF8080, 1f) : Theme.u32(0xFFFFFF, 1f), label);
    }

    private void drawGeometry(ImDrawList draw, float x0, float y0) {
        for (WorldGeometry.Segment s : geometry.exits) {
            draw.addLine(sx(x0, s.x0()), sy(y0, s.y0()), sx(x0, s.x1()), sy(y0, s.y1()), Theme.u32(0xE8C840, 0.55f),
                    1.5f);
        }
        for (WorldGeometry.Segment s : geometry.openings) {
            draw.addLine(sx(x0, s.x0()), sy(y0, s.y0()), sx(x0, s.x1()), sy(y0, s.y1()), Theme.u32(0x58E070, 1f),
                    4f);
        }
        for (WorldGeometry.Marker g : geometry.gates) {
            int col = g.names().isEmpty() ? 0xB0B0B0 : WorldGeometry.colour(g.names().get(0));
            Rectangle a = g.area();
            draw.addRectFilled(sx(x0, a.x), sy(y0, a.y), sx(x0, a.x + a.width), sy(y0, a.y + a.height),
                    Theme.u32(col, 0.45f));
            draw.addRect(sx(x0, a.x), sy(y0, a.y), sx(x0, a.x + a.width), sy(y0, a.y + a.height), Theme.u32(col, 1f),
                    0f, 0, 2f);
            label(draw, sx(x0, a.x), sy(y0, a.y) - 14f, String.join(", ", g.names()), col);
        }
        for (WorldGeometry.Marker p : geometry.pickups) {
            int col = p.names().isEmpty() ? 0xB0B0B0 : WorldGeometry.colour(p.names().get(0));
            Rectangle a = p.area();
            float cx = sx(x0, a.x + a.width / 2f);
            float cy = sy(y0, a.y + a.height / 2f);
            float rr = Math.max(4f, Math.min(a.width, a.height) * zoom / 2f);
            draw.addQuadFilled(cx, cy - rr, cx + rr, cy, cx, cy + rr, cx - rr, cy, Theme.u32(col, 1f));
            draw.addQuad(cx, cy - rr, cx + rr, cy, cx, cy + rr, cx - rr, cy, Theme.u32(0x000000, 0.8f), 1f);
            label(draw, cx + rr + 2f, cy - 7f, "+" + String.join(", +", p.names()), col);
        }
        for (WorldGeometry.Door d : geometry.doors) {
            int col = d.requires().isEmpty() ? 0xF0A050 : WorldGeometry.colour(d.requires().get(0));
            Rectangle a = d.area();
            float ax = sx(x0, a.x);
            float ay = sy(y0, a.y);
            draw.addRect(ax, ay, sx(x0, a.x + a.width), sy(y0, a.y + a.height), Theme.u32(col, 1f), 0f, 0, 2f);
            float cx = sx(x0, a.x + a.width / 2f);
            float cy = sy(y0, a.y + a.height / 2f);
            if (d.arrival() != null) {
                arrow(draw, cx, cy, sx(x0, d.arrival()[0]), sy(y0, d.arrival()[1]), Theme.u32(col, 0.9f));
            } else {
                label(draw, cx, cy, "-> " + d.target() + "?", 0xFF6060);
            }
            if (!d.requires().isEmpty()) {
                label(draw, ax, ay - 14f, String.join(", ", d.requires()), col);
            }
            if (focusObject != null && focusObject.equals(d.label())) {
                draw.addRect(ax - 4f, ay - 4f, sx(x0, a.x + a.width) + 4f, sy(y0, a.y + a.height) + 4f,
                        Theme.u32(0xFFFFFF, 1f), 0f, 0, 2f);
            }
        }
    }

    private static void label(ImDrawList draw, float x, float y, String text, int rgb) {
        draw.addText(x + 1f, y + 1f, Theme.u32(0x000000, 0.8f), text);
        draw.addText(x, y, Theme.u32(rgb, 1f), text);
    }

    private static void arrow(ImDrawList draw, float x0, float y0, float x1, float y1, int col) {
        draw.addLine(x0, y0, x1, y1, col, 2f);
        float dx = x1 - x0;
        float dy = y1 - y0;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 1f) {
            return;
        }
        dx /= len;
        dy /= len;
        float s = 9f;
        draw.addTriangleFilled(x1, y1, x1 - dx * s - dy * s * 0.5f, y1 - dy * s + dx * s * 0.5f,
                x1 - dx * s + dy * s * 0.5f, y1 - dy * s - dx * s * 0.5f, col);
    }

    private WorldDocument.Room roomAt(float px, float py) {
        List<WorldDocument.Room> rooms = doc.rooms();
        for (int i = rooms.size() - 1; i >= 0; i--) {
            if (rooms.get(i).contains(px, py)) {
                return rooms.get(i);
            }
        }
        return null;
    }

    private void handleInput(Host host, ImGuiIO io, boolean hovered, boolean active, float x0, float y0, float wx,
            float wy) {
        boolean space = ImGui.isKeyDown(ImGuiKey.Space);
        if (hovered && io.getMouseWheel() != 0f) {
            float f = io.getMouseWheel() > 0 ? 1.15f : 1f / 1.15f;
            float nz = Math.max(0.02f, Math.min(8f, zoom * f));
            panX = io.getMousePosX() - x0 - wx * nz;
            panY = io.getMousePosY() - y0 - wy * nz;
            zoom = nz;
            autoFrame = false;
        }
        if (active && (ImGui.isMouseDragging(ImGuiMouseButton.Middle)
                || space && ImGui.isMouseDragging(ImGuiMouseButton.Left))) {
            panX += io.getMouseDeltaX();
            panY += io.getMouseDeltaY();
            autoFrame = false;
            return;
        }
        if (hovered && !space && ImGui.isMouseDoubleClicked(ImGuiMouseButton.Left)) {
            WorldDocument.Room r = roomAt(wx, wy);
            if (r != null) {
                host.openMap(doc.mapFile(r));
                return;
            }
        }
        if (hovered && !space && ImGui.isMouseClicked(ImGuiMouseButton.Left)) {
            WorldDocument.Room r = roomAt(wx, wy);
            boolean additive = io.getKeyCtrl() || io.getKeyShift();
            focusObject = null;
            if (r == null) {
                if (!additive) {
                    selection.clear();
                }
            } else {
                if (additive && selection.contains(r.name())) {
                    selection.remove(r.name());
                } else {
                    if (!additive && !selection.contains(r.name())) {
                        selection.clear();
                    }
                    selection.add(r.name());
                    dragPrimary = r.name();
                    dragStartX = wx;
                    dragStartY = wy;
                    dragFrom.clear();
                    for (String n : selection) {
                        WorldDocument.Room s = doc.room(n);
                        if (s != null) {
                            dragFrom.put(n, new int[] {s.x(), s.y()});
                        }
                    }
                }
            }
        }
        if (dragPrimary != null && ImGui.isMouseDown(ImGuiMouseButton.Left)) {
            if (ImGui.isMouseDragging(ImGuiMouseButton.Left, 3f) && dragFrom.containsKey(dragPrimary)) {
                dragTo.clear();
                dragTo.putAll(dragged(dragFrom, dragPrimary, wx - dragStartX, wy - dragStartY, cell(), tileSize(),
                        io.getKeyAlt()));
            }
        } else if (dragPrimary != null) {
            if (!dragTo.isEmpty()) {
                doc.moveAll(new LinkedHashMap<>(dragTo));
            }
            dragTo.clear();
            dragFrom.clear();
            dragPrimary = null;
        }
        // right: a room's menu, or a range of empty cells for New Room
        if (hovered && ImGui.isMouseClicked(ImGuiMouseButton.Right)) {
            WorldDocument.Room r = roomAt(wx, wy);
            if (r != null) {
                menuRoom = r.name();
                ImGui.openPopup(ROOM_MENU);
            } else {
                rangeStart = cellAt(wx, wy);
                rangeEnd = rangeStart;
            }
        }
        if (rangeStart != null) {
            if (ImGui.isMouseDown(ImGuiMouseButton.Right)) {
                rangeEnd = cellAt(wx, wy);
            } else {
                int c0 = Math.min(rangeStart[0], rangeEnd[0]);
                int r0 = Math.min(rangeStart[1], rangeEnd[1]);
                int c1 = Math.max(rangeStart[0], rangeEnd[0]);
                int r1 = Math.max(rangeStart[1], rangeEnd[1]);
                rangeStart = null;
                rangeEnd = null;
                if (rangeEmpty(c0, r0, c1, r1)) {
                    newRange = new int[] {c0, r0, c1, r1};
                    newName.set(freeName());
                    ImGui.openPopup(NEW_ROOM_POPUP);
                } else {
                    problem = "New Room needs empty cells";
                }
            }
        }
    }

    private String freeName() {
        for (int i = 1; ; i++) {
            String n = "room" + i;
            if (doc.room(n) == null && !Files.exists(doc.folder().resolve(n + ".tmx"))) {
                return n;
            }
        }
    }

    private void drawRoomMenu(Host host) {
        if (!ImGui.beginPopup(ROOM_MENU)) {
            return;
        }
        WorldDocument.Room r = menuRoom == null ? null : doc.room(menuRoom);
        if (r == null) {
            ImGui.closeCurrentPopup();
        } else {
            ImGui.textDisabled(r.name() + "  " + r.width() + " x " + r.height() + " px");
            if (ImGui.menuItem("Open in Map tab")) {
                host.openMap(doc.mapFile(r));
            }
            if (ImGui.menuItem("Start the checks here")) {
                setStartRoom(r.name());
            }
        }
        ImGui.endPopup();
    }

    private void drawNewRoomPopup(Host host) {
        if (!ImGui.beginPopup(NEW_ROOM_POPUP)) {
            return;
        }
        int[] range = newRange;
        if (range == null) {
            ImGui.closeCurrentPopup();
            ImGui.endPopup();
            return;
        }
        ImGui.text("New Room in " + (range[2] - range[0] + 1) + " x " + (range[3] - range[1] + 1) + " cells");
        if (saveBlockedReason != null) {
            Theme.warning("Off for built-in demos: " + saveBlockedReason);
        }
        ImGui.setNextItemWidth(200f);
        ImGui.inputText("Name", newName);
        String[] templates = {"Closed box", "Four doors", "Corridor"};
        ImGui.setNextItemWidth(200f);
        ImGui.combo("Template", newTemplate, templates);
        List<Path> tilesets = NewWorldRoom.tilesets(assetsDir);
        String[] names = new String[tilesets.size()];
        for (int i = 0; i < names.length; i++) {
            names[i] = MapFiles.relative(assetsDir, tilesets.get(i));
        }
        if (newTileset.get() >= names.length) {
            newTileset.set(0);
        }
        ImGui.setNextItemWidth(200f);
        if (names.length == 0) {
            ImGui.textDisabled("No *.tsx tilesets in the game's assets.");
        } else {
            ImGui.combo("Tileset", newTileset, names);
        }
        ImGui.setNextItemWidth(200f);
        ImGui.inputInt("Door width", newDoor);
        if (ImGui.button("Create") && saveBlockedReason == null && names.length > 0) {
            String result = newRoom(host, newName.get().trim(), range[0], range[1], range[2], range[3],
                    NewWorldRoom.Template.values()[newTemplate.get()], tilesets.get(newTileset.get()), newDoor.get());
            if (result == null) {
                newRange = null;
                ImGui.closeCurrentPopup();
            }
        }
        ImGui.sameLine();
        if (ImGui.button("Cancel")) {
            newRange = null;
            ImGui.closeCurrentPopup();
        }
        if (problem != null) {
            Theme.errorWrapped(problem);
        }
        ImGui.endPopup();
    }

    private void drawSide(Host host) {
        ImGui.text(doc.rooms().size() + " rooms" + (world == null ? "" : ", " + geometry.exits.size() + " exits, "
                + geometry.doors.size() + " doors"));
        if (checks == null || running != null) {
            ImGui.textDisabled(running != null ? "Checking..." : "Not checked yet");
        } else if (checks.failure() != null) {
            Theme.warning("Check: " + checks.failure());
        } else if (checks.finishable() && checks.problems().isEmpty()) {
            Theme.success("Finishable from " + startRoom());
        } else {
            Theme.warning(checks.finishable() ? "Finishable, with problems" : "Not finishable from " + startRoom());
        }
        ImGui.separator();
        ImGui.text("Problems");
        List<String> overlaps = doc.overlaps();
        for (String o : overlaps) {
            Theme.errorWrapped(o);
        }
        if (checks != null) {
            int i = 0;
            for (WorldChecks.Problem p : checks.problems()) {
                ImGui.pushID(i++);
                if (ImGui.selectable(p.text(), false)) {
                    if (p.room() != null) {
                        focus(p.room(), p.object());
                    }
                }
                if (ImGui.isItemHovered()) {
                    ImGui.setTooltip(p.text() + (p.room() == null ? "" : "\n(click: show room " + p.room() + ")"));
                }
                ImGui.popID();
            }
            if (checks.problems().isEmpty() && overlaps.isEmpty()) {
                ImGui.textDisabled("None.");
            }
        }
        ImGui.separator();
        ImGui.checkbox("Minimap preview", showMinimap);
        if (showMinimap.get()) {
            drawMinimap();
        }
    }

    private void drawMinimap() {
        if (minimapData == null) {
            ImGui.textDisabled(minimapProblem == null ? "No minimap (no rooms)." : "No minimap: " + minimapProblem);
            return;
        }
        List<String> order = checks == null ? List.of() : checks.order();
        int steps = order.size();
        if (minimapStep.get() > steps) {
            minimapStep.set(steps);
        }
        ImGui.setNextItemWidth(-1f);
        int[] step = {minimapStep.get()};
        if (ImGui.sliderInt("##minimapStep", step, 0, Math.max(0, steps), step[0] == 0 ? "all visited"
                : "step %d of " + steps)) {
            minimapStep.set(step[0]);
        }
        Set<String> rooms = step[0] == 0 ? null : WorldChecks.entered(order, step[0]);
        float playerX = Float.NaN;
        float playerY = Float.NaN;
        if (rooms != null && !rooms.isEmpty() && world != null) {
            String last = null;
            for (String r : rooms) {
                last = r;
            }
            WorldRoom wr = world.room(last);
            if (wr != null) {
                playerX = wr.x() + wr.width() / 2f;
                playerY = wr.y() + wr.height() / 2f;
            }
        }
        if (step[0] > 0 && step[0] <= steps) {
            ImGui.textWrapped(order.get(step[0] - 1));
        }
        int w = (int) Math.max(64f, ImGui.getContentRegionAvailX());
        int h = (int) Math.max(48f, w * 0.66f);
        Object key = List.of(System.identityHashCode(minimapData), String.valueOf(rooms), w, h, playerX, playerY);
        try {
            int tex = minimap.render(key, minimapData, WorldMinimapPreview.exploration(minimapData, rooms), w, h,
                    playerX, playerY);
            ImGui.image(tex, w, h, 0f, 1f, 1f, 0f);
        } catch (RuntimeException e) {
            ImGui.textDisabled("No minimap: " + e.getMessage());
        }
        ImGui.pushStyleColor(ImGuiCol.Text, ImGui.getStyle().getColor(ImGuiCol.TextDisabled));
        ImGui.textWrapped("kit-common MinimapData + MinimapWidget, as the game draws it");
        ImGui.popStyleColor();
    }

    private void ensureGl() {
        if (batch == null) {
            batch = new SpriteBatch();
            materials = new MaterialLibrary(new MaterialLibrary.Frame() {
                @Override
                public float time() {
                    return 0f;
                }

                @Override
                public Rectangle screen(Rectangle out) {
                    return out.set(0f, 0f, 1f, 1f);
                }
            });
        }
    }

    /** A room drawn once by the runtime's map renderer into its own frame buffer (until its map changes). */
    private Thumb thumb(Path file, TileMap map) {
        Thumb t = thumbs.get(file);
        if (t != null && t.map() == map) {
            return t;
        }
        dropThumb(file);
        ensureGl();
        Integer mw = map.tiled().getProperties().get("width", Integer.class);
        Integer mh = map.tiled().getProperties().get("height", Integer.class);
        Integer tw = map.tiled().getProperties().get("tilewidth", Integer.class);
        Integer th = map.tiled().getProperties().get("tileheight", Integer.class);
        int pw = Math.max(1, mw * tw);
        int ph = Math.max(1, mh * th);
        float scale = Math.min(1f, THUMB_MAX / (float) Math.max(pw, ph));
        FrameBuffer fb = new FrameBuffer(Pixmap.Format.RGBA8888, Math.max(1, Math.round(pw * scale)),
                Math.max(1, Math.round(ph * scale)), false);
        float ppu = resolution.pixelsPerUnit();
        OrthographicCamera cam = new OrthographicCamera();
        cam.setToOrtho(false, pw / ppu, ph / ppu);
        cam.update();
        PreviewRenderer renderer = new PreviewRenderer(batch, cam, ppu, materials);
        List<String> layers = renderLayers(map);
        renderer.setLayerNames(layers);
        TileMapRenderer tiles = new TileMapRenderer(map, renderer, time);
        fb.begin();
        try {
            Gdx.gl.glClearColor(0.09f, 0.09f, 0.11f, 1f);
            Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
            batch.setProjectionMatrix(cam.combined);
            batch.setColor(1f, 1f, 1f, 1f);
            batch.begin();
            for (String layer : layers) {
                tiles.drawLayer(layer, batch);
                batch.setShader(null);
            }
        } finally {
            if (batch.isDrawing()) {
                batch.end();
            }
            fb.end();
        }
        t = new Thumb(map, fb);
        thumbs.put(file, t);
        return t;
    }

    /** The render layers a map's layers name ({@code renderLayer}, own or a group's; default {@code world}). */
    static List<String> renderLayers(TileMap map) {
        Set<String> out = new LinkedHashSet<>();
        List<MapLayer> leaves = new ArrayList<>();
        leaves(map.tiled().getLayers(), leaves);
        for (MapLayer l : leaves) {
            String name = null;
            for (MapLayer at = l; at != null && name == null; at = at.getParent()) {
                name = at.getProperties().get(TileMapRenderer.RENDER_LAYER, String.class);
            }
            out.add(name == null || name.isBlank() ? TileMapRenderer.DEFAULT_LAYER : name);
        }
        if (out.isEmpty()) {
            out.add(TileMapRenderer.DEFAULT_LAYER);
        }
        return new ArrayList<>(out);
    }

    private static void leaves(com.badlogic.gdx.maps.MapLayers layers, List<MapLayer> out) {
        for (MapLayer l : layers) {
            if (l instanceof com.badlogic.gdx.maps.MapGroupLayer g) {
                leaves(g.getLayers(), out);
            } else {
                out.add(l);
            }
        }
    }

    private void dropThumb(Path file) {
        Thumb t = thumbs.remove(file);
        if (t != null) {
            t.buffer().dispose();
        }
    }

    @Override
    public void dispose() {
        checker.shutdownNow();
        for (Thumb t : thumbs.values()) {
            t.buffer().dispose();
        }
        thumbs.clear();
        for (LoadedMap m : maps.values()) {
            if (m.map() != null) {
                m.map().tiled().dispose();
            }
        }
        maps.clear();
        minimap.dispose();
        if (batch != null) {
            batch.dispose();
            batch = null;
        }
    }

    /** A stopped clock: rooms are still pictures. */
    private static final class StillTime implements Time {
        @Override
        public float delta() {
            return 0f;
        }

        @Override
        public float unscaledDelta() {
            return 0f;
        }

        @Override
        public float fixedDelta() {
            return 1f / 60f;
        }

        @Override
        public float alpha() {
            return 1f;
        }

        @Override
        public double elapsed() {
            return 0d;
        }

        @Override
        public double unscaledElapsed() {
            return 0d;
        }

        @Override
        public long fixedTick() {
            return 0L;
        }

        @Override
        public float timeScale() {
            return 1f;
        }

        @Override
        public void setTimeScale(float scale) {
        }

        @Override
        public boolean paused() {
            return false;
        }

        @Override
        public void setPaused(boolean paused) {
        }

        @Override
        public void step() {
        }

        @Override
        public long droppedFixedSteps() {
            return 0L;
        }
    }

    @Override
    public String toString() {
        return String.format(Locale.ROOT, "WorldPanel[%s]", doc.file().getFileName());
    }
}
