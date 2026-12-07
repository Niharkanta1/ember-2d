package dev.ember2d.editor.autotile;

import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.utils.Disposable;
import dev.ember2d.editor.autotile.AutotileTableDocument.WeightedTile;
import dev.ember2d.kit.procgen.paint.TerrainPainter;
import imgui.ImDrawList;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.flag.ImGuiButtonFlags;
import imgui.flag.ImGuiFocusedFlags;
import imgui.flag.ImGuiKey;
import imgui.flag.ImGuiTreeNodeFlags;
import imgui.type.ImFloat;
import imgui.type.ImString;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * An Autotile tab (F-057) for one F-040 bitmask table: the tileset its ids refer to, layout, terrain and
 * {@code fill}; every mask as a 3×3 neighbour picture beside its tiles (red missing, amber covered by {@code fill} or
 * with a warning, green assigned); tiles assigned by clicking the tileset ({@code Shift}+click adds a variant);
 * weights edited inline; and a test pad painted by the runtime's {@link TerrainPainter}. Owns the tileset texture.
 */
public final class AutotilePanel implements Disposable {

    /** What the tab asks of the editor. */
    public interface Host {
        /** The game's assets folder (for the tileset list). */
        Path assetsDir();

        /** The tileset remembered for the table, else one of the same name, else null. */
        Path tileset(Path table);

        /** The user picked the table's tileset; the editor remembers it in the workspace file. */
        void tilesetChosen(Path table, Path tileset);
    }

    private static final float ITEM_W = 158f;
    private static final float ITEM_H = 42f;
    private static final float THUMB = 32f;
    private static final float PAD_CELL = 22f;
    private static final int COLOR_RED = color(0.95f, 0.30f, 0.27f, 0.35f);
    private static final int COLOR_AMBER = color(0.95f, 0.70f, 0.20f, 0.35f);
    private static final int COLOR_GREEN = color(0.35f, 0.80f, 0.45f, 0.30f);
    private static final int COLOR_SELECTED = color(0.94f, 0.48f, 0.23f, 1f);
    private static final int COLOR_SAME = color(0.85f, 0.85f, 0.85f, 1f);
    private static final int COLOR_OTHER = color(0.20f, 0.20f, 0.22f, 1f);
    private static final int COLOR_CENTRE = color(0.94f, 0.48f, 0.23f, 1f);
    private static final int COLOR_TEXT = color(1f, 1f, 1f, 0.9f);
    private static final int COLOR_PAD_EMPTY = color(0.12f, 0.12f, 0.14f, 1f);
    private static final int COLOR_PAD_ON = color(0.55f, 0.55f, 0.60f, 1f);
    private static final int COLOR_GRID = color(1f, 1f, 1f, 0.08f);
    private static final int COLOR_FADED = color(1f, 1f, 1f, 0.45f);

    private final Path file;
    /** Set for built-in demos: everything can be edited, nothing is saved. */
    private final String demoReason;
    private final String loadError;
    private final TableHistory history;
    private final TestPad pad = new TestPad();
    private final ImString terrainInput = new ImString(64);
    private TilesetImage tileset;
    private String tilesetProblem;
    private boolean tilesetResolved;
    private List<Path> tsxFiles = List.of();
    /** The TSX named like the table, looked up once per tileset choice (for the mismatch warning). */
    private Path suggestedFor;
    private Path suggestedTileset;
    private int selectedMask = -1;
    private boolean pickFill;
    private float zoom = 2f;
    private boolean focused;
    private String problem;
    private boolean refusePopupRequested;
    private AutotileTableDocument terrainFor;
    // test pad cache
    private AutotileTableDocument paintedDoc;
    private int paintedPad = -1;
    private TerrainPainter painter;
    private int[] padTiles;
    private Boolean padValue;

    private AutotilePanel(Path file, AutotileTableDocument doc, String demoReason, String loadError) {
        this.file = file;
        this.demoReason = demoReason;
        this.loadError = loadError;
        this.history = doc == null ? null : new TableHistory(doc);
    }

    /**
     * Opens a table. {@code demoReason} (a built-in demo) lets it be edited but never saved; a file that is not valid
     * JSON, or not an object, opens read-only with the error.
     */
    public static AutotilePanel open(Path file, String demoReason) {
        Path normalized = file.toAbsolutePath().normalize();
        try {
            return new AutotilePanel(normalized, AutotileTableDocument.load(normalized), demoReason, null);
        } catch (IOException | RuntimeException e) {
            return new AutotilePanel(normalized, null, demoReason, e.getMessage());
        }
    }

    public Path file() {
        return file;
    }

    /** Whether the table has edits that can be saved (never for a built-in demo, whose edits are not saved). */
    public boolean dirty() {
        return demoReason == null && edited();
    }

    /** Whether the table differs from the file, saved or not (a built-in demo's edits count too). */
    public boolean edited() {
        return history != null && history.dirty();
    }

    /** Why saving is refused (a built-in demo), or null. Editing still works. */
    public String saveBlockedReason() {
        return demoReason;
    }

    public boolean readOnly() {
        return loadError != null;
    }

    /** Whether the tab's window had the keyboard focus last frame (shortcuts go to this table). */
    public boolean focused() {
        return focused;
    }

    private AutotileTableDocument doc() {
        return history.current();
    }

    public boolean canUndo() {
        return !readOnly() && history.canUndo();
    }

    public boolean canRedo() {
        return !readOnly() && history.canRedo();
    }

    public String undoLabel() {
        return history == null ? null : history.undoLabel();
    }

    public String redoLabel() {
        return history == null ? null : history.redoLabel();
    }

    public void undo() {
        if (canUndo()) {
            history.undo();
        }
    }

    public void redo() {
        if (canRedo()) {
            history.redo();
        }
    }

    /** Problems for the Problems panel. */
    public List<String> problems() {
        List<String> out = new ArrayList<>();
        String name = file.getFileName().toString();
        if (loadError != null) {
            out.add("Autotile table " + name + ": " + loadError);
            return out;
        }
        if (problem != null) {
            out.add("Autotile table " + name + ": " + problem);
        }
        List<String> parser = doc().problems();
        if (!parser.isEmpty()) {
            out.add("Autotile table " + name + ": the game will refuse this table: " + String.join("; ", parser));
        }
        return out;
    }

    /** Saves the table; returns null on success, otherwise the problem. */
    public String save() {
        if (readOnly()) {
            return "The table is read-only";
        }
        if (demoReason != null) {
            return demoReason;
        }
        try {
            doc().save(file);
            history.markSaved();
            problem = null;
            return null;
        } catch (IOException | RuntimeException e) {
            problem = "not saved: " + e.getMessage();
            return problem;
        }
    }

    /** Saves, after a warning when the runtime would refuse the table (Ctrl+S, the Save button). */
    public void requestSave() {
        if (readOnly() || !dirty()) {
            return;
        }
        if (doc().problems().isEmpty()) {
            save();
        } else {
            refusePopupRequested = true;
        }
    }

    private void record(AutotileTableDocument after, String label, String mergeKey) {
        if (!readOnly()) {
            history.record(after, label, mergeKey);
        }
    }

    // ================================================================== drawing

    /** Draws the tab's contents into the current ImGui window. */
    public void draw(Host host) {
        focused = ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows);
        if (loadError != null) {
            ImGui.textColored(1f, 0.45f, 0.4f, 1f, "Cannot edit " + file.getFileName() + ": " + loadError);
            ImGui.textWrapped("Fix the file in a text editor and open it again.");
            return;
        }
        if (!tilesetResolved) {
            tilesetResolved = true;
            Path p = host.tileset(file);
            if (p != null) {
                loadTileset(p);
            }
        }
        drawToolbar();
        drawRefusePopup();
        drawHeader(host);
        drawStatus();
        float half = Math.max(320f, ImGui.getContentRegionAvailX() * 0.5f);
        if (ImGui.beginChild("##masks", half, 0f, true)) {
            drawMasks();
            drawSelectedMask();
        }
        ImGui.endChild();
        ImGui.sameLine();
        if (ImGui.beginChild("##tilesAndPad", 0f, 0f, false)) {
            if (ImGui.collapsingHeader("Tileset", ImGuiTreeNodeFlags.DefaultOpen)) {
                drawTileset();
            }
            if (ImGui.collapsingHeader("Test pad", ImGuiTreeNodeFlags.DefaultOpen)) {
                drawPad();
            }
        }
        ImGui.endChild();
        if (focused && !ImGui.getIO().getWantTextInput()) {
            if (ImGui.isKeyPressed(ImGuiKey.Delete, false) && selectedMask >= 0) {
                record(doc().withTiles(selectedMask, List.of()), "Clear mask " + selectedMask, null);
            }
            if (ImGui.isKeyPressed(ImGuiKey.Escape, false)) {
                pickFill = false;
            }
        }
    }

    private void drawToolbar() {
        ImGui.beginDisabled(!dirty());
        if (ImGui.smallButton("Save")) {
            requestSave();
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        ImGui.textDisabled(file.getFileName().toString());
        if (demoReason != null) {
            ImGui.textColored(0.95f, 0.76f, 0.31f, 1f, demoReason);
        }
        if (problem != null) {
            ImGui.textColored(1f, 0.45f, 0.4f, 1f, problem);
        }
    }

    private void drawRefusePopup() {
        String title = "The game will refuse this table##" + file;
        if (refusePopupRequested) {
            ImGui.openPopup(title);
            refusePopupRequested = false;
        }
        if (ImGui.beginPopupModal(title)) {
            ImGui.text("The game will refuse this table:");
            for (String p : doc().problems()) {
                ImGui.bulletText(p);
            }
            if (ImGui.button("Save anyway")) {
                save();
                ImGui.closeCurrentPopup();
            }
            ImGui.sameLine();
            if (ImGui.button("Cancel")) {
                ImGui.closeCurrentPopup();
            }
            ImGui.endPopup();
        }
    }

    private void loadTileset(Path tsx) {
        if (tileset != null) {
            tileset.dispose();
            tileset = null;
        }
        try {
            tileset = TilesetImage.read(tsx);
            tilesetProblem = null;
        } catch (IOException | RuntimeException e) {
            tilesetProblem = "Cannot read " + tsx.getFileName() + ": " + e.getMessage();
        }
    }

    /** A red line when the table's ids do not fit the tileset, with a button for the TSX named like the table. */
    private void drawTilesetMismatch(Host host, AutotileTableDocument d) {
        if (tileset == null) {
            return;
        }
        if (!tileset.file.equals(suggestedFor)) {
            suggestedFor = tileset.file;
            suggestedTileset = AutotileFiles.guessTileset(file, AutotileFiles.tilesets(host.assetsDir()));
        }
        String mismatch = AutotileFiles.tilesetMismatch(d.allTiles(), tileCount(), tileset.file, suggestedTileset);
        if (mismatch == null) {
            return;
        }
        ImGui.textColored(1f, 0.45f, 0.4f, 1f, mismatch);
        if (suggestedTileset != null && !suggestedTileset.equals(tileset.file)) {
            ImGui.sameLine();
            if (ImGui.smallButton("Use " + suggestedTileset.getFileName())) {
                Path pick = suggestedTileset;
                loadTileset(pick);
                host.tilesetChosen(file, pick);
            }
        }
    }

    private void drawHeader(Host host) {
        AutotileTableDocument d = doc();
        ImGui.setNextItemWidth(260f);
        String preview = tileset == null ? "(pick the tileset)" : AutotileFiles.relative(host.assetsDir(),
                tileset.file);
        if (ImGui.beginCombo("Tileset##autotile", preview)) {
            if (ImGui.isWindowAppearing()) {
                tsxFiles = AutotileFiles.tilesets(host.assetsDir());
            }
            for (Path p : tsxFiles) {
                if (ImGui.selectable(AutotileFiles.relative(host.assetsDir(), p), tileset != null
                        && tileset.file.equals(p))) {
                    loadTileset(p);
                    host.tilesetChosen(file, p);
                }
            }
            if (tsxFiles.isEmpty()) {
                ImGui.textDisabled("The game has no TSX tilesets.");
            }
            ImGui.endCombo();
        }
        ImGui.setItemTooltip("The tileset the table's ids refer to (remembered by the editor, not in the file)");
        if (tilesetProblem != null) {
            ImGui.sameLine();
            ImGui.textColored(1f, 0.45f, 0.4f, 1f, tilesetProblem);
        }
        drawTilesetMismatch(host, d);
        ImGui.beginDisabled(readOnly());
        ImGui.setNextItemWidth(110f);
        if (ImGui.beginCombo("Layout##autotile", d.layout().isEmpty() ? "(none)" : d.layout())) {
            for (String layout : new String[] {Masks.WANG16, Masks.BLOB47}) {
                if (ImGui.selectable(layout, layout.equals(d.layout()))) {
                    record(d.withLayout(layout), "Layout " + layout, null);
                    selectedMask = -1;
                }
            }
            ImGui.endCombo();
        }
        ImGui.setItemTooltip("wang16: 4 edges, 16 masks. blob47: edges and corners, 47 masks. Masks the new layout"
                + " does not have are dropped.");
        ImGui.sameLine();
        if (terrainFor != d && !ImGui.isAnyItemActive()) {
            terrainInput.set(d.terrain());
            terrainFor = d;
        }
        ImGui.setNextItemWidth(140f);
        ImGui.inputText("Terrain##autotile", terrainInput);
        if (ImGui.isItemDeactivatedAfterEdit() && !terrainInput.get().isBlank()) {
            record(d.withTerrain(terrainInput.get().strip()), "Terrain", null);
        }
        ImGui.sameLine();
        ImGui.text("Fill:");
        ImGui.sameLine();
        Integer fill = d.fill();
        if (fill != null) {
            thumbnail(fill, 20f, -1);
            ImGui.sameLine();
            ImGui.text(Integer.toString(fill));
            ImGui.sameLine();
        }
        if (pickFill) {
            ImGui.pushStyleColor(imgui.flag.ImGuiCol.Button, 0.94f, 0.48f, 0.23f, 0.85f);
        }
        if (ImGui.smallButton(pickFill ? "Click a tile..." : "Pick fill")) {
            pickFill = !pickFill;
        }
        if (pickFill) {
            ImGui.popStyleColor();
        }
        ImGui.setItemTooltip("The tile used for masks without tiles; with a fill the game accepts missing masks");
        ImGui.sameLine();
        ImGui.beginDisabled(fill == null);
        if (ImGui.smallButton("No fill")) {
            record(d.withFill(null), "No fill", null);
        }
        ImGui.endDisabled();
        ImGui.endDisabled();
    }

    private int tileCount() {
        return tileset == null || tileset.tileCount <= 0 ? -1 : tileset.tileCount;
    }

    private void drawStatus() {
        AutotileTableDocument d = doc();
        int missing = d.missingMasks().size();
        if (missing == 0) {
            ImGui.textColored(0.45f, 0.85f, 0.5f, 1f, "Missing 0");
        } else if (d.fill() != null) {
            ImGui.textColored(0.95f, 0.76f, 0.31f, 1f, "Missing " + missing + " (the fill tile is used)");
        } else {
            ImGui.textColored(1f, 0.45f, 0.4f, 1f, "Missing " + missing);
        }
        List<String> parser = d.problems();
        if (!parser.isEmpty()) {
            ImGui.textColored(1f, 0.45f, 0.4f, 1f, "The game will refuse this table:");
            for (String p : parser) {
                ImGui.bulletText(p);
            }
        }
        for (String w : d.warnings(tileCount())) {
            if (!w.startsWith("mask ")) {
                ImGui.textColored(0.95f, 0.76f, 0.31f, 1f, w);
            }
        }
    }

    // ------------------------------------------------------------------ masks

    private void drawMasks() {
        AutotileTableDocument d = doc();
        int[] masks = Masks.of(d.layout());
        if (masks.length == 0) {
            ImGui.textDisabled("Pick a layout to see its masks.");
            return;
        }
        int perRow = Math.max(1, (int) ((ImGui.getContentRegionAvailX() + 6f) / (ITEM_W + 6f)));
        ImDrawList draw = ImGui.getWindowDrawList();
        for (int i = 0; i < masks.length; i++) {
            int mask = masks[i];
            float x = ImGui.getCursorScreenPosX();
            float y = ImGui.getCursorScreenPosY();
            ImGui.pushID(mask);
            if (ImGui.invisibleButton("##mask", ITEM_W, ITEM_H)) {
                selectedMask = mask;
            }
            List<WeightedTile> tiles = d.tiles(mask);
            boolean warned = !d.maskWarnings(mask, tileCount()).isEmpty();
            int bg = tiles.isEmpty() ? (d.fill() == null ? COLOR_RED : COLOR_AMBER) : warned ? COLOR_AMBER
                    : COLOR_GREEN;
            draw.addRectFilled(x, y, x + ITEM_W, y + ITEM_H, bg, 3f);
            if (mask == selectedMask) {
                draw.addRect(x, y, x + ITEM_W, y + ITEM_H, COLOR_SELECTED, 3f, 0, 2f);
            }
            boolean[][] pic = Masks.picture(d.layout(), mask);
            float sq = 10f;
            float px = x + 5f;
            float py = y + (ITEM_H - 3 * sq) / 2f;
            for (int r = 0; r < 3; r++) {
                for (int c = 0; c < 3; c++) {
                    int col = r == 1 && c == 1 ? COLOR_CENTRE : pic[r][c] ? COLOR_SAME : COLOR_OTHER;
                    draw.addRectFilled(px + c * sq, py + r * sq, px + (c + 1) * sq - 1f, py + (r + 1) * sq - 1f, col);
                }
            }
            draw.addText(x + 40f, y + 3f, COLOR_TEXT, Integer.toString(mask));
            float tx = x + 64f;
            int shown = 0;
            for (WeightedTile t : tiles) {
                if (shown == 3) {
                    draw.addText(tx, y + 14f, COLOR_TEXT, "+" + (tiles.size() - 3));
                    break;
                }
                drawTile(draw, t.tile(), tx, y + 5f, THUMB, -1);
                tx += THUMB + 2f;
                shown++;
            }
            if (tiles.isEmpty() && d.fill() != null) {
                drawTile(draw, d.fill(), tx, y + 5f, THUMB, COLOR_FADED);
            }
            if (ImGui.isItemHovered()) {
                ImGui.setTooltip(tooltip(d, mask, tiles));
            }
            ImGui.popID();
            if ((i + 1) % perRow != 0 && i + 1 < masks.length) {
                ImGui.sameLine(0f, 6f);
            }
        }
    }

    private String tooltip(AutotileTableDocument d, int mask, List<WeightedTile> tiles) {
        StringBuilder sb = new StringBuilder("Mask ").append(mask).append(": ");
        sb.append(tiles.isEmpty() ? (d.fill() == null ? "missing" : "missing, the fill tile is used")
                : tiles.size() + " tile(s)");
        for (String w : d.maskWarnings(mask, tileCount())) {
            sb.append('\n').append(w);
        }
        return sb.toString();
    }

    private void drawSelectedMask() {
        AutotileTableDocument d = doc();
        ImGui.separator();
        if (selectedMask < 0) {
            ImGui.textDisabled("Click a mask, then a tile in the tileset (Shift+click adds a variant).");
            return;
        }
        ImGui.text("Mask " + selectedMask);
        List<WeightedTile> tiles = d.tiles(selectedMask);
        if (tiles.isEmpty()) {
            ImGui.textDisabled("No tiles. Click a tile in the tileset.");
        }
        ImGui.beginDisabled(readOnly());
        for (int i = 0; i < tiles.size(); i++) {
            WeightedTile t = tiles.get(i);
            ImGui.pushID(i);
            thumbnail(t.tile(), 24f, -1);
            ImGui.sameLine();
            ImGui.text("tile " + t.tile());
            ImGui.sameLine();
            ImGui.setNextItemWidth(80f);
            ImFloat w = new ImFloat(t.weight());
            if (ImGui.inputFloat("weight", w, 0f, 0f, "%.2f")) {
                record(d.withWeight(selectedMask, i, w.get()), "Weight", "weight:" + selectedMask + ":" + i);
            }
            if (ImGui.isItemDeactivated()) {
                history.closeStep();
            }
            ImGui.sameLine();
            if (ImGui.smallButton("Remove")) {
                record(d.withoutVariant(selectedMask, i), "Remove variant", null);
            }
            ImGui.popID();
        }
        if (!tiles.isEmpty() && ImGui.smallButton("Clear mask (Delete)")) {
            record(d.withTiles(selectedMask, List.of()), "Clear mask " + selectedMask, null);
        }
        ImGui.endDisabled();
        for (String w : d.maskWarnings(selectedMask, tileCount())) {
            ImGui.textColored(0.95f, 0.76f, 0.31f, 1f, w);
        }
    }

    // ------------------------------------------------------------------ tileset

    private void drawTileset() {
        if (tileset == null) {
            ImGui.textDisabled("Pick the tileset the table's ids refer to.");
            return;
        }
        Texture tex = tileset.texture();
        if (tex == null) {
            ImGui.textColored(1f, 0.45f, 0.4f, 1f, tileset.problem());
            return;
        }
        ImGui.setNextItemWidth(60f);
        ImFloat z = new ImFloat(zoom);
        if (ImGui.inputFloat("Zoom##tileset", z, 0f, 0f, "x%.1f")) {
            zoom = Math.max(0.5f, Math.min(8f, z.get()));
        }
        int columns = tileset.columns;
        int count = tileset.tileCount > 0 ? tileset.tileCount : columns;
        int rows = (count + columns - 1) / columns;
        float cw = tileset.tileWidth * zoom;
        float ch = tileset.tileHeight * zoom;
        if (ImGui.beginChild("##autotileTiles", 0f, Math.min(rows * ch, 300f) + 8f, false,
                imgui.flag.ImGuiWindowFlags.HorizontalScrollbar)) {
            float ox = ImGui.getCursorScreenPosX();
            float oy = ImGui.getCursorScreenPosY();
            ImGui.invisibleButton("##tilesArea", Math.max(1f, columns * cw), Math.max(1f, rows * ch));
            ImDrawList draw = ImGui.getWindowDrawList();
            List<Integer> used = new ArrayList<>();
            if (selectedMask >= 0) {
                for (WeightedTile t : doc().tiles(selectedMask)) {
                    used.add(t.tile());
                }
            }
            for (int local = 0; local < count; local++) {
                float x = ox + (local % columns) * cw;
                float y = oy + (local / columns) * ch;
                drawTile(draw, local, x, y, cw, -1);
                if (used.contains(local)) {
                    draw.addRect(x, y, x + cw, y + ch, COLOR_SELECTED, 0f, 0, 2f);
                }
            }
            if (ImGui.isItemHovered()) {
                ImGuiIO io = ImGui.getIO();
                int c = (int) Math.floor((io.getMousePosX() - ox) / cw);
                int r = (int) Math.floor((io.getMousePosY() - oy) / ch);
                int local = r * columns + c;
                if (c >= 0 && c < columns && local >= 0 && local < count) {
                    ImGui.setTooltip("tile " + local);
                    if (ImGui.isMouseClicked(0) && !readOnly()) {
                        clickTile(local, io.getKeyShift());
                    }
                }
            }
        }
        ImGui.endChild();
    }

    private void clickTile(int local, boolean shift) {
        AutotileTableDocument d = doc();
        if (pickFill) {
            record(d.withFill(local), "Fill " + local, null);
            pickFill = false;
        } else if (selectedMask >= 0) {
            if (shift) {
                record(d.withVariant(selectedMask, local), "Add variant", null);
            } else {
                record(d.withTiles(selectedMask, List.of(new WeightedTile(local, 1f))), "Assign mask " + selectedMask,
                        null);
            }
        }
    }

    // ------------------------------------------------------------------ test pad

    private void drawPad() {
        AutotileTableDocument d = doc();
        if (paintedDoc != d || paintedPad != pad.version()) {
            if (paintedDoc != d) {
                painter = d.painter();
            }
            padTiles = painter == null ? null : pad.paint(painter);
            paintedDoc = d;
            paintedPad = pad.version();
        }
        ImGui.textDisabled("Left drag: terrain on. Right drag: off. Painted by the game's TerrainPainter.");
        ImGui.sameLine();
        if (ImGui.smallButton("Clear##pad")) {
            pad.clear();
        }
        if (painter == null) {
            ImGui.textColored(1f, 0.45f, 0.4f, 1f, "The game will refuse this table:");
            for (String p : d.problems()) {
                ImGui.bulletText(p);
            }
        }
        float ox = ImGui.getCursorScreenPosX();
        float oy = ImGui.getCursorScreenPosY();
        ImGui.invisibleButton("##pad", TestPad.WIDTH * PAD_CELL, TestPad.HEIGHT * PAD_CELL,
                ImGuiButtonFlags.MouseButtonLeft | ImGuiButtonFlags.MouseButtonRight);
        ImDrawList draw = ImGui.getWindowDrawList();
        for (int y = 0; y < TestPad.HEIGHT; y++) {
            for (int x = 0; x < TestPad.WIDTH; x++) {
                float sx = ox + x * PAD_CELL;
                float sy = oy + y * PAD_CELL;
                boolean on = pad.on(x, y);
                draw.addRectFilled(sx, sy, sx + PAD_CELL, sy + PAD_CELL, on ? COLOR_PAD_ON : COLOR_PAD_EMPTY);
                int tile = padTiles == null ? -1 : padTiles[y * TestPad.WIDTH + x];
                if (on && tile >= 0) {
                    drawTile(draw, tile, sx, sy, PAD_CELL, -1);
                }
                draw.addRect(sx, sy, sx + PAD_CELL, sy + PAD_CELL, COLOR_GRID);
            }
        }
        if (ImGui.isItemActive()) {
            ImGuiIO io = ImGui.getIO();
            int cx = (int) Math.floor((io.getMousePosX() - ox) / PAD_CELL);
            int cy = (int) Math.floor((io.getMousePosY() - oy) / PAD_CELL);
            if (padValue == null) {
                padValue = ImGui.isMouseDown(0);
            }
            pad.set(cx, cy, padValue);
        } else {
            padValue = null;
        }
    }

    // ------------------------------------------------------------------ helpers

    private void drawTile(ImDrawList draw, int local, float x, float y, float size, int tint) {
        float[] uv = tileset == null ? null : tileset.uv(local);
        if (uv == null) {
            draw.addRect(x, y, x + size, y + size, COLOR_TEXT);
            draw.addText(x + 2f, y + 2f, COLOR_TEXT, Integer.toString(local));
            return;
        }
        int handle = tileset.texture().getTextureObjectHandle();
        if (tint == -1) {
            draw.addImage(handle, x, y, x + size, y + size, uv[0], uv[1], uv[2], uv[3]);
        } else {
            draw.addImage(handle, x, y, x + size, y + size, uv[0], uv[1], uv[2], uv[3], tint);
        }
    }

    private void thumbnail(int local, float size, int tint) {
        float x = ImGui.getCursorScreenPosX();
        float y = ImGui.getCursorScreenPosY();
        ImGui.dummy(size, size);
        drawTile(ImGui.getWindowDrawList(), local, x, y, size, tint);
    }

    static int color(float r, float g, float b, float a) {
        return (Math.round(a * 255f) << 24) | (Math.round(b * 255f) << 16) | (Math.round(g * 255f) << 8)
                | Math.round(r * 255f);
    }

    @Override
    public void dispose() {
        if (tileset != null) {
            tileset.dispose();
            tileset = null;
        }
    }
}
