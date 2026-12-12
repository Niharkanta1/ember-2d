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

    /** The tools on an object layer (F-074). */
    enum ObjectTool {
        SELECT("Select", "S", imgui.flag.ImGuiKey.S),
        POINT("Point", "P", imgui.flag.ImGuiKey.P),
        RECTANGLE("Rectangle", "R", imgui.flag.ImGuiKey.R);

        final String label;
        final String key;
        final int imguiKey;

        ObjectTool(String label, String key, int imguiKey) {
            this.label = label;
            this.key = key;
            this.imguiKey = imguiKey;
        }
    }

    /** Objects copied in any open map; pasted into another map with new ids (F-074). */
    private static List<MapObjectData> objectClipboard = List.of();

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
    private final ObjectLayerOps objectOps;
    private ObjectTool objectTool = ObjectTool.SELECT;
    /** The type (prefab id) the Point and Rectangle tools give new objects; empty for none. */
    private String newObjectType = "";
    private final Set<Integer> selectedObjects = new java.util.LinkedHashSet<>();

    private MapEditorSession(MapDocument doc, List<String> readOnlyReasons, String saveBlockedReason) {
        this.doc = doc;
        this.readOnlyReasons = List.copyOf(readOnlyReasons);
        this.saveBlockedReason = saveBlockedReason;
        this.layerOps = new LayerOps(doc);
        this.mapOps = new MapOps(doc);
        this.objectOps = new ObjectLayerOps(doc);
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

    // ------------------------------------------------------------------ objects (F-074)

    ObjectLayerOps objectOps() {
        return objectOps;
    }

    ObjectTool objectTool() {
        return objectTool;
    }

    void objectTool(ObjectTool t) {
        objectTool = t;
    }

    String newObjectType() {
        return newObjectType;
    }

    void newObjectType(String type) {
        newObjectType = type == null ? "" : type;
    }

    /** The current layer when it is an object layer, else null. */
    String objectLayer() {
        if (layerPath == null) {
            return null;
        }
        Object l = doc.layer(layerPath);
        return l != null && doc.kind(l) == MapDocument.LayerKind.OBJECTS ? layerPath : null;
    }

    /** Why the current object layer cannot be edited, or null when it can. */
    String objectEditBlocked() {
        if (readOnly()) {
            return "read-only";
        }
        if (objectLayer() == null) {
            return layerPath == null ? "no layer selected" : "not an object layer";
        }
        if (locked(layerPath)) {
            return "layer locked";
        }
        if (hidden(layerPath)) {
            return "layer hidden";
        }
        return null;
    }

    /** The objects of the current object layer (empty when it is not one). */
    List<MapObjectData> objects() {
        String layer = objectLayer();
        return layer == null ? List.of() : objectOps.objects(layer);
    }

    /** The selected objects that still exist on the current layer, in layer order. */
    List<MapObjectData> selectedObjects() {
        List<MapObjectData> out = new ArrayList<>();
        for (MapObjectData o : objects()) {
            if (selectedObjects.contains(o.id())) {
                out.add(o);
            }
        }
        return out;
    }

    List<Integer> selectedIds() {
        return selectedObjects().stream().map(MapObjectData::id).toList();
    }

    void selectObjects(java.util.Collection<Integer> ids, boolean add) {
        if (!add) {
            selectedObjects.clear();
        }
        selectedObjects.addAll(ids);
    }

    void clearObjectSelection() {
        selectedObjects.clear();
    }

    /** The top-most object of the current layer at a map pixel (points within {@code radius} pixels), or null. */
    MapObjectData objectAt(float px, float py, float radius) {
        List<MapObjectData> all = objects();
        for (int i = all.size() - 1; i >= 0; i--) {
            if (all.get(i).contains(px, py, radius)) {
                return all.get(i);
            }
        }
        return null;
    }

    /** Selects the top-most object at a map pixel; Shift adds to (or removes from) the selection. */
    MapObjectData clickObject(float px, float py, float radius, boolean add) {
        MapObjectData hit = objectAt(px, py, radius);
        if (hit == null) {
            if (!add) {
                selectedObjects.clear();
            }
            return null;
        }
        if (add && selectedObjects.contains(hit.id())) {
            selectedObjects.remove(hit.id());
        } else {
            selectObjects(List.of(hit.id()), add);
        }
        return hit;
    }

    /** Selects the objects inside a box of map pixels. */
    void boxSelect(float x0, float y0, float x1, float y1, boolean add) {
        List<Integer> ids = new ArrayList<>();
        for (MapObjectData o : objects()) {
            if (o.inside(x0, y0, x1, y1)) {
                ids.add(o.id());
            }
        }
        selectObjects(ids, add);
    }

    private boolean objectEdit(java.util.function.Supplier<MapDocument.Change> edit) {
        if (objectEditBlocked() != null) {
            return false;
        }
        history.record(edit.get(), null);
        return true;
    }

    /** Places a point (Point tool) with the new object type; it becomes the selection. */
    boolean placePoint(float px, float py) {
        if (objectEditBlocked() != null) {
            return false;
        }
        ObjectLayerOps.Added a = objectOps.add(objectLayer(), "", newObjectType, px, py, 0f, 0f, true);
        history.record(a.change(), null);
        selectObjects(a.ids(), false);
        return true;
    }

    /** Places a rectangle between two map pixels (Rectangle tool); empty drags make nothing. */
    boolean placeRectangle(float x0, float y0, float x1, float y1) {
        float w = Math.abs(x1 - x0);
        float h = Math.abs(y1 - y0);
        if (objectEditBlocked() != null || w <= 0f || h <= 0f) {
            return false;
        }
        ObjectLayerOps.Added a = objectOps.add(objectLayer(), "", newObjectType, Math.min(x0, x1), Math.min(y0, y1),
                w, h, false);
        history.record(a.change(), null);
        selectObjects(a.ids(), false);
        return true;
    }

    /** Whether the current layer is a room map's {@code connectors} layer (the Rectangle tool draws connectors). */
    boolean onConnectors() {
        return RoomView.CONNECTORS.equals(objectLayer()) && RoomView.isRoomMap(doc);
    }

    /**
     * The Connector tool: a drag between two map pixels becomes a connector on the nearest edge with its {@code side}
     * (one undo step); it becomes the selection.
     */
    boolean placeConnector(float x0, float y0, float x1, float y1) {
        if (objectEditBlocked() != null || !onConnectors()) {
            return false;
        }
        RoomView.Connector c = RoomView.connectorFor(x0, y0, x1, y1, doc.width(), doc.height(), doc.tileWidth(),
                doc.tileHeight());
        ObjectLayerOps.Added a = objectOps.add(objectLayer(), "", "", c.x(), c.y(), c.width(), c.height(), false,
                Map.of("side", new MapObjectData.TypedValue("string", c.sideName())), "Add " + c.sideName()
                        + " connector");
        history.record(a.change(), null);
        selectObjects(a.ids(), false);
        return true;
    }

    /** Sets (or with a blank value removes) a room property; bad values throw before anything changes. */
    boolean setRoomProperty(String name, String value) {
        if (readOnly()) {
            return false;
        }
        String checked = RoomView.check(name, value);
        history.record(mapOps.setProperty(name, RoomView.PROPERTIES.get(name), checked), null);
        return true;
    }

    /** {@code empty = floor} on or off. */
    boolean setEmptyIsFloor(boolean on) {
        if (readOnly()) {
            return false;
        }
        history.record(mapOps.setProperty("empty", "string", on ? "floor" : null), null);
        return true;
    }

    /**
     * Adds a room layer when it is missing: {@code connectors} and {@code markers} (object layers, not spawned),
     * {@code chance} and {@code terrain} (tile layers); returns false when it is already there.
     */
    boolean addRoomLayer(String name) {
        if (readOnly() || doc.layer(name) != null) {
            return false;
        }
        boolean objects = name.equals(RoomView.CONNECTORS) || name.equals(RoomView.MARKERS);
        int index = doc.layers().stream().filter(l -> !l.path().contains("/")).toList().size();
        MapDocument.SnapshotChange added = (MapDocument.SnapshotChange) layerOps.add("", index, name, objects
                ? MapDocument.LayerKind.OBJECTS : MapDocument.LayerKind.TILES);
        if (objects) {
            // one undo step: the layer and its spawn = false
            MapDocument.SnapshotChange spawn = (MapDocument.SnapshotChange) objectOps.setSpawnOff(name, true);
            added = new MapDocument.SnapshotChange("Add layer " + name, null, added.before(), spawn.after());
        }
        history.record(added, null);
        layerPath = name;
        return true;
    }

    /** Moves the selected points and rectangles by a pixel offset (one undo step). */
    boolean moveSelectedObjects(float dx, float dy) {
        List<Integer> ids = editableSelection();
        if (ids.isEmpty() || dx == 0f && dy == 0f) {
            return false;
        }
        return objectEdit(() -> objectOps.move(ids, dx, dy));
    }

    boolean setObjectBounds(int id, float x, float y, float w, float h) {
        return objectEdit(() -> objectOps.setBounds(id, x, y, w, h));
    }

    boolean deleteSelectedObjects() {
        List<Integer> ids = selectedIds();
        if (ids.isEmpty()) {
            return false;
        }
        boolean done = objectEdit(() -> objectOps.delete(ids));
        if (done) {
            selectedObjects.clear();
        }
        return done;
    }

    /** Ctrl+D: copies of the selection one tile to the right and down; the copies become the selection. */
    boolean duplicateSelectedObjects() {
        List<Integer> ids = editableSelection();
        if (ids.isEmpty() || objectEditBlocked() != null) {
            return false;
        }
        ObjectLayerOps.Added a = objectOps.duplicate(ids, doc.tileWidth(), doc.tileHeight());
        history.record(a.change(), null);
        selectObjects(a.ids(), false);
        return true;
    }

    /** Copies the selected points and rectangles (for this map or another). */
    boolean copyObjects() {
        List<MapObjectData> sel = selectedObjects().stream().filter(MapObjectData::editable).toList();
        if (sel.isEmpty()) {
            return false;
        }
        objectClipboard = List.copyOf(sel);
        return true;
    }

    boolean cutObjects() {
        return objectEditBlocked() == null && copyObjects() && deleteSelectedObjects();
    }

    /**
     * Pastes copied objects into the current object layer, the group's top-left corner at a map pixel (or one tile
     * further when {@code at} is null); the pasted objects become the selection.
     */
    boolean pasteObjects(float[] at) {
        if (objectClipboard.isEmpty() || objectEditBlocked() != null) {
            return false;
        }
        float minX = Float.MAX_VALUE;
        float minY = Float.MAX_VALUE;
        for (MapObjectData o : objectClipboard) {
            minX = Math.min(minX, o.x());
            minY = Math.min(minY, o.y());
        }
        float dx = at == null ? doc.tileWidth() : at[0] - minX;
        float dy = at == null ? doc.tileHeight() : at[1] - minY;
        ObjectLayerOps.Added a = objectOps.paste(objectLayer(), objectClipboard, dx, dy);
        history.record(a.change(), null);
        selectObjects(a.ids(), false);
        return true;
    }

    static boolean hasObjectClipboard() {
        return !objectClipboard.isEmpty();
    }

    static void clearObjectClipboard() {
        objectClipboard = List.of();
    }

    boolean setObjectName(int id, String name) {
        return objectEdit(() -> objectOps.setName(id, name));
    }

    boolean setObjectType(int id, String type) {
        return objectEdit(() -> objectOps.setType(id, type));
    }

    /** Sets (or with value null removes) a typed custom property; bad values throw before anything changes. */
    boolean setObjectProperty(int id, String name, String type, String value) {
        return objectEdit(() -> objectOps.setProperty(id, name, type, value));
    }

    private List<Integer> editableSelection() {
        return selectedObjects().stream().filter(MapObjectData::editable).map(MapObjectData::id).toList();
    }

    /**
     * Snaps a map pixel to the tile grid, or to half tiles with {@code half}; {@code free} (Ctrl) leaves it as it is.
     */
    static float snap(float value, float cell, boolean half, boolean free) {
        if (free || cell <= 0f) {
            return value;
        }
        float step = half ? cell / 2f : cell;
        return Math.round(value / step) * step;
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
