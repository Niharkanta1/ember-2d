package dev.ember2d.editor.map;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import dev.ember2d.editor.map.TileShapeDocument.Kind;
import dev.ember2d.editor.map.TileShapeDocument.Shape;
import dev.ember2d.editor.map.TileShapeDocument.Use;
import dev.ember2d.editor.ui.Theme;
import imgui.ImDrawList;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.flag.ImGuiKey;
import imgui.type.ImInt;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Tile Shapes mode of the Map tab's tileset palette (F-067): one tile enlarged, with rectangle, polygon, ellipse and
 * select/move tools, snapping, uses and options. Every finished edit writes the tile's shapes through
 * {@link TileShapeDocument} as one undoable change of the session. The editing logic works in tile pixels (y down)
 * and has no ImGui in it; {@link #draw} is the view.
 */
final class TileShapeTool {

    /** The drawing tools and their keys. */
    enum Mode {
        RECTANGLE("Rectangle", "R", ImGuiKey.R), POLYGON("Polygon", "P", ImGuiKey.P),
        ELLIPSE("Ellipse", "E", ImGuiKey.E), SELECT("Select/Move", "V", ImGuiKey.V);

        final String label;
        final String key;
        final int imguiKey;

        Mode(String label, String key, int imguiKey) {
            this.label = label;
            this.key = key;
            this.imguiKey = imguiKey;
        }
    }

    /** Snapping: whole pixels, or a fraction of the tile. */
    enum Snap {
        PIXEL("Pixel", 0), HALF("1/2 tile", 2), QUARTER("1/4 tile", 4), EIGHTH("1/8 tile", 8);

        final String label;
        final int divisions;

        Snap(String label, int divisions) {
            this.label = label;
            this.divisions = divisions;
        }
    }

    private enum Drag { NONE, CREATE, MOVE, VERTEX }

    static final int COLOR_COLLISION = MapEditorPanel.color(1f, 0.3f, 0.25f, 1f);
    static final int COLOR_OCCLUDER = MapEditorPanel.color(1f, 0.85f, 0.2f, 1f);
    static final int COLOR_NAV = MapEditorPanel.color(0.35f, 0.6f, 1f, 1f);
    private static final int COLOR_IGNORED = MapEditorPanel.color(0.6f, 0.6f, 0.6f, 1f);
    private static final int COLOR_BACK = MapEditorPanel.color(0.12f, 0.12f, 0.14f, 1f);
    private static final int COLOR_SNAP = MapEditorPanel.color(1f, 1f, 1f, 0.08f);
    private static final int COLOR_EDGE = MapEditorPanel.color(1f, 1f, 1f, 0.5f);
    private static final int COLOR_HANDLE = MapEditorPanel.color(1f, 1f, 1f, 1f);
    private static final int COLOR_DRAFT = MapEditorPanel.color(0.56f, 0.88f, 0.68f, 1f);
    private static final String[] OCCLUDER_MODES = {"(not set)", "behind", "full"};

    private static List<Shape> clipboard = List.of();

    private final MapEditorSession session;
    private MapDocument.Tileset tileset;
    private int tile = -1;
    private List<Shape> shapes = new ArrayList<>();
    private int loadedVersion = -1;
    private int selected = -1;
    private Mode mode = Mode.RECTANGLE;
    private Snap snap = Snap.PIXEL;
    private final Set<Use> newUses = EnumSet.of(Use.COLLISION);
    private final List<float[]> polygon = new ArrayList<>();
    private Drag drag = Drag.NONE;
    private float[] dragStart;
    private float[] dragNow;
    private int dragVertex = -1;
    private Shape dragOrigin;
    private String status;
    private final ImInt layersInput = new ImInt();
    private boolean layersActive;

    TileShapeTool(MapEditorSession session) {
        this.session = session;
    }

    // ------------------------------------------------------------------ state

    /** Opens a tile for editing (drops a polygon in progress). */
    void open(MapDocument.Tileset ts, int localId) {
        if (ts != tileset || localId != tile) {
            tileset = ts;
            tile = localId;
            selected = -1;
            polygon.clear();
            drag = Drag.NONE;
            status = null;
            loadedVersion = -1;
        }
        refresh();
    }

    MapDocument.Tileset tileset() {
        return tileset;
    }

    int tile() {
        return tile;
    }

    Mode mode() {
        return mode;
    }

    void mode(Mode m) {
        if (m != Mode.POLYGON) {
            polygon.clear();
        }
        mode = m;
    }

    Snap snap() {
        return snap;
    }

    void snap(Snap s) {
        snap = s;
    }

    int selected() {
        return selected;
    }

    void select(int index) {
        selected = index >= 0 && index < shapes.size() ? index : -1;
    }

    String status() {
        return status;
    }

    /** The tile's shapes as shown: the file's, or the working copy while a drag is under way. */
    List<Shape> shapes() {
        refresh();
        return List.copyOf(shapes);
    }

    /** The polygon in progress, as absolute tile pixels. */
    List<float[]> polygonDraft() {
        return List.copyOf(polygon);
    }

    /** The rectangle or ellipse being drawn {x, y, w, h}, or null. */
    float[] createDraft() {
        if (drag != Drag.CREATE || dragStart == null || dragNow == null) {
            return null;
        }
        return box(dragStart, dragNow);
    }

    private void refresh() {
        if (tileset == null || drag != Drag.NONE) {
            return;
        }
        MapDocument doc = session.document();
        if (doc.version != loadedVersion) {
            MapDocument.Tileset now = find(doc, tileset);
            if (now == null) {
                tileset = null;
                tile = -1;
                shapes = new ArrayList<>();
                return;
            }
            tileset = now;
            shapes = new ArrayList<>(TileShapeDocument.read(doc, tileset, tile));
            loadedVersion = doc.version;
            if (selected >= shapes.size()) {
                selected = -1;
            }
        }
    }

    /** The same tileset after a structural edit (tilesets are re-read as new records). */
    private static MapDocument.Tileset find(MapDocument doc, MapDocument.Tileset old) {
        for (MapDocument.Tileset t : doc.tilesets()) {
            if (t.firstGid() == old.firstGid() && java.util.Objects.equals(t.file(), old.file())) {
                return t;
            }
        }
        return null;
    }

    /** The uses the checkboxes show: the selected shape's, or those new shapes get. */
    Set<Use> uses() {
        refresh();
        if (selected >= 0) {
            return shapes.get(selected).uses();
        }
        return EnumSet.copyOf(newUses);
    }

    // ------------------------------------------------------------------ geometry

    /** Snaps a tile point to the current step. */
    float[] snapPoint(float px, float py) {
        if (snap == Snap.PIXEL) {
            return new float[] {Math.round(px), Math.round(py)};
        }
        float sx = tileset.tileWidth() / (float) snap.divisions;
        float sy = tileset.tileHeight() / (float) snap.divisions;
        return new float[] {Math.round(px / sx) * sx, Math.round(py / sy) * sy};
    }

    private static float[] box(float[] a, float[] b) {
        return new float[] {Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.abs(b[0] - a[0]), Math.abs(b[1] - a[1])};
    }

    /** The handles of a shape (absolute tile pixels): corners of a box, or a polygon's points. None when turned. */
    static float[] handles(Shape s) {
        if (s.rotation() != 0f || s.kind() == Kind.OTHER) {
            return new float[0];
        }
        if (s.kind() == Kind.RECTANGLE || s.kind() == Kind.ELLIPSE) {
            return new float[] {s.x(), s.y(), s.x() + s.width(), s.y(), s.x() + s.width(), s.y() + s.height(), s.x(),
                s.y() + s.height()};
        }
        float[] rel = s.points();
        float[] out = new float[rel.length];
        for (int i = 0; i < rel.length; i += 2) {
            out[i] = s.x() + rel[i];
            out[i + 1] = s.y() + rel[i + 1];
        }
        return out;
    }

    /** Whether a tile point is on the shape: inside a closed outline, or within {@code radius} of a polyline. */
    static boolean hit(Shape s, float px, float py, float radius) {
        if (s.kind() == Kind.OTHER) {
            return false;
        }
        float[] o = TileShapeOverlay.outline(s);
        if (s.kind() == Kind.POLYLINE) {
            for (int i = 0; i + 3 < o.length; i += 2) {
                if (segmentDistance(px, py, o[i], o[i + 1], o[i + 2], o[i + 3]) <= radius) {
                    return true;
                }
            }
            return false;
        }
        boolean inside = false;
        int n = o.length / 2;
        for (int i = 0, j = n - 1; i < n; j = i++) {
            float xi = o[i * 2];
            float yi = o[i * 2 + 1];
            float xj = o[j * 2];
            float yj = o[j * 2 + 1];
            if ((yi > py) != (yj > py) && px < (xj - xi) * (py - yi) / (yj - yi) + xi) {
                inside = !inside;
            }
        }
        return inside;
    }

    private static float segmentDistance(float px, float py, float ax, float ay, float bx, float by) {
        float dx = bx - ax;
        float dy = by - ay;
        float len = dx * dx + dy * dy;
        float t = len == 0f ? 0f : Math.max(0f, Math.min(1f, ((px - ax) * dx + (py - ay) * dy) / len));
        float cx = ax + t * dx - px;
        float cy = ay + t * dy - py;
        return (float) Math.sqrt(cx * cx + cy * cy);
    }

    // ------------------------------------------------------------------ editing (tile pixels)

    /** Mouse press at a tile point; {@code radius} is the handle size in tile pixels. */
    void press(float px, float py, float radius) {
        refresh();
        if (tileset == null) {
            return;
        }
        status = null;
        float[] p = snapPoint(px, py);
        switch (mode) {
            case RECTANGLE, ELLIPSE -> {
                drag = Drag.CREATE;
                dragStart = p;
                dragNow = p;
            }
            case POLYGON -> {
                if (polygon.size() >= 3 && Math.abs(polygon.get(0)[0] - px) <= radius
                        && Math.abs(polygon.get(0)[1] - py) <= radius) {
                    closePolygon();
                } else {
                    polygon.add(p);
                }
            }
            case SELECT -> pressSelect(px, py, radius);
        }
    }

    private void pressSelect(float px, float py, float radius) {
        if (selected >= 0) {
            float[] h = handles(shapes.get(selected));
            for (int i = 0; i + 1 < h.length; i += 2) {
                if (Math.abs(h[i] - px) <= radius && Math.abs(h[i + 1] - py) <= radius) {
                    drag = Drag.VERTEX;
                    dragVertex = i / 2;
                    dragOrigin = shapes.get(selected);
                    dragStart = new float[] {px, py};
                    dragNow = dragStart;
                    return;
                }
            }
        }
        for (int i = shapes.size() - 1; i >= 0; i--) {   // the topmost (last drawn) first
            if (hit(shapes.get(i), px, py, radius)) {
                selected = i;
                drag = Drag.MOVE;
                dragOrigin = shapes.get(i);
                dragStart = new float[] {px, py};
                dragNow = dragStart;
                return;
            }
        }
        selected = -1;
    }

    /** The mouse moved with the button down. */
    void dragTo(float px, float py) {
        if (drag == Drag.NONE) {
            return;
        }
        if (drag == Drag.CREATE) {
            dragNow = snapPoint(px, py);
            return;
        }
        dragNow = new float[] {px, py};
        Shape s = dragOrigin;
        if (drag == Drag.MOVE) {
            float[] at = snapPoint(s.x() + px - dragStart[0], s.y() + py - dragStart[1]);
            shapes.set(selected, s.withPosition(at[0], at[1]));
        } else {
            float[] p = snapPoint(px, py);
            shapes.set(selected, moveVertex(s, dragVertex, p[0], p[1]));
        }
    }

    /** A shape with one handle moved: a box keeps the opposite corner, a polygon moves its point. */
    static Shape moveVertex(Shape s, int vertex, float px, float py) {
        if (s.kind() == Kind.RECTANGLE || s.kind() == Kind.ELLIPSE) {
            float[] h = handles(s);
            int opposite = (vertex + 2) % 4;
            float ox = h[opposite * 2];
            float oy = h[opposite * 2 + 1];
            return s.withBounds(Math.min(ox, px), Math.min(oy, py), Math.abs(px - ox), Math.abs(py - oy));
        }
        float[] abs = handles(s);
        abs[vertex * 2] = px;
        abs[vertex * 2 + 1] = py;
        float[] rel = new float[abs.length];
        for (int i = 0; i < abs.length; i += 2) {
            rel[i] = abs[i] - abs[0];
            rel[i + 1] = abs[i + 1] - abs[1];
        }
        return s.withPosition(abs[0], abs[1]).withPoints(rel);
    }

    /** The mouse button was released: finishes a rectangle, ellipse, move or handle drag. */
    void release() {
        Drag was = drag;
        drag = Drag.NONE;
        if (was == Drag.CREATE) {
            float[] b = box(dragStart, dragNow);
            if (b[2] <= 0f || b[3] <= 0f) {
                status = "Drag to draw a " + (mode == Mode.ELLIPSE ? "ellipse" : "rectangle") + "; not saved.";
                return;
            }
            Shape s = mode == Mode.ELLIPSE ? Shape.ellipse(b[0], b[1], b[2], b[3], newUses)
                    : Shape.rectangle(b[0], b[1], b[2], b[3], newUses);
            List<Shape> next = new ArrayList<>(shapes);
            next.add(s);
            if (commit(next, "Add " + kindName(s) + " to tile " + tile)) {
                selected = shapes.size() - 1;
            }
        } else if (was == Drag.MOVE || was == Drag.VERTEX) {
            Shape now = shapes.get(selected);
            if (now.equals(dragOrigin)) {
                return;
            }
            String problem = TileShapeDocument.problem(now);
            if (problem != null) {
                shapes.set(selected, dragOrigin);
                status = problem + "; not saved.";
                return;
            }
            List<Shape> next = new ArrayList<>(shapes);
            shapes.set(selected, dragOrigin);
            commit(next, (was == Drag.MOVE ? "Move " : "Reshape ") + kindName(now) + " on tile " + tile);
        }
    }

    /** Closes the polygon in progress (Enter or double-click); under 3 points it is dropped and the status says why. */
    void closePolygon() {
        if (polygon.isEmpty()) {
            return;
        }
        if (polygon.size() < 3) {
            status = "A polygon needs at least 3 points; not saved.";
            polygon.clear();
            return;
        }
        float[] abs = new float[polygon.size() * 2];
        for (int i = 0; i < polygon.size(); i++) {
            abs[i * 2] = polygon.get(i)[0];
            abs[i * 2 + 1] = polygon.get(i)[1];
        }
        polygon.clear();
        List<Shape> next = new ArrayList<>(shapes);
        next.add(Shape.polygon(abs, newUses));
        if (commit(next, "Add polygon to tile " + tile)) {
            selected = shapes.size() - 1;
        }
    }

    /** Escape: drops a polygon in progress, else the selection. */
    void cancel() {
        if (!polygon.isEmpty()) {
            polygon.clear();
        } else {
            selected = -1;
        }
    }

    void deleteSelected() {
        refresh();
        if (selected < 0) {
            return;
        }
        List<Shape> next = new ArrayList<>(shapes);
        Shape gone = next.remove(selected);
        if (commit(next, "Delete " + kindName(gone) + " from tile " + tile)) {
            selected = -1;
        }
    }

    /** Adds a rectangle covering the whole tile, with the uses for new shapes. */
    void fullTile() {
        refresh();
        if (tileset == null) {
            return;
        }
        List<Shape> next = new ArrayList<>(shapes);
        next.add(Shape.rectangle(0f, 0f, tileset.tileWidth(), tileset.tileHeight(), newUses));
        if (commit(next, "Full tile shape on tile " + tile)) {
            selected = shapes.size() - 1;
        }
    }

    void copy() {
        refresh();
        List<Shape> out = new ArrayList<>();
        for (Shape s : shapes) {
            if (s.editable()) {
                out.add(s.withId(0));
            }
        }
        clipboard = List.copyOf(out);
        status = out.size() + " shape" + (out.size() == 1 ? "" : "s") + " copied.";
    }

    boolean canPaste() {
        return !clipboard.isEmpty();
    }

    void paste() {
        refresh();
        if (clipboard.isEmpty() || tileset == null) {
            return;
        }
        List<Shape> next = new ArrayList<>(shapes);
        next.addAll(clipboard);
        commit(next, "Paste shapes on tile " + tile);
    }

    /** Sets the uses of the selected shape, or of new shapes when none is selected. At least one use stays. */
    void uses(Set<Use> uses) {
        if (uses.isEmpty()) {
            status = "A shape needs at least one use.";
            return;
        }
        refresh();
        if (selected < 0) {
            newUses.clear();
            newUses.addAll(uses);
            return;
        }
        List<Shape> next = new ArrayList<>(shapes);
        next.set(selected, next.get(selected).withUses(uses));
        commit(next, "Shape uses on tile " + tile);
    }

    /** Sets one-way, occluder layers (-1: not set) and occluder mode (null: not set) of the selected shape. */
    void options(boolean oneWay, int occluderLayers, String occluderMode) {
        refresh();
        if (selected < 0) {
            return;
        }
        List<Shape> next = new ArrayList<>(shapes);
        Shape s = next.get(selected);
        Shape changed = s.withOptions(oneWay, occluderLayers, occluderMode);
        if (changed.equals(s)) {
            return;
        }
        next.set(selected, changed);
        commit(next, "Shape options on tile " + tile);
    }

    private boolean commit(List<Shape> next, String label) {
        if (session.readOnly()) {
            status = "The map is read-only.";
            return false;
        }
        for (Shape s : next) {
            String problem = TileShapeDocument.problem(s);
            if (problem != null) {
                status = problem + "; not saved.";
                return false;
            }
        }
        session.record(TileShapeDocument.write(session.document(), tileset, tile, next, label));
        loadedVersion = -1;
        refresh();
        return true;
    }

    private static String kindName(Shape s) {
        return s.kind().name().toLowerCase(Locale.ROOT);
    }

    static int colorOf(Set<Use> uses) {
        if (uses.contains(Use.COLLISION)) {
            return COLOR_COLLISION;
        } else if (uses.contains(Use.OCCLUDER)) {
            return COLOR_OCCLUDER;
        } else if (uses.contains(Use.NAV)) {
            return COLOR_NAV;
        }
        return COLOR_IGNORED;
    }

    static String describe(Shape s) {
        if (s.kind() == Kind.OTHER) {
            return "object " + s.id() + " (not a shape; kept)";
        }
        StringBuilder sb = new StringBuilder(kindName(s));
        if (s.uses().isEmpty()) {
            sb.append(" (ignored: unknown class)");
        } else {
            List<String> names = new ArrayList<>();
            for (Use u : s.uses()) {
                names.add(u.id());
            }
            sb.append(' ').append(String.join(", ", names));
        }
        if (s.oneWay()) {
            sb.append(", one-way");
        }
        if (s.rotation() != 0f) {
            sb.append(", turned ").append(TileShapeDocument.number(s.rotation())).append('°');
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ keys

    /** Tool keys while the panel has focus and no text field is active. */
    void handleKeys() {
        ImGuiIO io = ImGui.getIO();
        if (io.getKeyCtrl()) {
            if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.C)) {
                copy();
            }
            if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.V)) {
                paste();
            }
            return;
        }
        for (Mode m : Mode.values()) {
            if (ImGui.isKeyPressed(m.imguiKey, false)) {
                mode(m);
            }
        }
        if (ImGui.isKeyPressed(ImGuiKey.Delete, false)) {
            deleteSelected();
        }
        if (ImGui.isKeyPressed(ImGuiKey.Enter, false) || ImGui.isKeyPressed(ImGuiKey.KeypadEnter, false)) {
            closePolygon();
        }
        if (ImGui.isKeyPressed(ImGuiKey.Escape, false)) {
            cancel();
        }
    }

    // ------------------------------------------------------------------ view

    /** Draws the tool for the open tile; {@code image} is the tile's picture (null when it has none). */
    void draw(TextureRegion image, boolean readOnly) {
        if (tileset == null || tile < 0) {
            ImGui.textDisabled("Click a tile to edit its collision, occluder and nav shapes.");
            return;
        }
        refresh();
        ImGui.text("Tile " + tile + " shapes" + (tileset.file() != null ? " in " + tileset.file().getFileName()
                : " (embedded tileset)"));
        ImGui.beginDisabled(readOnly);
        for (Mode m : Mode.values()) {
            boolean current = mode == m;
            if (current) {
                ImGui.pushStyleColor(imgui.flag.ImGuiCol.Button, 0.94f, 0.48f, 0.23f, 0.85f);
            }
            if (ImGui.smallButton(m.label + "##shapeMode")) {
                mode(m);
            }
            if (current) {
                ImGui.popStyleColor();
            }
            ImGui.setItemTooltip(m.label + " (" + m.key + ")" + (m == Mode.POLYGON
                    ? ": click to add points, Enter or double-click to close" : ""));
            ImGui.sameLine();
        }
        ImGui.newLine();
        ImGui.setNextItemWidth(100f);
        if (ImGui.beginCombo("Snap##shapeSnap", snap.label)) {
            for (Snap s : Snap.values()) {
                if (ImGui.selectable(s.label, s == snap)) {
                    snap = s;
                }
            }
            ImGui.endCombo();
        }
        drawView(image, readOnly);
        drawUses();
        drawOptions();
        if (ImGui.smallButton("Full tile")) {
            fullTile();
        }
        ImGui.setItemTooltip("Add a rectangle over the whole tile");
        ImGui.sameLine();
        ImGui.beginDisabled(selected < 0);
        if (ImGui.smallButton("Delete##shape")) {
            deleteSelected();
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        if (ImGui.smallButton("Copy shapes")) {
            copy();
        }
        ImGui.sameLine();
        ImGui.beginDisabled(!canPaste());
        if (ImGui.smallButton("Paste shapes")) {
            paste();
        }
        ImGui.endDisabled();
        ImGui.endDisabled();
        for (int i = 0; i < shapes.size(); i++) {
            Shape s = shapes.get(i);
            if (ImGui.selectable((i + 1) + ". " + describe(s) + "##shape" + i, i == selected)) {
                select(i);
            }
        }
        if (shapes.isEmpty()) {
            ImGui.textDisabled("No shapes. Draw one, or press Full tile.");
        }
        if (status != null) {
            Theme.error(status);
        }
    }

    private void drawView(TextureRegion image, boolean readOnly) {
        float tw = tileset.tileWidth();
        float th = tileset.tileHeight();
        float avail = Math.min(ImGui.getContentRegionAvailX() - 16f, 512f);
        float zoom = Math.max(2f, (float) Math.floor(avail / Math.max(tw, th)));
        float pad = 6f;
        float ox = ImGui.getCursorScreenPosX() + pad;
        float oy = ImGui.getCursorScreenPosY() + pad;
        ImGui.invisibleButton("##shapeView", tw * zoom + pad * 2f, th * zoom + pad * 2f);
        boolean hovered = ImGui.isItemHovered();
        ImDrawList draw = ImGui.getWindowDrawList();
        draw.addRectFilled(ox - pad, oy - pad, ox + tw * zoom + pad, oy + th * zoom + pad, COLOR_BACK);
        if (image != null && image.getTexture() != null) {
            draw.addImage(image.getTexture().getTextureObjectHandle(), ox, oy, ox + tw * zoom, oy + th * zoom,
                    image.getU(), image.getV(), image.getU2(), image.getV2());
        }
        if (snap != Snap.PIXEL || zoom >= 8f) {
            float sx = snap == Snap.PIXEL ? 1f : tw / snap.divisions;
            float sy = snap == Snap.PIXEL ? 1f : th / snap.divisions;
            for (float x = sx; x < tw; x += sx) {
                draw.addLine(ox + x * zoom, oy, ox + x * zoom, oy + th * zoom, COLOR_SNAP);
            }
            for (float y = sy; y < th; y += sy) {
                draw.addLine(ox, oy + y * zoom, ox + tw * zoom, oy + y * zoom, COLOR_SNAP);
            }
        }
        draw.addRect(ox, oy, ox + tw * zoom, oy + th * zoom, COLOR_EDGE);
        for (int i = 0; i < shapes.size(); i++) {
            Shape s = shapes.get(i);
            if (s.kind() == Kind.OTHER) {
                continue;
            }
            drawOutline(draw, TileShapeOverlay.outline(s), s.kind() != Kind.POLYLINE, ox, oy, zoom,
                    colorOf(s.uses()), i == selected ? 2.5f : 1.5f);
            if (i == selected) {
                float[] h = handles(s);
                for (int k = 0; k + 1 < h.length; k += 2) {
                    float hx = ox + h[k] * zoom;
                    float hy = oy + h[k + 1] * zoom;
                    draw.addRectFilled(hx - 3f, hy - 3f, hx + 3f, hy + 3f, COLOR_HANDLE);
                }
            }
        }
        float[] box = createDraft();
        if (box != null) {
            Shape preview = mode == Mode.ELLIPSE ? Shape.ellipse(box[0], box[1], box[2], box[3], newUses)
                    : Shape.rectangle(box[0], box[1], box[2], box[3], newUses);
            drawOutline(draw, TileShapeOverlay.outline(preview), true, ox, oy, zoom, COLOR_DRAFT, 1.5f);
        }
        ImGuiIO io = ImGui.getIO();
        float px = (io.getMousePosX() - ox) / zoom;
        float py = (io.getMousePosY() - oy) / zoom;
        for (int i = 0; i < polygon.size(); i++) {
            float[] a = polygon.get(i);
            float[] b = i + 1 < polygon.size() ? polygon.get(i + 1) : hovered ? snapPoint(px, py) : null;
            draw.addRectFilled(ox + a[0] * zoom - 2f, oy + a[1] * zoom - 2f, ox + a[0] * zoom + 2f,
                    oy + a[1] * zoom + 2f, COLOR_DRAFT);
            if (b != null) {
                draw.addLine(ox + a[0] * zoom, oy + a[1] * zoom, ox + b[0] * zoom, oy + b[1] * zoom, COLOR_DRAFT, 1.5f);
            }
        }
        if (readOnly) {
            return;
        }
        float radius = 5f / zoom;
        if (hovered && ImGui.isMouseDoubleClicked(0) && mode == Mode.POLYGON) {
            closePolygon();
        } else if (hovered && ImGui.isMouseClicked(0)) {
            press(px, py, radius);
        }
        if (drag != Drag.NONE) {
            if (ImGui.isMouseDown(0)) {
                dragTo(px, py);
            } else {
                release();
            }
        }
        if (hovered) {
            float[] p = snapPoint(px, py);
            ImGui.setItemTooltip(TileShapeDocument.number(p[0]) + ", " + TileShapeDocument.number(p[1]));
        }
    }

    private static void drawOutline(ImDrawList draw, float[] pts, boolean closed, float ox, float oy, float zoom,
            int color, float thickness) {
        int n = pts.length / 2;
        for (int i = 0; i < n; i++) {
            if (!closed && i == n - 1) {
                break;
            }
            int j = (i + 1) % n;
            draw.addLine(ox + pts[i * 2] * zoom, oy + pts[i * 2 + 1] * zoom, ox + pts[j * 2] * zoom,
                    oy + pts[j * 2 + 1] * zoom, color, thickness);
        }
    }

    private void drawUses() {
        Set<Use> current = uses();
        ImGui.text(selected >= 0 ? "Use:" : "New shapes use:");
        for (Use u : Use.values()) {
            ImGui.sameLine();
            boolean on = current.contains(u);
            String label = u.id().substring(0, 1).toUpperCase(Locale.ROOT) + u.id().substring(1);
            if (ImGui.checkbox(label + "##use", on)) {
                Set<Use> next = EnumSet.noneOf(Use.class);
                next.addAll(current);
                if (on) {
                    next.remove(u);
                } else {
                    next.add(u);
                }
                uses(next);
            }
        }
    }

    private void drawOptions() {
        if (selected < 0) {
            return;
        }
        Shape s = shapes.get(selected);
        if (s.kind() == Kind.OTHER) {
            return;
        }
        boolean oneWay = s.oneWay();
        if (ImGui.checkbox("One-way##shape", oneWay)) {
            options(!oneWay, s.occluderLayers(), s.occluderMode());
        }
        ImGui.setItemTooltip("Collision only: bodies pass through from below (oneWay)");
        ImGui.sameLine();
        boolean hasLayers = s.occluderLayers() >= 0;
        if (ImGui.checkbox("Occluder layers##shape", hasLayers)) {
            options(s.oneWay(), hasLayers ? -1 : 1, s.occluderMode());
        }
        if (hasLayers) {
            ImGui.sameLine();
            ImGui.setNextItemWidth(70f);
            if (!layersActive) {
                layersInput.set(s.occluderLayers());
            }
            ImGui.inputInt("##occluderLayers", layersInput, 0, 0);
            layersActive = ImGui.isItemActive();
            if (ImGui.isItemDeactivatedAfterEdit()) {
                options(s.oneWay(), Math.max(0, layersInput.get()), s.occluderMode());
            }
        }
        ImGui.setNextItemWidth(110f);
        String mode = s.occluderMode() == null ? OCCLUDER_MODES[0] : s.occluderMode();
        if (ImGui.beginCombo("Occluder mode##shape", mode)) {
            for (int i = 0; i < OCCLUDER_MODES.length; i++) {
                String m = i == 0 ? null : OCCLUDER_MODES[i];
                if (ImGui.selectable(OCCLUDER_MODES[i], java.util.Objects.equals(m, s.occluderMode()))) {
                    options(s.oneWay(), s.occluderLayers(), m);
                }
            }
            ImGui.endCombo();
        }
    }
}
