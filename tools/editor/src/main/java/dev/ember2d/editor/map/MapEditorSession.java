package dev.ember2d.editor.map;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One open map in the editor (F-056) without any UI: the document, its history, the current tool, brush, layer,
 * selection and clipboard, and the editor-only visibility and lock of layers. The Map tab draws it; tests drive it
 * directly. Every edit goes through here so that it is recorded for undo.
 */
final class MapEditorSession {

    enum Tool {
        BRUSH("Brush", "B", imgui.flag.ImGuiKey.B),
        ERASER("Eraser", "E", imgui.flag.ImGuiKey.E),
        RECTANGLE("Rectangle", "R", imgui.flag.ImGuiKey.R),
        BUCKET("Bucket", "G", imgui.flag.ImGuiKey.G),
        PICKER("Picker", "I", imgui.flag.ImGuiKey.I),
        SELECT("Select", "M", imgui.flag.ImGuiKey.M),
        TERRAIN("Terrain", "T", imgui.flag.ImGuiKey.T);

        final String label;
        final String key;
        /** The ImGui key code (a compile-time constant; no native call). */
        final int imguiKey;

        Tool(String label, String key, int imguiKey) {
            this.label = label;
            this.key = key;
            this.imguiKey = imguiKey;
        }
    }

    /** A rectangle of cells, corners included, in any order. */
    record Area(int x0, int y0, int x1, int y1) {
        int left() {
            return Math.min(x0, x1);
        }

        int top() {
            return Math.min(y0, y1);
        }

        int right() {
            return Math.max(x0, x1);
        }

        int bottom() {
            return Math.max(y0, y1);
        }

        int width() {
            return right() - left() + 1;
        }

        int height() {
            return bottom() - top() + 1;
        }
    }

    private final MapDocument doc;
    private final MapHistory history = new MapHistory();
    private final LayerOps layerOps;
    private final MapOps mapOps;
    private final List<String> readOnlyReasons;
    /** Set for built-in demos: the map can be edited but is never saved. */
    private final String saveBlockedReason;
    private final Set<String> hidden = new HashSet<>();
    private final Set<String> locked = new HashSet<>();

    private Tool tool = Tool.BRUSH;
    private int[][] brush;
    private String layerPath;
    private Area selection;
    private int[][] clipboard;
    private int stroke;
    private boolean strokeOpen;
    private TerrainBrush terrainBrush;

    private MapEditorSession(MapDocument doc, List<String> readOnlyReasons, String saveBlockedReason) {
        this.doc = doc;
        this.readOnlyReasons = List.copyOf(readOnlyReasons);
        this.saveBlockedReason = saveBlockedReason;
        this.layerOps = new LayerOps(doc);
        this.mapOps = new MapOps(doc);
        List<MapDocument.TileLayerRef> tiles = doc.tileLayers();
        this.layerPath = tiles.isEmpty() ? null : tiles.get(0).path();
    }

    /**
     * Loads a map. It is read-only when the round-trip gate finds something the editor cannot write back unchanged.
     * {@code saveBlockedReason} (a built-in demo) keeps it editable but refuses to save it.
     */
    static MapEditorSession open(Path mapFile, String saveBlockedReason) throws IOException {
        MapDocument doc = MapDocument.load(mapFile);
        MapDocument.RoundTrip gate = doc.check();
        return new MapEditorSession(doc, new ArrayList<>(gate.reasons()), saveBlockedReason);
    }

    MapDocument document() {
        return doc;
    }

    MapHistory history() {
        return history;
    }

    LayerOps layerOps() {
        return layerOps;
    }

    MapOps mapOps() {
        return mapOps;
    }

    boolean readOnly() {
        return !readOnlyReasons.isEmpty();
    }

    List<String> readOnlyReasons() {
        return readOnlyReasons;
    }

    /** Why saving is refused (a built-in demo), or null. */
    String saveBlockedReason() {
        return saveBlockedReason;
    }

    // ------------------------------------------------------------------ tools and brush

    Tool tool() {
        return tool;
    }

    void tool(Tool t) {
        tool = t;
    }

    int[][] brush() {
        return brush;
    }

    void brush(int[][] b) {
        brush = b;
    }

    void flipBrushH() {
        if (brush != null) {
            brush = TilePaint.flipBrushH(brush);
        }
    }

    void flipBrushV() {
        if (brush != null) {
            brush = TilePaint.flipBrushV(brush);
        }
    }

    void rotateBrush() {
        if (brush != null) {
            brush = TilePaint.rotateBrush(brush);
        }
    }

    /** A brush of the tileset's tiles between two palette cells (column, row; any order, inclusive). */
    void brushFromTileset(MapDocument.Tileset ts, int c0, int r0, int c1, int r1) {
        int columns = Math.max(1, ts.columns());
        int[][] b = new int[Math.abs(r1 - r0) + 1][Math.abs(c1 - c0) + 1];
        for (int r = 0; r < b.length; r++) {
            for (int c = 0; c < b[r].length; c++) {
                int local = (Math.min(r0, r1) + r) * columns + Math.min(c0, c1) + c;
                b[r][c] = local < ts.tileCount() ? ts.firstGid() + local : 0;
            }
        }
        brush = b;
    }

    // ------------------------------------------------------------------ layers

    String layerPath() {
        return layerPath;
    }

    void layerPath(String path) {
        layerPath = path;
    }

    /** The current layer as a paintable tile layer, or null. */
    MapDocument.TileLayerRef tileLayer() {
        if (layerPath == null) {
            return null;
        }
        for (MapDocument.TileLayerRef ref : doc.tileLayers()) {
            if (ref.path().equals(layerPath)) {
                return ref;
            }
        }
        return null;
    }

    boolean hidden(String path) {
        return inherited(hidden, path);
    }

    boolean locked(String path) {
        return inherited(locked, path);
    }

    /** Editor-only visibility: not saved, the file's {@code visible} is unchanged. */
    void setHidden(String path, boolean value) {
        set(hidden, path, value);
    }

    /** Editor-only lock: a locked layer (or one in a locked group) is not painted. */
    void setLocked(String path, boolean value) {
        set(locked, path, value);
    }

    boolean ownHidden(String path) {
        return hidden.contains(path);
    }

    boolean ownLocked(String path) {
        return locked.contains(path);
    }

    private static void set(Set<String> set, String path, boolean value) {
        if (value) {
            set.add(path);
        } else {
            set.remove(path);
        }
    }

    private static boolean inherited(Set<String> set, String path) {
        for (String p = path; p != null; p = p.contains("/") ? p.substring(0, p.lastIndexOf('/')) : null) {
            if (set.contains(p)) {
                return true;
            }
        }
        return false;
    }

    /** Why the current layer cannot be painted, or null when it can. */
    String paintBlocked() {
        if (readOnly()) {
            return "read-only";
        }
        if (tileLayer() == null) {
            return layerPath == null ? "no layer selected" : "not a tile layer";
        }
        if (locked(layerPath)) {
            return "layer locked";
        }
        if (hidden(layerPath)) {
            return "layer hidden";
        }
        return null;
    }

    /** Renaming or moving layers changes their paths: keeps the editor-only state and current layer in step. */
    void renamed(String oldPath, String newPath) {
        rekey(hidden, oldPath, newPath);
        rekey(locked, oldPath, newPath);
        if (layerPath != null && (layerPath.equals(oldPath) || layerPath.startsWith(oldPath + "/"))) {
            layerPath = newPath + layerPath.substring(oldPath.length());
        }
    }

    private static void rekey(Set<String> set, String oldPath, String newPath) {
        List<String> moved = new ArrayList<>();
        for (String p : set) {
            if (p.equals(oldPath) || p.startsWith(oldPath + "/")) {
                moved.add(p);
            }
        }
        for (String p : moved) {
            set.remove(p);
            set.add(newPath + p.substring(oldPath.length()));
        }
    }

    // ------------------------------------------------------------------ painting

    /** Starts a stroke: everything painted until {@link #endStroke()} is one undo step. */
    void beginStroke() {
        stroke++;
        strokeOpen = true;
    }

    void endStroke() {
        strokeOpen = false;
        history.endStroke();
    }

    private String strokeKey() {
        return strokeOpen ? "stroke:" + stroke : null;
    }

    private boolean paint(String label, int[] indices, int[] gids) {
        MapDocument.TileLayerRef ref = tileLayer();
        if (paintBlocked() != null || indices.length == 0) {
            return false;
        }
        MapDocument.TileChange change = doc.setTiles(ref, indices, gids, label);
        history.record(change, strokeKey());
        return change.indices().length > 0;
    }

    /**
     * The terrain brush's table (F-057) for the current layer; null clears it. The brush and its terrain grid are kept
     * while the layer and table stay the same.
     *
     * @throws IllegalArgumentException when the runtime parser rejects the table
     */
    void terrainTable(dev.ember2d.editor.autotile.AutotileTableDocument table, int firstGid) {
        MapDocument.TileLayerRef ref = tileLayer();
        terrainBrush = table == null || ref == null ? null : new TerrainBrush(doc, ref, table, firstGid);
    }

    TerrainBrush terrainBrush() {
        MapDocument.TileLayerRef ref = tileLayer();
        return terrainBrush != null && ref != null && terrainBrush.layer().equals(ref) ? terrainBrush : null;
    }

    /** Turns terrain on or off at a cell with the terrain brush; part of the open stroke. */
    boolean terrainAt(int x, int y, boolean on) {
        TerrainBrush tb = terrainBrush();
        if (tb == null || paintBlocked() != null) {
            return false;
        }
        MapDocument.TileChange change = tb.paint(x, y, on, on ? "Paint terrain" : "Erase terrain");
        history.record(change, strokeKey());
        return change.indices().length > 0;
    }

    /** Stamps the brush with its top-left cell at (x, y). */
    boolean brushAt(int x, int y) {
        MapDocument.TileLayerRef ref = tileLayer();
        if (brush == null || ref == null) {
            return false;
        }
        TilePaint.Cells cells = TilePaint.stamp(brush, x, y, ref.width(), ref.height());
        return paint("Paint", cells.indices(), cells.gids());
    }

    /** Clears the cells the brush covers (one cell without a brush). */
    boolean eraseAt(int x, int y) {
        MapDocument.TileLayerRef ref = tileLayer();
        if (ref == null) {
            return false;
        }
        int rows = brush == null ? 1 : brush.length;
        int cols = brush == null ? 1 : brush[0].length;
        int[] idx = TilePaint.rectangle(x, Math.max(0, y), x + cols - 1, Math.min(ref.height() - 1, y + rows - 1),
                ref.width());
        return paint("Erase", idx, new int[idx.length]);
    }

    /** Fills an area with the brush repeated from its top-left corner; the brush's empty cells do not paint. */
    boolean fillArea(Area area) {
        MapDocument.TileLayerRef ref = tileLayer();
        if (brush == null || ref == null) {
            return false;
        }
        int top = Math.max(0, area.top());
        int bottom = Math.min(ref.height() - 1, area.bottom());
        int[] idx = TilePaint.rectangle(area.left(), top, area.right(), bottom, ref.width());
        return paintPattern("Fill rectangle", idx, ref.width(), area.left(), area.top());
    }

    /** Bucket fill from (x, y) with the brush repeated from that cell. */
    boolean bucketAt(int x, int y) {
        MapDocument.TileLayerRef ref = tileLayer();
        if (brush == null || ref == null) {
            return false;
        }
        int[] idx = TilePaint.bucket(doc.grid(ref).gids, ref.width(), ref.height(), x, y);
        return paintPattern("Bucket fill", idx, ref.width(), x, y);
    }

    private boolean paintPattern(String label, int[] cells, int width, int originX, int originY) {
        int rows = brush.length;
        int cols = brush[0].length;
        int[] idx = new int[cells.length];
        int[] gids = new int[cells.length];
        int n = 0;
        for (int k : cells) {
            int x = k % width;
            int y = k / width;
            int gid = brush[Math.floorMod(y - originY, rows)][Math.floorMod(x - originX, cols)];
            if (gid != 0) {
                idx[n] = k;
                gids[n] = gid;
                n++;
            }
        }
        return paint(label, java.util.Arrays.copyOf(idx, n), java.util.Arrays.copyOf(gids, n));
    }

    /** Takes the tile under (x, y) on the current layer as the brush; an empty cell clears the brush. */
    void pickAt(int x, int y) {
        MapDocument.TileLayerRef ref = tileLayer();
        if (ref == null) {
            return;
        }
        int gid = doc.gid(ref, x, y);
        brush = gid == 0 ? null : new int[][] {{gid}};
    }

    // ------------------------------------------------------------------ selection

    Area selection() {
        return selection;
    }

    void select(Area area) {
        selection = area;
    }

    int[][] clipboard() {
        return clipboard;
    }

    /** Copies the selected cells of the current layer. */
    boolean copy() {
        MapDocument.TileLayerRef ref = tileLayer();
        if (selection == null || ref == null) {
            return false;
        }
        int[][] out = new int[selection.height()][selection.width()];
        for (int r = 0; r < out.length; r++) {
            for (int c = 0; c < out[r].length; c++) {
                out[r][c] = doc.gid(ref, selection.left() + c, selection.top() + r);
            }
        }
        clipboard = out;
        return true;
    }

    boolean cut() {
        if (paintBlocked() != null || !copy()) {
            return false;
        }
        return clearSelection("Cut");
    }

    boolean deleteSelection() {
        return clearSelection("Delete");
    }

    private boolean clearSelection(String label) {
        MapDocument.TileLayerRef ref = tileLayer();
        if (selection == null || ref == null) {
            return false;
        }
        int[] idx = TilePaint.rectangle(selection.left(), Math.max(0, selection.top()), selection.right(),
                Math.min(ref.height() - 1, selection.bottom()), ref.width());
        return paint(label, idx, new int[idx.length]);
    }

    /** Takes the clipboard as the brush (as Tiled does); paint it with the brush tool. */
    boolean paste() {
        if (clipboard == null) {
            return false;
        }
        brush = clipboard;
        tool = Tool.BRUSH;
        return true;
    }

    // ------------------------------------------------------------------ other edits, history, save

    /** Records a structural change (layers, properties, tileset flags) made by the caller. */
    void record(MapDocument.Change change) {
        if (readOnly()) {
            change.apply(doc, true);   // never reached by the UI; keeps a read-only map unchanged
            return;
        }
        history.record(change, null);
    }

    boolean undo() {
        return !readOnly() && history.undo(doc);
    }

    boolean redo() {
        return !readOnly() && history.redo(doc);
    }

    boolean dirty() {
        return history.dirty();
    }

    /** "This tileset is used by N maps" for each changed external tileset that other maps also use. */
    List<String> sharedTilesetWarnings(List<Path> gameMaps) {
        List<String> out = new ArrayList<>();
        for (Path ts : doc.changedTilesets()) {
            int n = MapDocument.mapsUsing(ts, gameMaps);
            if (n > 1) {
                out.add("The tileset " + ts.getFileName() + " is used by " + n + " maps");
            }
        }
        return out;
    }

    /** Saves the map and every changed tileset; a failure leaves the old files and keeps the changes. */
    void save() throws IOException {
        if (readOnly()) {
            throw new IOException("The map is read-only");
        }
        if (saveBlockedReason != null) {
            throw new IOException(saveBlockedReason);
        }
        Map<Path, byte[]> files = doc.write();
        MapFiles.writeAll(files);
        doc.markSaved();
        history.markSaved();
    }
}
