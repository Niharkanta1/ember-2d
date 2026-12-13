package dev.ember2d.editor.map;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.maps.MapGroupLayer;
import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.tiled.TiledMapTile;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.Disposable;
import dev.ember2d.core.Log;
import dev.ember2d.core.Time;
import dev.ember2d.editor.project.PreviewResolution;
import dev.ember2d.editor.sceneview.ParallaxMatch;
import dev.ember2d.editor.sceneview.PreviewRenderer;
import dev.ember2d.editor.sceneview.SceneViewCamera;
import dev.ember2d.editor.ui.Theme;
import dev.ember2d.render.MaterialLibrary;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.TileMapRenderer;
import imgui.ImDrawList;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.flag.ImGuiButtonFlags;
import imgui.flag.ImGuiFocusedFlags;
import imgui.flag.ImGuiKey;
import imgui.flag.ImGuiTableFlags;
import imgui.flag.ImGuiTreeNodeFlags;
import imgui.type.ImBoolean;
import imgui.type.ImFloat;
import imgui.type.ImInt;
import imgui.type.ImString;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * A Map tab (F-056): the map canvas drawn with the runtime's {@code TileMapRenderer} (parallax, offsets, opacity and
 * tile animation as in the game), painting tools, the tileset palette with {@code solid} / {@code oneWay} flags, the
 * Layers panel (order, render layer, parallax), the Draw Order view and the map properties. The model and every
 * edit live in {@link MapEditorSession}; this class is only the ImGui view of it. Owns its GL resources.
 */
public final class MapEditorPanel implements Disposable {

    private static final Log LOG = Log.get("editor.map");

    /** What the panel asks of the editor. */
    public interface Host {
        /** Every map of the game, for "This tileset is used by N maps". */
        List<Path> gameMaps();

        /** Render layer names used by the game's scenes (sprites and texts), for the render layer combo. */
        List<String> sceneRenderLayers();

        /** The configured Tiled executable, or null. */
        String tiledPath();

        /** The user set the Tiled executable in the Map tab. */
        void tiledPathChanged(String path);

        /** The game's F-040 bitmask tables, for the Terrain tool and Re-autotile (F-057). */
        List<Path> autotileTables();

        /** The tileset remembered (or guessed) for a bitmask table, or null. */
        Path autotileTileset(Path table);

        /** The game's prefab ids, for an object's type (F-074). */
        default List<String> prefabIds() {
            return List.of();
        }

        /** The game's component schema (typed object fields, prefab sprites), or null when not built. */
        default dev.ember2d.editor.scene.ComponentSchemaDocument componentSchema() {
            return null;
        }

        /** A sprite region of the game by id ({@code atlas/region} or a texture), or null. */
        default TextureRegion region(String regionId) {
            return null;
        }
    }

    private static final String LAYER_PAYLOAD = "EMBER_MAP_LAYER";
    /** The side panel's starting width; the splitter next to it resizes it. */
    private static final float SIDE_WIDTH = 330f;
    static final float SIDE_MIN = 220f;
    /** The canvas keeps at least this much room when the side panel is widened. */
    static final float CANVAS_MIN = 200f;
    private static final float SPLITTER = 6f;
    private static final int COLOR_SPLITTER = color(1f, 1f, 1f, 0.12f);
    private static final int COLOR_SPLITTER_ACTIVE = color(0.94f, 0.48f, 0.23f, 0.9f);
    private static final int COLOR_GRID = color(1f, 1f, 1f, 0.10f);
    private static final int COLOR_BORDER = color(1f, 1f, 1f, 0.55f);
    private static final int COLOR_PREVIEW = color(0.56f, 0.88f, 0.68f, 0.95f);
    private static final int COLOR_ERASE = color(1f, 0.4f, 0.35f, 0.95f);
    private static final int COLOR_SELECTION = color(0.94f, 0.48f, 0.23f, 1f);
    private static final int COLOR_SOLID = color(1f, 0.25f, 0.2f, 0.33f);
    private static final int COLOR_ONE_WAY = color(1f, 0.85f, 0.2f, 0.85f);
    private static final int COLOR_GHOST = color(1f, 1f, 1f, 0.6f);
    private static final int COLOR_PALETTE_SELECTION = color(0.94f, 0.48f, 0.23f, 1f);

    private final MapEditorSession session;
    private java.util.function.Supplier<String> afterSave;
    private final PreviewResolution resolution;
    private final SceneViewCamera camera = new SceneViewCamera();
    private final RuntimeMap runtime;
    private final ImBoolean showGrid = new ImBoolean(true);
    private final ImBoolean showCollision = new ImBoolean(true);
    private final ImBoolean parallaxOff = new ImBoolean(false);
    private final ImBoolean animate = new ImBoolean(false);
    /** View › Tile Shapes (F-067). */
    private final ImBoolean showTileShapes = new ImBoolean(false);
    private final AnimationTime time = new AnimationTime();
    /** F-074: the canvas and side panel on an object layer. */
    private final ObjectLayerView objectView;
    private String objectLayerShown;
    /** F-074: the room panel's inputs and the room's problems (computed when the map changes). */
    private final Map<String, ImString> roomInputs = new LinkedHashMap<>();
    private int roomInputsVersion = -1;
    private List<String> roomProblems = List.of();
    private int roomProblemsVersion = -1;
    private Object roomProblemsMap;
    private float sideWidth = SIDE_WIDTH;

    // GL
    private SpriteBatch batch;
    private final OrthographicCamera glCamera = new OrthographicCamera();
    private FrameBuffer frameBuffer;
    private MaterialLibrary materials;
    private PreviewRenderer renderer;
    private TileMapRenderer mapRenderer;
    private TileMap rendererMap;
    private Object drawnKey;
    private String stopped;
    private boolean homePending = true;

    // canvas input
    private boolean stroking;
    private int[] dragStart;
    private int[] lastCell;
    private int[] hoverCell;
    private boolean focused;
    private float canvasOriginX;
    private float canvasOriginY;

    // overlays
    private byte[] collision;
    private int collisionVersion = -1;

    // palette
    private int paletteTileset;
    private float paletteZoom = 2f;
    private int[] paletteDrag;
    private int[] paletteEnd;
    private int selectedTile = -1;
    /** F-067: the palette edits tile shapes instead of picking a brush. */
    private boolean shapesMode;
    private TileShapeTool shapeTool;
    private List<TileShapeOverlay.Placed> shapeOverlay = List.of();
    private int shapeOverlayVersion = -1;
    private Map<Integer, List<TileShapeDocument.Shape>> paletteShapes = Map.of();
    private int paletteShapesVersion = -1;
    private MapDocument.Tileset paletteShapesTileset;

    // side panel inputs
    private final ImString renameInput = new ImString(128);
    private final ImString renderLayerInput = new ImString(64);
    private final ImString tintInput = new ImString(16);
    private final float[] parallaxInput = new float[2];
    private final float[] offsetInput = new float[2];
    private final float[] opacityInput = new float[1];
    private String inputsFor;
    private int inputsStructure = -1;
    private final ImInt resizeWidth = new ImInt();
    private final ImInt resizeHeight = new ImInt();
    private int anchor = 0;   // 0..8, row-major from the top-left
    private final ImString propName = new ImString(64);
    private final ImInt propType = new ImInt();
    private final ImString propValue = new ImString(256);
    private final ImString tiledPathInput = new ImString(1024);
    private String problem;
    private String tiledProblem;
    private List<String> pendingWarnings;
    private boolean warningPopupRequested;

    // F-057: terrain brush and Re-autotile
    private List<Path> tables = List.of();
    private Path terrainTablePath;
    private dev.ember2d.editor.autotile.AutotileTableDocument terrainTable;
    private String terrainProblem;
    private int terrainTileset = -1;
    private boolean terrainChanged;
    private boolean reautotileRequested;
    private final ImString reTerrainLayer = new ImString(128);
    private final ImString reOutLayer = new ImString(128);
    private final ImInt reSource = new ImInt(0);
    private Path reTable;
    private int reTableTileset = -1;
    private int reWangTileset = -1;
    private String reWangSet;
    private final ImInt reSeed = new ImInt(1);
    private String reProblem;

    private MapEditorPanel(MapEditorSession session, PreviewResolution resolution) {
        this.session = session;
        this.resolution = resolution;
        this.runtime = new RuntimeMap(session.document(), resolution.pixelsPerUnit());
        this.objectView = new ObjectLayerView(session);
        resizeWidth.set(session.document().width());
        resizeHeight.set(session.document().height());
    }

    /**
     * Opens a map. A failed round-trip gate opens it read-only; {@code demoReason} (a built-in demo) lets it be
     * edited but never saved.
     *
     * @throws IOException when the file cannot be read or parsed (the message names the file and line)
     */
    public static MapEditorPanel open(Path mapFile, PreviewResolution resolution, String demoReason)
            throws IOException {
        return new MapEditorPanel(MapEditorSession.open(mapFile, demoReason),
                Objects.requireNonNull(resolution, "resolution"));
    }

    public Path file() {
        return session.document().file();
    }

    /** Whether the map has edits that can be saved (never for a built-in demo, whose edits are not saved). */
    public boolean dirty() {
        return session.saveBlockedReason() == null && session.dirty();
    }

    /** Whether the map differs from the file, saved or not (a built-in demo's edits count too). */
    public boolean edited() {
        return session.dirty();
    }

    /** Why saving is refused (a built-in demo), or null. Editing still works. */
    public String saveBlockedReason() {
        return session.saveBlockedReason();
    }

    public boolean readOnly() {
        return session.readOnly();
    }

    /** Whether the panel's window had the keyboard focus last frame (shortcuts go to this map). */
    public boolean focused() {
        return focused;
    }

    public boolean canUndo() {
        return !readOnly() && session.history().canUndo();
    }

    public boolean canRedo() {
        return !readOnly() && session.history().canRedo();
    }

    public String undoLabel() {
        return session.history().undoLabel();
    }

    public String redoLabel() {
        return session.history().redoLabel();
    }

    public void undo() {
        session.undo();
    }

    public void redo() {
        session.redo();
    }

    /** Problems to list in the Problems panel. */
    public List<String> problems() {
        List<String> out = new ArrayList<>();
        String name = file().getFileName().toString();
        if (problem != null) {
            out.add("Map " + name + ": " + problem);
        }
        if (objectView.problem() != null) {
            out.add("Map " + name + ": " + objectView.problem());
        }
        if (RoomView.isRoomMap(session.document())) {
            for (String p : roomProblems()) {
                out.add("Room " + name + ": " + p);
            }
        }
        if (stopped != null) {
            out.add("Map " + name + ": canvas stopped: " + stopped);
        } else if (runtime.problem() != null) {
            out.add("Map " + name + ": the game could not load the map: " + runtime.problem());
        }
        return out;
    }

    /** "This tileset is used by N maps" lines for the tilesets a save would write. */
    public List<String> saveWarnings(List<Path> gameMaps) {
        return session.sharedTilesetWarnings(gameMaps);
    }

    /**
     * Runs after each successful save, whichever way it was started (F-076: a pinned level writes its changes from
     * the working map); a problem it returns becomes the save's problem.
     */
    public void afterSave(java.util.function.Supplier<String> hook) {
        afterSave = hook;
    }

    /** Saves the map and its changed tilesets; returns null on success, otherwise the problem. */
    public String save() {
        try {
            session.save();
            problem = null;
            LOG.info("Saved map " + file());
            if (afterSave != null) {
                problem = afterSave.get();
                return problem;
            }
            return null;
        } catch (IOException | RuntimeException e) {
            problem = "not saved: " + e.getMessage();
            LOG.warn("Map " + file() + " " + problem, e);
            return problem;
        }
    }

    /** Saves after the shared-tileset warning, when there is one (Ctrl+S, the Save button). */
    public void requestSave(Host host) {
        if (readOnly() || !dirty()) {
            return;
        }
        List<String> warnings = saveWarnings(host.gameMaps());
        if (warnings.isEmpty()) {
            save();
        } else {
            pendingWarnings = warnings;
            warningPopupRequested = true;
        }
    }

    // ================================================================== drawing

    /** Draws the tab's contents into the current ImGui window. */
    /** Whether View › Tile Shapes is on for this map. */
    public boolean tileShapesShown() {
        return showTileShapes.get();
    }

    public void showTileShapes(boolean show) {
        showTileShapes.set(show);
    }

    private TileShapeTool shapeTool() {
        if (shapeTool == null) {
            shapeTool = new TileShapeTool(session);
        }
        return shapeTool;
    }

    public void draw(Host host) {
        focused = ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows);
        drawToolbar(host);
        if (readOnly()) {
            Theme.warning("Read-only: " + String.join("; ", session.readOnlyReasons()));
            ImGui.textWrapped("Edit this map in Tiled (it uses features the editor cannot write safely).");
        } else if (session.saveBlockedReason() != null) {
            Theme.warning(session.saveBlockedReason());
        }
        drawSaveWarning();
        drawReautotile(host);
        float total = ImGui.getContentRegionAvailX();
        sideWidth = sideWidth(sideWidth, total);
        if (ImGui.beginChild("##mapSide", sideWidth, 0f, true, imgui.flag.ImGuiWindowFlags.HorizontalScrollbar)) {
            drawSide(host);
        }
        ImGui.endChild();
        ImGui.sameLine(0f, 0f);
        drawSplitter(total);
        ImGui.sameLine(0f, 0f);
        if (ImGui.beginChild("##mapCanvas", 0f, 0f, false)) {
            drawCanvas(host);
        }
        ImGui.endChild();
        if (focused && !ImGui.getIO().getWantTextInput()) {
            handleKeys(host);
        }
    }

    /**
     * The side panel's width clamped to the room there is: at least {@link #SIDE_MIN}, leaving the canvas at least
     * {@link #CANVAS_MIN} (the side panel wins when the window is too narrow for both).
     */
    static float sideWidth(float wanted, float total) {
        return Math.max(SIDE_MIN, Math.min(wanted, total - CANVAS_MIN - SPLITTER));
    }

    /** The bar between the side panel and the canvas: drag to resize, double-click to reset. */
    private void drawSplitter(float total) {
        float x = ImGui.getCursorScreenPosX();
        float y = ImGui.getCursorScreenPosY();
        float h = Math.max(1f, ImGui.getContentRegionAvailY());
        ImGui.invisibleButton("##mapSplitter", SPLITTER, h);
        boolean hovered = ImGui.isItemHovered();
        boolean active = ImGui.isItemActive();
        if (hovered || active) {
            ImGui.setMouseCursor(imgui.flag.ImGuiMouseCursor.ResizeEW);
            ImGui.setTooltip("Drag to resize the side panel; double-click to reset");
        }
        if (active) {
            sideWidth = sideWidth(sideWidth + ImGui.getIO().getMouseDeltaX(), total);
        }
        if (hovered && ImGui.isMouseDoubleClicked(0)) {
            sideWidth = sideWidth(SIDE_WIDTH, total);
        }
        ImGui.getWindowDrawList().addRectFilled(x + 2f, y, x + SPLITTER - 2f, y + h,
                active || hovered ? COLOR_SPLITTER_ACTIVE : COLOR_SPLITTER);
    }

    private void drawToolbar(Host host) {
        if (session.objectLayer() != null) {
            objectView.drawToolbar(host);
        } else {
            drawTileTools();
        }
        drawViewButtons(host);
    }

    private void drawTileTools() {
        for (MapEditorSession.Tool t : MapEditorSession.Tool.values()) {
            boolean current = session.tool() == t;
            if (current) {
                ImGui.pushStyleColor(imgui.flag.ImGuiCol.Button, 0.94f, 0.48f, 0.23f, 0.85f);
            }
            if (ImGui.smallButton(t.label + "##tool")) {
                session.tool(t);
            }
            if (current) {
                ImGui.popStyleColor();
            }
            ImGui.setItemTooltip(t.label + " (" + t.key + (t == MapEditorSession.Tool.PICKER ? " or Alt+click" : "")
                    + ")");
            ImGui.sameLine();
        }
        ImGui.textDisabled("|");
        ImGui.sameLine();
        if (ImGui.smallButton("Flip X")) {
            session.flipBrushH();
        }
        ImGui.setItemTooltip("Flip the brush horizontally (X)");
        ImGui.sameLine();
        if (ImGui.smallButton("Flip Y")) {
            session.flipBrushV();
        }
        ImGui.setItemTooltip("Flip the brush vertically (Y)");
        ImGui.sameLine();
        if (ImGui.smallButton("Rotate")) {
            session.rotateBrush();
        }
        ImGui.setItemTooltip("Rotate the brush 90 degrees clockwise (Z)");
        ImGui.sameLine();
    }

    private void drawViewButtons(Host host) {
        ImGui.textDisabled("|");
        ImGui.sameLine();
        ImGui.checkbox("Grid", showGrid);
        ImGui.sameLine();
        ImGui.checkbox("Collision", showCollision);
        ImGui.setItemTooltip("Tint the cells the game makes solid (red) or one-way (yellow)");
        ImGui.sameLine();
        ImGui.checkbox("Tile Shapes", showTileShapes);
        ImGui.setItemTooltip("Draw per-tile shapes: collision red, occluder yellow, nav blue (View > Tile Shapes)");
        ImGui.sameLine();
        ImGui.checkbox("Parallax off", parallaxOff);
        ImGui.setItemTooltip("Draw every layer at factor 1 while painting (the file is unchanged)");
        ImGui.sameLine();
        ImGui.checkbox("Animate", animate);
        ImGui.setItemTooltip("Play animated tiles as the game does");
        ImGui.sameLine();
        if (ImGui.smallButton("Home")) {
            homePending = true;
        }
        ImGui.sameLine();
        ImGui.textDisabled("|");
        ImGui.sameLine();
        ImGui.beginDisabled(readOnly() || !dirty());
        if (ImGui.smallButton("Save")) {
            requestSave(host);
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        if (ImGui.smallButton("Open in Tiled")) {
            tiledProblem = TiledLauncher.open(file(), host.tiledPath());
            if (tiledProblem != null) {
                tiledPathInput.set(host.tiledPath() == null ? "" : host.tiledPath());
            }
        }
        if (tiledProblem != null) {
            Theme.error(tiledProblem);
            ImGui.setNextItemWidth(ImGui.getFontSize() * 24f);
            ImGui.inputTextWithHint("##tiledPath", "path to tiled executable", tiledPathInput);
            ImGui.sameLine();
            if (ImGui.smallButton("Use this path")) {
                host.tiledPathChanged(tiledPathInput.get());
                tiledProblem = TiledLauncher.open(file(), tiledPathInput.get());
            }
            ImGui.sameLine();
            if (ImGui.smallButton("Dismiss")) {
                tiledProblem = null;
            }
        }
        if (problem != null) {
            Theme.error(problem);
        }
    }

    private void drawSaveWarning() {
        if (warningPopupRequested) {
            ImGui.openPopup("Save shared tileset?##" + file());
            warningPopupRequested = false;
        }
        if (ImGui.beginPopupModal("Save shared tileset?##" + file())) {
            for (String w : pendingWarnings == null ? List.<String>of() : pendingWarnings) {
                ImGui.bulletText(w);
            }
            ImGui.text("Tile flag and shape changes apply to every map that uses the tileset.");
            if (ImGui.button("Save")) {
                save();
                pendingWarnings = null;
                ImGui.closeCurrentPopup();
            }
            ImGui.sameLine();
            if (ImGui.button("Cancel")) {
                pendingWarnings = null;
                ImGui.closeCurrentPopup();
            }
            ImGui.endPopup();
        }
    }

    // ------------------------------------------------------------------ keys

    private void handleKeys(Host host) {
        if (shapesMode && shapeTool().tileset() != null) {
            if (!readOnly()) {
                shapeTool().handleKeys();   // R, P, E, V, Delete, Enter, Escape and Ctrl+C/V edit the tile's shapes
            }
            return;
        }
        if (session.objectLayer() != null) {
            if (ImGui.isKeyPressed(ImGuiKey.Home, false)) {
                homePending = true;
            }
            objectView.handleKeys(objectView.hoverMap());
            return;
        }
        ImGuiIO io = ImGui.getIO();
        boolean ctrl = io.getKeyCtrl();
        if (!ctrl) {
            for (MapEditorSession.Tool t : MapEditorSession.Tool.values()) {
                if (ImGui.isKeyPressed(t.imguiKey, false)) {
                    session.tool(t);
                }
            }
            if (ImGui.isKeyPressed(ImGuiKey.X, false)) {
                session.flipBrushH();
            }
            if (ImGui.isKeyPressed(ImGuiKey.Y, false)) {
                session.flipBrushV();
            }
            if (ImGui.isKeyPressed(ImGuiKey.Z, false)) {
                session.rotateBrush();
            }
            if (ImGui.isKeyPressed(ImGuiKey.Delete, false)) {
                session.deleteSelection();
            }
            if (ImGui.isKeyPressed(ImGuiKey.Escape, false)) {
                session.select(null);
            }
            if (ImGui.isKeyPressed(ImGuiKey.Home, false)) {
                homePending = true;
            }
        } else {
            if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.C)) {
                session.copy();
            }
            if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.X)) {
                session.cut();
            }
            if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.V)) {
                session.paste();
            }
        }
    }

    // ------------------------------------------------------------------ canvas

    private void drawCanvas(Host host) {
        if (stopped != null) {
            Theme.error("Canvas stopped: " + stopped);
            if (ImGui.smallButton("Retry")) {
                stopped = null;
                runtime.dispose();
                drawnKey = null;
            }
            return;
        }
        float width = Math.max(1f, ImGui.getContentRegionAvailX());
        float height = Math.max(1f, ImGui.getContentRegionAvailY() - ImGui.getTextLineHeightWithSpacing());
        camera.resize(width, height);
        try {
            ensureGl();
            if (runtime.sync()) {
                drawnKey = null;
            }
            TileMap map = runtime.map();
            if (map != rendererMap) {
                rendererMap = map;
                mapRenderer = map == null ? null : new TileMapRenderer(map, renderer, time);
                drawnKey = null;
            }
            if (homePending) {
                home();
                homePending = false;
            }
            renderIfNeeded((int) width, (int) height, host);
        } catch (RuntimeException e) {
            stopped = e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage());
            return;
        }
        float originX = ImGui.getCursorScreenPosX();
        float originY = ImGui.getCursorScreenPosY();
        canvasOriginX = originX;
        canvasOriginY = originY;
        ImGui.invisibleButton("##mapCanvasArea", width, height,
                ImGuiButtonFlags.MouseButtonLeft | ImGuiButtonFlags.MouseButtonMiddle);
        boolean hovered = ImGui.isItemHovered();
        boolean active = ImGui.isItemActive();
        ImDrawList draw = ImGui.getWindowDrawList();
        draw.addImage(frameBuffer.getColorBufferTexture().getTextureObjectHandle(), originX, originY,
                originX + width, originY + height, 0f, 1f, 1f, 0f);
        draw.pushClipRect(originX, originY, originX + width, originY + height, true);
        updateHover(originX, originY, hovered);
        drawOverlays(draw, originX, originY);
        ObjectLayerView.Canvas objectCanvas = objectCanvas(originX, originY);
        if (!Objects.equals(objectLayerShown, session.objectLayer())) {
            objectLayerShown = session.objectLayer();
            objectView.reset();
        }
        objectView.drawOverlays(draw, objectCanvas, host);
        draw.popClipRect();
        if (session.objectLayer() != null) {
            handleObjectInput(objectCanvas, hovered, active);
        } else {
            handleCanvasInput(originX, originY, hovered, active);
        }
        drawStatusLine();
    }

    private void ensureGl() {
        if (batch == null) {
            batch = new SpriteBatch();
        }
        if (materials == null) {
            materials = new MaterialLibrary(new MaterialLibrary.Frame() {
                @Override
                public float time() {
                    return (float) time.elapsed();
                }

                @Override
                public Rectangle screen(Rectangle out) {
                    return out.set(0f, 0f, camera.width(), camera.height());
                }
            });
            renderer = new PreviewRenderer(batch, glCamera, resolution.pixelsPerUnit(), materials);
        }
    }

    private void home() {
        TileMap map = runtime.map();
        if (map != null) {
            camera.frame(map.bounds(new Rectangle()));
        } else {
            MapDocument doc = session.document();
            float ppu = resolution.pixelsPerUnit();
            camera.frame(new Rectangle(0f, 0f, doc.width() * doc.tileWidth() / ppu,
                    doc.height() * doc.tileHeight() / ppu));
        }
        drawnKey = null;
    }

    private record DrawKey(float x, float y, float upp, int width, int height, int version, int structure,
                           Set<String> hidden, boolean parallaxOff, double time, Object map) {
    }

    private void renderIfNeeded(int width, int height, Host host) {
        if (frameBuffer == null || frameBuffer.getWidth() != width || frameBuffer.getHeight() != height) {
            if (frameBuffer != null) {
                frameBuffer.dispose();
            }
            frameBuffer = new FrameBuffer(Pixmap.Format.RGBA8888, width, height, false);
            drawnKey = null;
        }
        time.tick(animate.get());
        MapDocument doc = session.document();
        Set<String> hidden = hiddenPaths();
        DrawKey key = new DrawKey(camera.x(), camera.y(), camera.unitsPerPixel(), width, height, doc.version,
                doc.structure, hidden, parallaxOff.get(), time.elapsed(), runtime.map());
        if (key.equals(drawnKey)) {
            return;
        }
        List<String> layers = renderLayerNames(host);
        renderer.setLayerNames(layers);
        camera.apply(glCamera);
        List<MapLayer> all = runtime.allLayers();
        float[] savedParallax = new float[all.size() * 2];
        boolean[] savedVisible = new boolean[all.size()];
        ParallaxMatch parallax = null;
        frameBuffer.begin();
        try {
            for (int i = 0; i < all.size(); i++) {
                MapLayer l = all.get(i);
                savedVisible[i] = l.isVisible();
                savedParallax[2 * i] = l.getParallaxX();
                savedParallax[2 * i + 1] = l.getParallaxY();
                String path = pathOf(l);
                if (path != null && session.hidden(path)) {
                    l.setVisible(false);
                }
                if (parallaxOff.get()) {
                    l.setParallaxX(1f);
                    l.setParallaxY(1f);
                }
            }
            Gdx.gl.glClearColor(0.09f, 0.09f, 0.11f, 1f);
            Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
            batch.setProjectionMatrix(glCamera.combined);
            batch.setColor(1f, 1f, 1f, 1f);
            batch.begin();
            if (mapRenderer != null) {
                if (!parallaxOff.get()) {
                    List<MapLayer> leaves = new ArrayList<>();
                    for (MapLayer l : all) {
                        if (!(l instanceof MapGroupLayer)) {
                            leaves.add(l);
                        }
                    }
                    parallax = new ParallaxMatch(leaves);
                    parallax.apply((resolution.worldWidth(1f) - camera.viewWidth()) / 2f,
                            (resolution.worldHeight(1f) - camera.viewHeight()) / 2f, resolution.pixelsPerUnit());
                }
                for (String layer : layers) {
                    mapRenderer.drawLayer(layer, batch);
                    batch.setShader(null);
                }
            }
        } finally {
            if (parallax != null) {
                parallax.restore();
            }
            if (batch.isDrawing()) {
                batch.end();
            }
            frameBuffer.end();
            for (int i = 0; i < all.size(); i++) {
                MapLayer l = all.get(i);
                l.setVisible(savedVisible[i]);
                l.setParallaxX(savedParallax[2 * i]);
                l.setParallaxY(savedParallax[2 * i + 1]);
            }
        }
        drawnKey = key;
    }

    private Set<String> hiddenPaths() {
        Set<String> out = new LinkedHashSet<>();
        for (MapDocument.LayerInfo info : session.document().layers()) {
            if (session.ownHidden(info.path())) {
                out.add(info.path());
            }
        }
        return out;
    }

    /** The runtime layer's document path ("bg/far"). */
    private static String pathOf(MapLayer layer) {
        StringBuilder sb = new StringBuilder(layer.getName() == null ? "" : layer.getName());
        for (MapLayer p = layer.getParent(); p != null; p = p.getParent()) {
            sb.insert(0, (p.getName() == null ? "" : p.getName()) + "/");
        }
        return sb.toString();
    }

    /** The render layers in the order F-050 assumes: the map's, then {@code world}, then the scenes' own. */
    private List<String> renderLayerNames(Host host) {
        return DrawOrder.assumedRenderLayers(session.document(), host.sceneRenderLayers());
    }

    // ------------------------------------------------------------------ the current layer's cell space

    private float tileW() {
        return session.document().tileWidth() / resolution.pixelsPerUnit();
    }

    private float tileH() {
        return session.document().tileHeight() / resolution.pixelsPerUnit();
    }

    /** The current layer's grid shift (offset and parallax) for the current view. */
    private float[] shift() {
        return shiftOf(session.layerPath());
    }

    /** A layer's grid shift (offset and parallax) for the current view. */
    private float[] shiftOf(String path) {
        MapLayer layer = path == null ? null : runtime.layer(path);
        if (layer == null) {
            return new float[] {0f, 0f};
        }
        float px = parallaxOff.get() ? 1f : layer.getParallaxX();
        float py = parallaxOff.get() ? 1f : layer.getParallaxY();
        float gameLeft = camera.x() - resolution.worldWidth(1f) / 2f;
        float gameBottom = camera.y() - resolution.worldHeight(1f) / 2f;
        float ppu = resolution.pixelsPerUnit();
        return new float[] {CanvasMath.shiftX(layer.getRenderOffsetX(), px, gameLeft, ppu),
                CanvasMath.shiftY(layer.getRenderOffsetY(), py, gameBottom, ppu)};
    }

    private void updateHover(float originX, float originY, boolean hovered) {
        if (!hovered) {
            hoverCell = null;
            return;
        }
        ImGuiIO io = ImGui.getIO();
        Vector2 world = camera.screenToWorld(io.getMousePosX() - originX, io.getMousePosY() - originY);
        float[] s = shift();
        hoverCell = CanvasMath.cell(world.x, world.y, s[0], s[1], tileW(), tileH(), session.document().height());
    }

    /** The screen rectangle {x0, y0, x1, y1} of cells (x, y) .. (x + w - 1, y + h - 1) on the current layer. */
    private float[] screenRect(float originX, float originY, float[] s, int x, int y, int w, int h) {
        int mapH = session.document().height();
        float[] topLeft = CanvasMath.cellCorner(x, y, s[0], s[1], tileW(), tileH(), mapH);
        float[] bottomRight = CanvasMath.cellCorner(x + w, y + h, s[0], s[1], tileW(), tileH(), mapH);
        Vector2 a = camera.worldToScreen(topLeft[0], topLeft[1] + tileH());
        Vector2 b = camera.worldToScreen(bottomRight[0], bottomRight[1] + tileH());
        return new float[] {originX + a.x, originY + a.y, originX + b.x, originY + b.y};
    }

    private void drawOverlays(ImDrawList draw, float originX, float originY) {
        MapDocument doc = session.document();
        float[] none = {0f, 0f};
        float[] border = screenRect(originX, originY, none, 0, 0, doc.width(), doc.height());
        draw.addRect(border[0], border[1], border[2], border[3], COLOR_BORDER, 0f, 0, 1f);
        float[] s = shift();
        if (showGrid.get() && tileW() / camera.unitsPerPixel() >= 6f) {
            float[] r = screenRect(originX, originY, s, 0, 0, doc.width(), doc.height());
            float cw = (r[2] - r[0]) / doc.width();
            float ch = (r[3] - r[1]) / doc.height();
            int x0 = Math.max(0, (int) Math.floor((originX - r[0]) / cw));
            int x1 = Math.min(doc.width(), (int) Math.ceil((originX + camera.width() - r[0]) / cw));
            for (int x = x0; x <= x1; x++) {
                draw.addLine(r[0] + x * cw, Math.max(r[1], originY), r[0] + x * cw,
                        Math.min(r[3], originY + camera.height()), COLOR_GRID);
            }
            int y0 = Math.max(0, (int) Math.floor((originY - r[1]) / ch));
            int y1 = Math.min(doc.height(), (int) Math.ceil((originY + camera.height() - r[1]) / ch));
            for (int y = y0; y <= y1; y++) {
                draw.addLine(Math.max(r[0], originX), r[1] + y * ch, Math.min(r[2], originX + camera.width()),
                        r[1] + y * ch, COLOR_GRID);
            }
        }
        if (showCollision.get()) {
            drawCollision(draw, originX, originY, border);
        }
        if (showTileShapes.get()) {
            drawTileShapes(draw, originX, originY);
        }
        MapEditorSession.Area sel = session.selection();
        if (sel != null) {
            float[] r = screenRect(originX, originY, s, sel.left(), sel.top(), sel.width(), sel.height());
            draw.addRect(r[0], r[1], r[2], r[3], COLOR_SELECTION, 0f, 0, 2f);
        }
        drawToolPreview(draw, originX, originY, s);
    }

    private void drawCollision(ImDrawList draw, float originX, float originY, float[] border) {
        MapDocument doc = session.document();
        if (collision == null || collisionVersion != doc.version) {
            collision = CollisionPreview.of(doc);
            collisionVersion = doc.version;
        }
        float cw = (border[2] - border[0]) / doc.width();
        float ch = (border[3] - border[1]) / doc.height();
        if (cw < 2f) {
            return;
        }
        int x0 = Math.max(0, (int) Math.floor((originX - border[0]) / cw));
        int x1 = Math.min(doc.width() - 1, (int) Math.ceil((originX + camera.width() - border[0]) / cw));
        int y0 = Math.max(0, (int) Math.floor((originY - border[1]) / ch));
        int y1 = Math.min(doc.height() - 1, (int) Math.ceil((originY + camera.height() - border[1]) / ch));
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                byte c = collision[y * doc.width() + x];
                float sx = border[0] + x * cw;
                float sy = border[1] + y * ch;
                if (c == CollisionPreview.SOLID) {
                    draw.addRectFilled(sx, sy, sx + cw, sy + ch, COLOR_SOLID);
                } else if (c == CollisionPreview.ONE_WAY) {
                    draw.addRectFilled(sx, sy, sx + cw, sy + Math.max(2f, ch * 0.15f), COLOR_ONE_WAY);
                }
            }
        }
    }

    /** View › Tile Shapes: every placed tile's shapes, flipped as the cell is, on its layer's grid. */
    private void drawTileShapes(ImDrawList draw, float originX, float originY) {
        MapDocument doc = session.document();
        if (shapeOverlayVersion != doc.version) {
            shapeOverlay = TileShapeOverlay.placed(doc, path -> false);
            shapeOverlayVersion = doc.version;
        }
        if (shapeOverlay.isEmpty()) {
            return;
        }
        float ppu = resolution.pixelsPerUnit();
        Map<String, float[]> shifts = new java.util.HashMap<>();
        for (TileShapeOverlay.Placed p : shapeOverlay) {
            if (session.hidden(p.layer())) {
                continue;
            }
            float[] s = shifts.computeIfAbsent(p.layer(), this::shiftOf);
            float[] corner = CanvasMath.cellCorner(p.cellX(), p.cellY(), s[0], s[1], tileW(), tileH(), doc.height());
            float[] pts = p.points();
            int n = pts.length / 2;
            float[] screen = new float[pts.length];
            for (int i = 0; i < n; i++) {
                Vector2 v = camera.worldToScreen(corner[0] + pts[i * 2] / ppu, corner[1] + pts[i * 2 + 1] / ppu);
                screen[i * 2] = originX + v.x;
                screen[i * 2 + 1] = originY + v.y;
            }
            int color = TileShapeTool.colorOf(p.uses());
            for (int i = 0; i < n; i++) {
                if (!p.closed() && i == n - 1) {
                    break;
                }
                int j = (i + 1) % n;
                draw.addLine(screen[i * 2], screen[i * 2 + 1], screen[j * 2], screen[j * 2 + 1], color, 1.5f);
            }
        }
    }

    private void drawToolPreview(ImDrawList draw, float originX, float originY, float[] s) {
        if (hoverCell == null || session.objectLayer() != null) {
            return;
        }
        int[][] brush = session.brush();
        int hx = hoverCell[0];
        int hy = hoverCell[1];
        switch (session.tool()) {
            case BRUSH -> {
                if (brush == null) {
                    float[] r = screenRect(originX, originY, s, hx, hy, 1, 1);
                    draw.addRect(r[0], r[1], r[2], r[3], COLOR_PREVIEW, 0f, 0, 1f);
                    return;
                }
                drawGhost(draw, originX, originY, s, brush, hx, hy);
                float[] r = screenRect(originX, originY, s, hx, hy, brush[0].length, brush.length);
                draw.addRect(r[0], r[1], r[2], r[3], COLOR_PREVIEW, 0f, 0, 1.5f);
            }
            case ERASER -> {
                int w = brush == null ? 1 : brush[0].length;
                int h = brush == null ? 1 : brush.length;
                float[] r = screenRect(originX, originY, s, hx, hy, w, h);
                draw.addRect(r[0], r[1], r[2], r[3], COLOR_ERASE, 0f, 0, 1.5f);
            }
            case TERRAIN -> {
                float[] r = screenRect(originX, originY, s, hx, hy, 1, 1);
                draw.addRect(r[0], r[1], r[2], r[3], ImGui.getIO().getKeyShift() ? COLOR_ERASE : COLOR_PREVIEW, 0f, 0,
                        1.5f);
            }
            case RECTANGLE, SELECT -> {
                int[] a = dragStart != null ? dragStart : hoverCell;
                MapEditorSession.Area area = new MapEditorSession.Area(a[0], a[1], hx, hy);
                float[] r = screenRect(originX, originY, s, area.left(), area.top(), area.width(), area.height());
                draw.addRect(r[0], r[1], r[2], r[3],
                        session.tool() == MapEditorSession.Tool.SELECT ? COLOR_SELECTION : COLOR_PREVIEW, 0f, 0,
                        1.5f);
            }
            default -> {
                float[] r = screenRect(originX, originY, s, hx, hy, 1, 1);
                draw.addRect(r[0], r[1], r[2], r[3], COLOR_PREVIEW, 0f, 0, 1f);
            }
        }
    }

    /** The brush's tiles drawn faintly where they would go (flips shown, rotation approximated by the outline). */
    private void drawGhost(ImDrawList draw, float originX, float originY, float[] s, int[][] brush, int x, int y) {
        for (int r = 0; r < brush.length; r++) {
            for (int c = 0; c < brush[r].length; c++) {
                int gid = brush[r][c];
                TiledMapTile tile = gid == 0 ? null : runtime.tile(gid);
                if (tile == null || tile.getTextureRegion() == null) {
                    continue;
                }
                TextureRegion region = tile.getTextureRegion();
                float[] rect = screenRect(originX, originY, s, x + c, y + r, 1, 1);
                float u0 = region.getU();
                float u1 = region.getU2();
                float v0 = region.getV();
                float v1 = region.getV2();
                if ((gid & TilePaint.FLIP_H) != 0) {
                    float t = u0;
                    u0 = u1;
                    u1 = t;
                }
                if ((gid & TilePaint.FLIP_V) != 0) {
                    float t = v0;
                    v0 = v1;
                    v1 = t;
                }
                draw.addImage(region.getTexture().getTextureObjectHandle(), rect[0], rect[1], rect[2], rect[3],
                        u0, v0, u1, v1, COLOR_GHOST);
            }
        }
    }

    private void handleCanvasInput(float originX, float originY, boolean hovered, boolean active) {
        ImGuiIO io = ImGui.getIO();
        float mx = io.getMousePosX() - originX;
        float my = io.getMousePosY() - originY;
        boolean space = ImGui.isKeyDown(ImGuiKey.Space);
        if (hovered && io.getMouseWheel() != 0f) {
            camera.zoomAt(io.getMouseWheel(), mx, my);
        }
        if (active && (ImGui.isMouseDown(2) || (space && ImGui.isMouseDown(0)))) {
            camera.pan(io.getMouseDeltaX(), io.getMouseDeltaY());
            return;
        }
        int[] cell = hoverCell;
        if (hovered && !space && ImGui.isMouseClicked(0) && cell != null) {
            if (io.getKeyAlt() || session.tool() == MapEditorSession.Tool.PICKER) {
                session.pickAt(cell[0], cell[1]);
                if (session.tool() == MapEditorSession.Tool.PICKER && session.brush() != null) {
                    session.tool(MapEditorSession.Tool.BRUSH);
                }
                return;
            }
            switch (session.tool()) {
                case BRUSH, ERASER, TERRAIN -> {
                    session.beginStroke();
                    stroking = true;
                    paintAt(cell);
                }
                case RECTANGLE, SELECT -> dragStart = cell;
                case BUCKET -> session.bucketAt(cell[0], cell[1]);
                default -> {
                }
            }
            lastCell = cell;
        }
        if (stroking) {
            if (!ImGui.isMouseDown(0)) {
                stroking = false;
                session.endStroke();
            } else if (cell != null && (lastCell == null || cell[0] != lastCell[0] || cell[1] != lastCell[1])) {
                paintAt(cell);
                lastCell = cell;
            }
        }
        if (dragStart != null) {
            int[] end = cell != null ? cell : lastCell;
            if (end != null) {
                lastCell = end;
            }
            if (session.tool() == MapEditorSession.Tool.SELECT && lastCell != null) {
                session.select(new MapEditorSession.Area(dragStart[0], dragStart[1], lastCell[0], lastCell[1]));
            }
            if (!ImGui.isMouseDown(0)) {
                if (session.tool() == MapEditorSession.Tool.RECTANGLE && lastCell != null) {
                    session.fillArea(new MapEditorSession.Area(dragStart[0], dragStart[1], lastCell[0],
                            lastCell[1]));
                    session.endStroke();
                }
                dragStart = null;
            }
        }
    }

    /** Map pixels (y down, as Tiled stores objects) of a layer to and from screen positions. */
    private ObjectLayerView.Canvas objectCanvas(float originX, float originY) {
        float ppu = resolution.pixelsPerUnit();
        float mapHeightPx = session.document().height() * (float) session.document().tileHeight();
        return new ObjectLayerView.Canvas() {
            @Override
            public float[] screen(String layer, float px, float py) {
                float[] s = shiftOf(layer);
                Vector2 v = camera.worldToScreen(s[0] + px / ppu, s[1] + (mapHeightPx - py) / ppu);
                return new float[] {originX + v.x, originY + v.y};
            }

            @Override
            public float[] map(String layer, float sx, float sy) {
                float[] s = shiftOf(layer);
                Vector2 w = camera.screenToWorld(sx - originX, sy - originY);
                return new float[] {(w.x - s[0]) * ppu, mapHeightPx - (w.y - s[1]) * ppu};
            }

            @Override
            public float zoom() {
                return 1f / (camera.unitsPerPixel() * ppu);
            }
        };
    }

    private void handleObjectInput(ObjectLayerView.Canvas canvas, boolean hovered, boolean active) {
        ImGuiIO io = ImGui.getIO();
        boolean space = ImGui.isKeyDown(ImGuiKey.Space);
        if (hovered && io.getMouseWheel() != 0f) {
            camera.zoomAt(io.getMouseWheel(), io.getMousePosX() - canvasOriginX, io.getMousePosY() - canvasOriginY);
        }
        if (active && (ImGui.isMouseDown(2) || (space && ImGui.isMouseDown(0)))) {
            camera.pan(io.getMouseDeltaX(), io.getMouseDeltaY());
            return;
        }
        objectView.handleInput(canvas, hovered, hovered && ImGui.isMouseClicked(0), space);
    }

    private void paintAt(int[] cell) {
        if (session.tool() == MapEditorSession.Tool.TERRAIN) {
            session.terrainAt(cell[0], cell[1], !ImGui.getIO().getKeyShift());
        } else if (session.tool() == MapEditorSession.Tool.ERASER) {
            session.eraseAt(cell[0], cell[1]);
        } else {
            session.brushAt(cell[0], cell[1]);
        }
    }

    private void drawStatusLine() {
        StringBuilder sb = new StringBuilder();
        sb.append(session.layerPath() == null ? "(no layer)" : session.layerPath());
        if (session.objectLayer() != null) {
            String blocked = session.objectEditBlocked();
            if (blocked != null) {
                sb.append(" [").append(blocked).append(']');
            }
            sb.append(objectView.status());
            ImGui.textDisabled(sb.toString());
            return;
        }
        String blocked = session.paintBlocked();
        if (blocked != null) {
            sb.append(" [").append(blocked).append(']');
        }
        if (hoverCell != null) {
            sb.append("   cell ").append(hoverCell[0]).append(", ").append(hoverCell[1]);
            MapDocument.TileLayerRef ref = session.tileLayer();
            if (ref != null) {
                int gid = session.document().gid(ref, hoverCell[0], hoverCell[1]);
                if (gid != 0) {
                    sb.append("   gid ").append(gid & TilePaint.GID_MASK);
                    if ((gid & ~TilePaint.GID_MASK) != 0) {
                        sb.append(" (flipped)");
                    }
                }
            }
        }
        if (parallaxOff.get()) {
            sb.append("   parallax off");
        }
        ImGui.textDisabled(sb.toString());
    }

    // ================================================================== side panel

    private void drawSide(Host host) {
        if (session.tool() == MapEditorSession.Tool.TERRAIN
                && ImGui.collapsingHeader("Terrain", ImGuiTreeNodeFlags.DefaultOpen)) {
            drawTerrain(host);
        }
        if (RoomView.isRoomMap(session.document()) && ImGui.collapsingHeader("Room", ImGuiTreeNodeFlags.DefaultOpen)) {
            drawRoom();
        }
        if (ImGui.collapsingHeader("Layers", ImGuiTreeNodeFlags.DefaultOpen)) {
            drawLayers(host);
        }
        if (session.objectLayer() != null) {
            if (ImGui.collapsingHeader("Objects", ImGuiTreeNodeFlags.DefaultOpen)) {
                objectView.drawSide(host);
            }
        } else if (ImGui.collapsingHeader("Tileset", ImGuiTreeNodeFlags.DefaultOpen)) {
            drawPalette();
        }
        if (ImGui.collapsingHeader("Draw Order")) {
            drawDrawOrder(host);
        }
        if (ImGui.collapsingHeader("Map Properties")) {
            drawMapProperties();
        }
    }

    // ------------------------------------------------------------------ layers

    private void drawLayers(Host host) {
        MapDocument doc = session.document();
        List<MapDocument.LayerInfo> layers = doc.layers();
        Map<String, List<MapDocument.LayerInfo>> children = new LinkedHashMap<>();
        for (MapDocument.LayerInfo info : layers) {
            children.computeIfAbsent(parentPath(info.path()), k -> new ArrayList<>()).add(info);
        }
        MapDocument.LayerInfo current = null;
        for (MapDocument.LayerInfo info : layers) {
            if (info.path().equals(session.layerPath())) {
                current = info;
            }
        }
        drawLayerButtons(current);
        ImGui.textDisabled("Top of the list is drawn last (as in Tiled). Eye and lock are editor-only.");
        if (ImGui.beginTable("##mapLayers", 3, ImGuiTableFlags.RowBg | ImGuiTableFlags.SizingFixedFit)) {
            ImGui.tableSetupColumn("vis");
            ImGui.tableSetupColumn("lock");
            ImGui.tableSetupColumn("name", imgui.flag.ImGuiTableColumnFlags.WidthStretch);
            drawLayerRows("", children);
            ImGui.endTable();
        }
        if (current != null) {
            drawLayerSettings(current, host);
        }
    }

    // ------------------------------------------------------------------ room (F-074)

    /** The room's problems as the runtime's room reader reports them, for the map as it is now. */
    List<String> roomProblems() {
        MapDocument doc = session.document();
        TileMap map = runtime.map();
        if (doc.version != roomProblemsVersion || map != roomProblemsMap) {
            roomProblemsVersion = doc.version;
            roomProblemsMap = map;
            String file = doc.file().getFileName().toString();
            String id = file.contains(".") ? file.substring(0, file.lastIndexOf('.')) : file;
            try {
                roomProblems = RoomView.problems(doc, map == null ? null : map.tiled(), id);
            } catch (RuntimeException e) {
                roomProblems = List.of(id + ": " + e.getMessage());
            }
        }
        return roomProblems;
    }

    private void drawRoom() {
        MapDocument doc = session.document();
        if (doc.structure != roomInputsVersion) {
            roomInputsVersion = doc.structure;
            for (String name : RoomView.PROPERTIES.keySet()) {
                String v = RoomView.property(doc, name);
                roomInputs.computeIfAbsent(name, k -> new ImString(256)).set(v == null ? "" : v);
            }
        }
        ImGui.textDisabled("Read by the room stitchers (F-040); a room set can override them.");
        ImGui.beginDisabled(readOnly());
        ImGui.pushItemWidth(-90f);
        for (String name : RoomView.PROPERTIES.keySet()) {
            ImString in = roomInputs.get(name);
            String hint = switch (name) {
                case "tags" -> "start, exit, boss, treasure ...";
                case "weight" -> "1";
                case "min" -> "0";
                case "max" -> "no limit";
                default -> "0";
            };
            ImGui.inputTextWithHint(name + "##room", hint, in);
            if (ImGui.isItemDeactivatedAfterEdit()) {
                String value = in.get();
                run(() -> session.setRoomProperty(name, value));
            }
        }
        ImGui.popItemWidth();
        boolean floor = RoomView.emptyIsFloor(doc);
        if (ImGui.checkbox("Cells without a tile are floor (empty = floor)", floor)) {
            run(() -> session.setEmptyIsFloor(!floor));
        }
        ImGui.setItemTooltip("Side-on rooms where no tile is air; otherwise such cells keep the level's cell");
        for (String layer : List.of(RoomView.CONNECTORS, RoomView.CHANCE, RoomView.MARKERS, RoomView.TERRAIN)) {
            if (doc.layer(layer) == null) {
                if (ImGui.smallButton("+ " + layer + "##roomLayer")) {
                    run(() -> session.addRoomLayer(layer));
                }
                ImGui.setItemTooltip(switch (layer) {
                    case RoomView.CONNECTORS -> "The openings: rectangles on the edges with a side (Connector tool)";
                    case RoomView.CHANCE -> "Tiles with a chance property: wall or floor by chance";
                    case RoomView.MARKERS -> "Points for the generator (not spawned)";
                    default -> "Paint terrain with the Terrain brush (F-077)";
                });
                ImGui.sameLine();
            }
        }
        ImGui.newLine();
        ImGui.endDisabled();
        List<String> problems = roomProblems();
        if (problems.isEmpty()) {
            ImGui.textDisabled("No room problems.");
        }
        for (String p : problems) {
            Theme.warning(p);
        }
    }

    private static String parentPath(String path) {
        int i = path.lastIndexOf('/');
        return i < 0 ? "" : path.substring(0, i);
    }

    private void drawLayerRows(String parent, Map<String, List<MapDocument.LayerInfo>> children) {
        List<MapDocument.LayerInfo> list = children.getOrDefault(parent, List.of());
        for (int i = list.size() - 1; i >= 0; i--) {
            MapDocument.LayerInfo info = list.get(i);
            ImGui.tableNextRow();
            ImGui.tableSetColumnIndex(0);
            ImGui.pushID(info.path());
            boolean visible = !session.ownHidden(info.path());
            if (ImGui.checkbox("##vis", visible)) {
                session.setHidden(info.path(), visible);
                drawnKey = null;
            }
            ImGui.setItemTooltip(info.visible() ? "Show in the editor" : "Hidden in the file (visible=\"0\")");
            ImGui.tableSetColumnIndex(1);
            boolean lockedNow = session.ownLocked(info.path());
            if (ImGui.checkbox("##lock", lockedNow)) {
                session.setLocked(info.path(), !lockedNow);
            }
            ImGui.setItemTooltip("Lock against painting and object edits");
            ImGui.tableSetColumnIndex(2);
            String label = "  ".repeat(info.depth()) + info.name() + kindTag(info)
                    + (info.kind() == MapDocument.LayerKind.OBJECTS && session.objectOps().spawnOff(info.path())
                            ? " (not spawned)" : "")
                    + (info.visible() ? "" : " (hidden)");
            if (ImGui.selectable(label, info.path().equals(session.layerPath()))) {
                session.layerPath(info.path());
            }
            if (!readOnly() && ImGui.beginDragDropSource()) {
                ImGui.setDragDropPayload(LAYER_PAYLOAD, info.path());
                ImGui.text("Move " + info.name());
                ImGui.endDragDropSource();
            }
            if (!readOnly() && ImGui.beginDragDropTarget()) {
                String dragged = ImGui.acceptDragDropPayload(LAYER_PAYLOAD, String.class);
                if (dragged != null && !dragged.equals(info.path())) {
                    dropLayer(dragged, info);
                }
                ImGui.endDragDropTarget();
            }
            ImGui.popID();
            if (info.kind() == MapDocument.LayerKind.GROUP) {
                drawLayerRows(info.path(), children);
            }
        }
    }

    private static String kindTag(MapDocument.LayerInfo info) {
        return switch (info.kind()) {
            case TILES -> "";
            case OBJECTS -> "  [objects]";   // "not spawned" is added by the row
            case IMAGE -> "  [image]";
            case GROUP -> "  [group]";
        };
    }

    /** Dropping on a group puts the layer in front inside it; on another layer, just in front of that layer. */
    private void dropLayer(String dragged, MapDocument.LayerInfo target) {
        if (target.path().startsWith(dragged + "/")) {
            return;   // a group onto its own child
        }
        if (target.kind() == MapDocument.LayerKind.GROUP) {
            moveLayer(dragged, target.path(), Integer.MAX_VALUE);
            return;
        }
        String parent = parentPath(target.path());
        List<String> siblings = siblingPaths(parent);
        siblings.remove(dragged);
        moveLayer(dragged, parent, siblings.indexOf(target.path()) + 1);
    }

    private List<String> siblingPaths(String parent) {
        List<String> out = new ArrayList<>();
        for (MapDocument.LayerInfo info : session.document().layers()) {
            if (parentPath(info.path()).equals(parent)) {
                out.add(info.path());
            }
        }
        return out;
    }

    private void moveLayer(String path, String newParent, int index) {
        String name = path.substring(path.lastIndexOf('/') + 1);
        try {
            session.record(session.layerOps().move(path, newParent, index));
            String moved = newParent.isEmpty() ? name : newParent + "/" + name;
            session.renamed(path, moved);
            problem = null;
        } catch (IllegalArgumentException e) {
            problem = e.getMessage();
        }
    }

    private void drawLayerButtons(MapDocument.LayerInfo current) {
        ImGui.beginDisabled(readOnly());
        String parent = current == null ? ""
                : current.kind() == MapDocument.LayerKind.GROUP ? current.path() : parentPath(current.path());
        if (ImGui.smallButton("+ Tiles")) {
            addLayer(parent, "Tile Layer", MapDocument.LayerKind.TILES);
        }
        ImGui.setItemTooltip("Add an empty tile layer in front of the selected one (or inside the selected group)");
        ImGui.sameLine();
        if (ImGui.smallButton("+ Objects")) {
            addLayer(parent, "Object Layer", MapDocument.LayerKind.OBJECTS);
        }
        ImGui.setItemTooltip("Add an empty object layer (F-074)");
        ImGui.sameLine();
        if (ImGui.smallButton("+ Group")) {
            addLayer(parent, "Group", MapDocument.LayerKind.GROUP);
        }
        ImGui.sameLine();
        ImGui.beginDisabled(current == null || current.kind() != MapDocument.LayerKind.TILES);
        if (ImGui.smallButton("Duplicate")) {
            run(() -> session.record(session.layerOps().duplicate(current.path())));
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        ImGui.beginDisabled(current == null);
        if (ImGui.smallButton("Remove")) {
            run(() -> {
                session.record(session.layerOps().remove(current.path()));
                List<MapDocument.TileLayerRef> tiles = session.document().tileLayers();
                session.layerPath(tiles.isEmpty() ? null : tiles.get(0).path());
            });
        }
        ImGui.sameLine();
        if (ImGui.arrowButton("##layerUp", imgui.flag.ImGuiDir.Up)) {
            shiftLayer(current, 1);
        }
        ImGui.setItemTooltip("Move up (drawn later)");
        ImGui.sameLine();
        if (ImGui.arrowButton("##layerDown", imgui.flag.ImGuiDir.Down)) {
            shiftLayer(current, -1);
        }
        ImGui.setItemTooltip("Move down (drawn earlier)");
        ImGui.sameLine();
        ImGui.beginDisabled(current == null || current.depth() == 0);
        if (ImGui.smallButton("Out")) {
            String group = parentPath(current.path());
            List<String> outer = siblingPaths(parentPath(group));
            moveLayer(current.path(), parentPath(group), outer.indexOf(group) + 1);
        }
        ImGui.setItemTooltip("Move out of its group, just in front of the group");
        ImGui.endDisabled();
        ImGui.endDisabled();
        if (ImGui.smallButton("Re-autotile...")) {
            openReautotile(current);
        }
        ImGui.setItemTooltip("Paint a layer from a terrain layer with a bitmask table or Wang set, as the game's"
                + " TerrainPainter.autotile does (one undo step)");
        ImGui.endDisabled();
    }

    private void addLayer(String parent, String baseName, MapDocument.LayerKind kind) {
        run(() -> {
            MapDocument doc = session.document();
            Object container = parent.isEmpty() ? doc.root() : doc.layer(parent);
            String name = session.layerOps().uniqueName(container, baseName);
            List<String> siblings = siblingPaths(parent);
            String current = session.layerPath();
            int index = current != null && siblings.contains(current) ? siblings.indexOf(current) + 1
                    : siblings.size();
            session.record(session.layerOps().add(parent, index, name, kind));
            session.layerPath(parent.isEmpty() ? name : parent + "/" + name);
        });
    }

    private void shiftLayer(MapDocument.LayerInfo current, int by) {
        String parent = parentPath(current.path());
        List<String> siblings = siblingPaths(parent);
        int i = siblings.indexOf(current.path());
        int target = i + by;
        if (target < 0 || target >= siblings.size()) {
            return;
        }
        moveLayer(current.path(), parent, target);
    }

    private void drawLayerSettings(MapDocument.LayerInfo info, Host host) {
        MapDocument doc = session.document();
        if (!info.path().equals(inputsFor) || doc.structure != inputsStructure) {
            inputsFor = info.path();
            inputsStructure = doc.structure;
            renameInput.set(info.name());
            renderLayerInput.set(info.renderLayer() == null ? "" : info.renderLayer());
            parallaxInput[0] = info.parallaxX();
            parallaxInput[1] = info.parallaxY();
            offsetInput[0] = info.offsetX();
            offsetInput[1] = info.offsetY();
            opacityInput[0] = info.opacity();
            tintInput.set(info.tint() == null ? "" : info.tint());
        }
        ImGui.separator();
        ImGui.text("Layer: " + info.path());
        ImGui.beginDisabled(readOnly());
        ImGui.pushItemWidth(-90f);
        ImGui.inputText("Name", renameInput);
        if (ImGui.isItemDeactivatedAfterEdit() && !renameInput.get().equals(info.name())) {
            String newName = renameInput.get().trim();
            run(() -> {
                session.record(session.layerOps().rename(info.path(), newName));
                String parent = parentPath(info.path());
                session.renamed(info.path(), parent.isEmpty() ? newName : parent + "/" + newName);
            });
        }
        boolean drawable = info.kind() != MapDocument.LayerKind.OBJECTS;
        if (!drawable) {
            boolean spawn = !session.objectOps().spawnOff(info.path());
            if (ImGui.checkbox("Spawn objects", spawn)) {
                run(() -> session.record(session.objectOps().setSpawnOff(info.path(), spawn)));
            }
            ImGui.setItemTooltip("Off writes spawn = false: MapSpawner skips the layer (markers, rooms, notes)");
        }
        if (drawable) {
            drawRenderLayer(info, host);
            ImGui.inputFloat2("Parallax", parallaxInput, "%.3g");
            if (ImGui.isItemDeactivatedAfterEdit()) {
                setParallax(info, parallaxInput[0], parallaxInput[1]);
            }
            for (float preset : new float[] {1f, 0.5f, 0.25f, 0f}) {
                if (ImGui.smallButton(LayerOps.format(preset) + "##parallax")) {
                    setParallax(info, preset, preset);
                }
                ImGui.sameLine();
            }
            ImGui.textDisabled("1 = moves with the camera, 0 = fixed");
            if (info.effectiveParallaxX() != info.parallaxX() || info.effectiveParallaxY() != info.parallaxY()) {
                ImGui.textDisabled("With its groups: " + LayerOps.format(info.effectiveParallaxX()) + ", "
                        + LayerOps.format(info.effectiveParallaxY()));
            }
        }
        ImGui.inputFloat2("Offset", offsetInput, "%.3g");
        if (ImGui.isItemDeactivatedAfterEdit()) {
            run(() -> session.record(session.layerOps().setOffset(info.path(), offsetInput[0], offsetInput[1])));
        }
        ImGui.sliderFloat("Opacity", opacityInput, 0f, 1f, "%.2f");
        if (ImGui.isItemDeactivatedAfterEdit()) {
            run(() -> session.record(session.layerOps().setOpacity(info.path(), opacityInput[0])));
        }
        ImGui.inputTextWithHint("Tint", "#rrggbb (none)", tintInput);
        if (ImGui.isItemDeactivatedAfterEdit()) {
            String tint = tintInput.get().trim();
            run(() -> session.record(session.layerOps().setTint(info.path(), tint.isEmpty() ? null : tint)));
        }
        ImGui.popItemWidth();
        ImGui.endDisabled();
    }

    private void setParallax(MapDocument.LayerInfo info, float x, float y) {
        run(() -> session.record(session.layerOps().setParallax(info.path(), x, y)));
    }

    private void drawRenderLayer(MapDocument.LayerInfo info, Host host) {
        MapDocument doc = session.document();
        Object layer = doc.layer(info.path());
        String inherited = layer == null ? MapDocument.DEFAULT_RENDER_LAYER
                : session.layerOps().inheritedRenderLayer(layer);
        String preview = info.renderLayer() != null ? info.renderLayer() : inherited + " (inherited)";
        if (ImGui.beginCombo("Render layer", preview)) {
            if (ImGui.selectable(inherited + " (inherited)", info.renderLayer() == null)) {
                run(() -> session.record(session.layerOps().setRenderLayer(info.path(), null)));
            }
            for (String name : renderLayerChoices(host)) {
                if (ImGui.selectable(name, name.equals(info.renderLayer())) && !name.equals(info.renderLayer())) {
                    run(() -> session.record(session.layerOps().setRenderLayer(info.path(), name)));
                }
            }
            ImGui.endCombo();
        }
        ImGui.setItemTooltip("F-009: the layer is drawn before the sprites of this render layer");
        if (info.renderLayer() == null && !inherited.equals(MapDocument.DEFAULT_RENDER_LAYER)) {
            ImGui.textDisabled("Inherited from group: " + inherited);
        }
        ImGui.inputTextWithHint("##renderLayerText", "other render layer name", renderLayerInput);
        if (ImGui.isItemDeactivatedAfterEdit()) {
            String value = renderLayerInput.get().trim();
            run(() -> session.record(session.layerOps().setRenderLayer(info.path(), value.isEmpty() ? null : value)));
        }
    }

    /** Names used in the map and the game's scenes, plus {@code world}. */
    private List<String> renderLayerChoices(Host host) {
        Set<String> names = new LinkedHashSet<>();
        for (MapDocument.LayerInfo info : session.document().layers()) {
            if (info.renderLayer() != null) {
                names.add(info.renderLayer());
            }
        }
        names.add(MapDocument.DEFAULT_RENDER_LAYER);
        names.addAll(host.sceneRenderLayers());
        return new ArrayList<>(names);
    }

    private void run(Runnable edit) {
        if (readOnly()) {
            return;
        }
        try {
            edit.run();
            problem = null;
        } catch (IllegalArgumentException | IllegalStateException e) {
            problem = e.getMessage();
        }
    }

    // ------------------------------------------------------------------ palette

    // ------------------------------------------------------------------ terrain brush and Re-autotile (F-057)

    private void drawTerrain(Host host) {
        String preview = terrainTablePath == null ? "(pick a bitmask table)"
                : terrainTablePath.getFileName().toString();
        ImGui.setNextItemWidth(-1f);
        if (ImGui.beginCombo("##terrainTable", preview)) {
            if (ImGui.isWindowAppearing()) {
                tables = host.autotileTables();
            }
            for (Path t : tables) {
                if (ImGui.selectable(t.getFileName().toString(), t.equals(terrainTablePath))) {
                    terrainTablePath = t;
                    terrainTable = null;
                    terrainProblem = null;
                    try {
                        terrainTable = dev.ember2d.editor.autotile.AutotileTableDocument.load(t);
                        terrainTileset = tilesetIndexFor(host.autotileTileset(t));
                    } catch (IOException | RuntimeException e) {
                        terrainProblem = e.getMessage();
                    }
                    terrainChanged = true;
                }
            }
            if (tables.isEmpty()) {
                ImGui.textDisabled("The game has no *.autotile.json tables (File > New Autotile Table...).");
            }
            ImGui.endCombo();
        }
        if (terrainTable != null) {
            if (tilesetCombo("##terrainTileset", terrainTileset, i -> terrainTileset = i)) {
                terrainChanged = true;
            }
            List<String> refused = terrainTable.problems();
            if (!refused.isEmpty()) {
                terrainProblem = "The game will refuse this table: " + String.join("; ", refused);
            } else if (terrainTileset >= 0 && (terrainChanged || session.terrainBrush() == null)) {
                try {
                    session.terrainTable(terrainTable, session.document().tilesets().get(terrainTileset).firstGid());
                    terrainProblem = null;
                } catch (RuntimeException e) {
                    terrainProblem = e.getMessage();
                }
                terrainChanged = false;
            }
        }
        if (terrainProblem != null) {
            Theme.error(terrainProblem);
        } else if (terrainTable != null && terrainTileset < 0) {
            Theme.warning("Pick the tileset the table's ids refer to.");
        } else if (session.terrainBrush() != null) {
            ImGui.textDisabled("Terrain \"" + terrainTable.terrain() + "\" on " + session.layerPath()
                    + ". Drag: on; Shift+drag: off.");
        } else {
            ImGui.textDisabled("Pick a bitmask table; edit tables in File > Open Autotile Table.");
        }
    }

    /** The index of the map tileset whose file is {@code tsx}, or -1. */
    private int tilesetIndexFor(Path tsx) {
        List<MapDocument.Tileset> tilesets = session.document().tilesets();
        for (int i = 0; tsx != null && i < tilesets.size(); i++) {
            Path f = tilesets.get(i).file();
            if (f != null && f.toAbsolutePath().normalize().equals(tsx.toAbsolutePath().normalize())) {
                return i;
            }
        }
        return -1;
    }

    /** A combo of the map's tilesets; returns whether the choice changed. */
    private boolean tilesetCombo(String id, int current, java.util.function.IntConsumer chosen) {
        List<MapDocument.Tileset> tilesets = session.document().tilesets();
        String preview = current >= 0 && current < tilesets.size() ? tilesetLabel(tilesets.get(current))
                : "(pick the map tileset)";
        boolean changed = false;
        ImGui.setNextItemWidth(-1f);
        if (ImGui.beginCombo(id, preview)) {
            for (int i = 0; i < tilesets.size(); i++) {
                if (ImGui.selectable(tilesetLabel(tilesets.get(i)) + "##ts" + i, i == current)) {
                    chosen.accept(i);
                    changed = true;
                }
            }
            ImGui.endCombo();
        }
        return changed;
    }

    private static String tilesetLabel(MapDocument.Tileset ts) {
        return ts.name() + (ts.file() != null ? " (" + ts.file().getFileName() + ")" : "") + ", first gid "
                + ts.firstGid();
    }

    private void openReautotile(MapDocument.LayerInfo current) {
        List<MapDocument.TileLayerRef> layers = session.document().tileLayers();
        String terrain = null;
        for (MapDocument.TileLayerRef ref : layers) {
            if (ref.path().equals("terrain") || ref.path().endsWith("/terrain")) {
                terrain = ref.path();
            }
        }
        reTerrainLayer.set(terrain != null ? terrain : current != null ? current.path() : "");
        String out = current != null && current.kind() == MapDocument.LayerKind.TILES
                && !current.path().equals(reTerrainLayer.get()) ? current.path() : "ground";
        reOutLayer.set(out);
        reProblem = null;
        reautotileRequested = true;
    }

    private void drawReautotile(Host host) {
        String title = "Re-autotile##" + file();
        if (reautotileRequested) {
            ImGui.openPopup(title);
            reautotileRequested = false;
            tables = host.autotileTables();
        }
        if (!ImGui.beginPopupModal(title)) {
            return;
        }
        MapDocument doc = session.document();
        ImGui.pushItemWidth(300f);
        if (ImGui.beginCombo("Terrain layer", reTerrainLayer.get())) {
            for (MapDocument.TileLayerRef ref : doc.tileLayers()) {
                if (ImGui.selectable(ref.path(), ref.path().equals(reTerrainLayer.get()))) {
                    reTerrainLayer.set(ref.path());
                }
            }
            ImGui.endCombo();
        }
        ImGui.setItemTooltip("Each tile's 'terrain' property names its terrain (as the game's autotile reads it)");
        ImGui.inputText("Output layer", reOutLayer);
        ImGui.setItemTooltip("A tile layer; created after the terrain layer when missing");
        ImGui.radioButton("Bitmask table", reSource, 0);
        ImGui.sameLine();
        ImGui.radioButton("Wang set", reSource, 1);
        TerrainPainterChoice choice = null;
        if (reSource.get() == 0) {
            if (ImGui.beginCombo("Table", reTable == null ? "(pick)" : reTable.getFileName().toString())) {
                for (Path t : tables) {
                    if (ImGui.selectable(t.getFileName().toString(), t.equals(reTable))) {
                        reTable = t;
                        reTableTileset = tilesetIndexFor(host.autotileTileset(t));
                    }
                }
                ImGui.endCombo();
            }
            ImGui.text("Tileset");
            tilesetCombo("##reTableTileset", reTableTileset, i -> reTableTileset = i);
            if (reTable != null && reTableTileset >= 0) {
                choice = new TerrainPainterChoice(reTable, null, doc.tilesets().get(reTableTileset));
            }
        } else {
            ImGui.text("Tileset (TSX with Wang sets)");
            if (tilesetCombo("##reWangTileset", reWangTileset, i -> reWangTileset = i)) {
                reWangSet = null;
            }
            MapDocument.Tileset ts = reWangTileset >= 0 && reWangTileset < doc.tilesets().size()
                    ? doc.tilesets().get(reWangTileset) : null;
            List<String> sets = ts == null || ts.file() == null ? List.of() : Reautotile.wangSets(ts.file());
            if (ImGui.beginCombo("Wang set", reWangSet == null ? "(pick)" : reWangSet)) {
                for (String w : sets) {
                    if (ImGui.selectable(w, w.equals(reWangSet))) {
                        reWangSet = w;
                    }
                }
                if (sets.isEmpty()) {
                    ImGui.textDisabled("This tileset has no Wang sets (or is embedded in the map).");
                }
                ImGui.endCombo();
            }
            if (ts != null && reWangSet != null) {
                choice = new TerrainPainterChoice(null, reWangSet, ts);
            }
        }
        ImGui.inputInt("Seed", reSeed);
        ImGui.popItemWidth();
        if (reProblem != null) {
            Theme.error(reProblem);
        }
        ImGui.beginDisabled(choice == null || readOnly());
        if (ImGui.button("Re-autotile")) {
            reProblem = runReautotile(choice);
            if (reProblem == null) {
                ImGui.closeCurrentPopup();
            }
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        if (ImGui.button("Cancel")) {
            ImGui.closeCurrentPopup();
        }
        ImGui.endPopup();
    }

    /** The painter picked in the Re-autotile dialog: a table file, or a Wang set of a tileset. */
    private record TerrainPainterChoice(Path table, String wangSet, MapDocument.Tileset tileset) {
    }

    private String runReautotile(TerrainPainterChoice choice) {
        dev.ember2d.kit.procgen.paint.TerrainPainter painter;
        try {
            if (choice.table() != null) {
                dev.ember2d.editor.autotile.AutotileTableDocument t =
                        dev.ember2d.editor.autotile.AutotileTableDocument.load(choice.table());
                painter = t.painter();
                if (painter == null) {
                    return "The game will refuse this table: " + String.join("; ", t.problems());
                }
            } else {
                painter = dev.ember2d.kit.procgen.paint.TerrainPainter.fromWangSet(
                        java.nio.file.Files.readString(choice.tileset().file()), choice.wangSet(),
                        choice.tileset().file().getFileName().toString());
            }
            session.record(Reautotile.run(session.document(), reTerrainLayer.get(), reOutLayer.get().trim(), painter,
                    choice.tileset().firstGid(), reSeed.get()));
            return null;
        } catch (IOException | RuntimeException e) {
            return e.getMessage();
        }
    }

    private void drawPalette() {
        MapDocument doc = session.document();
        List<MapDocument.Tileset> tilesets = doc.tilesets();
        if (tilesets.isEmpty()) {
            ImGui.textDisabled("The map has no tilesets.");
            return;
        }
        paletteTileset = Math.min(paletteTileset, tilesets.size() - 1);
        MapDocument.Tileset ts = tilesets.get(paletteTileset);
        if (ImGui.radioButton("Paint##paletteMode", !shapesMode)) {
            shapesMode = false;
        }
        ImGui.sameLine();
        if (ImGui.radioButton("Tile Shapes##paletteMode", shapesMode)) {
            shapesMode = true;
            if (selectedTile >= 0 && selectedTile < ts.tileCount()) {
                shapeTool().open(ts, selectedTile);
            }
        }
        ImGui.setItemTooltip("Draw collision, occluder and nav shapes on a tile (saved into the tileset)");
        ImGui.setNextItemWidth(-60f);
        if (ImGui.beginCombo("##tileset", ts.name() + (ts.file() != null ? " (" + ts.file().getFileName() + ")" : ""))) {
            for (int i = 0; i < tilesets.size(); i++) {
                if (ImGui.selectable(tilesets.get(i).name() + "##ts" + i, i == paletteTileset)) {
                    paletteTileset = i;
                    selectedTile = -1;
                }
            }
            ImGui.endCombo();
        }
        ImGui.sameLine();
        ImGui.setNextItemWidth(50f);
        ImFloat zoom = new ImFloat(paletteZoom);
        if (ImGui.inputFloat("##paletteZoom", zoom, 0f, 0f, "x%.1f")) {
            paletteZoom = Math.max(0.5f, Math.min(8f, zoom.get()));
        }
        int columns = ts.columns() > 0 ? ts.columns() : 8;
        int rows = (ts.tileCount() + columns - 1) / columns;
        float cell = Math.max(4f, ts.tileWidth() * paletteZoom);
        float cellH = Math.max(4f, ts.tileHeight() * paletteZoom);
        float areaH = Math.min(rows * cellH, 260f);
        if (ImGui.beginChild("##palette", 0f, areaH + 6f, false, imgui.flag.ImGuiWindowFlags.HorizontalScrollbar)) {
            float ox = ImGui.getCursorScreenPosX();
            float oy = ImGui.getCursorScreenPosY();
            ImGui.invisibleButton("##paletteArea", Math.max(1f, columns * cell), Math.max(1f, rows * cellH));
            ImDrawList draw = ImGui.getWindowDrawList();
            for (int local = 0; local < ts.tileCount(); local++) {
                TiledMapTile tile = runtime.tile(ts.firstGid() + local);
                float x = ox + (local % columns) * cell;
                float y = oy + (local / columns) * cellH;
                if (tile != null && tile.getTextureRegion() != null) {
                    TextureRegion r = tile.getTextureRegion();
                    draw.addImage(r.getTexture().getTextureObjectHandle(), x, y, x + cell, y + cellH, r.getU(),
                            r.getV(), r.getU2(), r.getV2());
                }
                if (TilesetProperties.flag(doc, ts, local, TilesetProperties.SOLID)) {
                    draw.addRectFilled(x, y, x + cell, y + cellH, COLOR_SOLID);
                } else if (TilesetProperties.flag(doc, ts, local, TilesetProperties.ONE_WAY)) {
                    draw.addRectFilled(x, y, x + cell, y + Math.max(2f, cellH * 0.15f), COLOR_ONE_WAY);
                }
            }
            if (shapesMode) {
                drawPaletteShapes(draw, doc, ts, ox, oy, cell, cellH, columns);
            }
            if (shapesMode && ImGui.isItemHovered() && ImGui.isMouseClicked(0)) {
                int[] c = paletteCell(ox, oy, cell, cellH, columns, rows);
                int local = c[1] * columns + c[0];
                if (local < ts.tileCount()) {
                    selectedTile = local;
                    shapeTool().open(ts, local);
                }
            } else if (ImGui.isItemHovered() && ImGui.isMouseClicked(0)) {
                paletteDrag = paletteCell(ox, oy, cell, cellH, columns, rows);
                paletteEnd = paletteDrag;
            }
            if (paletteDrag != null) {
                paletteEnd = paletteCell(ox, oy, cell, cellH, columns, rows);
                if (!ImGui.isMouseDown(0)) {
                    session.brushFromTileset(ts, paletteDrag[0], paletteDrag[1], paletteEnd[0], paletteEnd[1]);
                    selectedTile = Math.min(paletteDrag[1], paletteEnd[1]) * columns
                            + Math.min(paletteDrag[0], paletteEnd[0]);
                    if (session.tool() != MapEditorSession.Tool.RECTANGLE
                            && session.tool() != MapEditorSession.Tool.BUCKET) {
                        session.tool(MapEditorSession.Tool.BRUSH);
                    }
                    paletteDrag = null;
                }
            }
            int[] a = paletteDrag;
            int[] b = paletteEnd;
            if (a != null && b != null) {
                draw.addRect(ox + Math.min(a[0], b[0]) * cell, oy + Math.min(a[1], b[1]) * cellH,
                        ox + (Math.max(a[0], b[0]) + 1) * cell, oy + (Math.max(a[1], b[1]) + 1) * cellH,
                        COLOR_PALETTE_SELECTION, 0f, 0, 2f);
            } else if (selectedTile >= 0 && selectedTile < ts.tileCount()) {
                float x = ox + (selectedTile % columns) * cell;
                float y = oy + (selectedTile / columns) * cellH;
                draw.addRect(x, y, x + cell, y + cellH, COLOR_PALETTE_SELECTION, 0f, 0, 2f);
            }
        }
        ImGui.endChild();
        if (shapesMode) {
            TileShapeTool tool = shapeTool();
            if (tool.tileset() != null && tool.tileset().firstGid() != ts.firstGid()) {
                tool.open(ts, -1);
            }
            TiledMapTile tile = tool.tile() >= 0 ? runtime.tile(ts.firstGid() + tool.tile()) : null;
            tool.draw(tile == null ? null : tile.getTextureRegion(), readOnly());
        } else if (selectedTile >= 0 && selectedTile < ts.tileCount()) {
            drawTileProperties(ts, selectedTile);
        } else {
            ImGui.textDisabled("Click a tile (or drag over several) to paint with it.");
        }
    }

    /** Tile Shapes mode: each tile's shapes outlined on the palette, coloured by use. */
    private void drawPaletteShapes(ImDrawList draw, MapDocument doc, MapDocument.Tileset ts, float ox, float oy,
            float cell, float cellH, int columns) {
        if (paletteShapesVersion != doc.version || !ts.equals(paletteShapesTileset)) {
            paletteShapes = TileShapeDocument.all(doc, ts);
            paletteShapesVersion = doc.version;
            paletteShapesTileset = ts;
        }
        float sx = cell / ts.tileWidth();
        float sy = cellH / ts.tileHeight();
        for (Map.Entry<Integer, List<TileShapeDocument.Shape>> e : paletteShapes.entrySet()) {
            int local = e.getKey();
            if (local < 0 || local >= ts.tileCount()) {
                continue;
            }
            float x = ox + (local % columns) * cell;
            float y = oy + (local / columns) * cellH;
            for (TileShapeDocument.Shape s : e.getValue()) {
                if (s.kind() == TileShapeDocument.Kind.OTHER) {
                    continue;
                }
                float[] pts = TileShapeOverlay.outline(s);
                int n = pts.length / 2;
                int color = TileShapeTool.colorOf(s.uses());
                for (int i = 0; i < n; i++) {
                    if (s.kind() == TileShapeDocument.Kind.POLYLINE && i == n - 1) {
                        break;
                    }
                    int j = (i + 1) % n;
                    draw.addLine(x + pts[i * 2] * sx, y + pts[i * 2 + 1] * sy, x + pts[j * 2] * sx,
                            y + pts[j * 2 + 1] * sy, color, 1f);
                }
            }
        }
    }

    private static int[] paletteCell(float ox, float oy, float cell, float cellH, int columns, int rows) {
        ImGuiIO io = ImGui.getIO();
        int c = (int) Math.floor((io.getMousePosX() - ox) / cell);
        int r = (int) Math.floor((io.getMousePosY() - oy) / cellH);
        return new int[] {Math.max(0, Math.min(columns - 1, c)), Math.max(0, Math.min(rows - 1, r))};
    }

    private void drawTileProperties(MapDocument.Tileset ts, int local) {
        MapDocument doc = session.document();
        ImGui.text("Tile " + local + (ts.file() != null ? " in " + ts.file().getFileName() : " (embedded tileset)"));
        ImGui.beginDisabled(readOnly());
        for (String flag : List.of(TilesetProperties.SOLID, TilesetProperties.ONE_WAY)) {
            boolean value = TilesetProperties.flag(doc, ts, local, flag);
            if (ImGui.checkbox(flag + "##flag", value)) {
                run(() -> session.record(TilesetProperties.setFlag(doc, ts, local, flag, !value)));
            }
            ImGui.sameLine();
        }
        ImGui.newLine();
        ImGui.endDisabled();
        List<TilesetProperties.Frame> frames = TilesetProperties.animation(doc, ts, local);
        if (!frames.isEmpty()) {
            StringBuilder sb = new StringBuilder("Animation: ");
            for (int i = 0; i < frames.size(); i++) {
                TilesetProperties.Frame f = frames.get(i);
                sb.append(i == 0 ? "" : ", ").append(f.tileId()).append(" (").append(f.duration()).append(" ms)");
            }
            ImGui.textWrapped(sb.toString());
        }
        Map<String, String> props = TilesetProperties.properties(doc, ts, local);
        boolean other = false;
        for (Map.Entry<String, String> e : props.entrySet()) {
            if (!e.getKey().equals(TilesetProperties.SOLID) && !e.getKey().equals(TilesetProperties.ONE_WAY)) {
                if (!other) {
                    ImGui.textDisabled("Other properties (edit in Tiled):");
                    other = true;
                }
                ImGui.bulletText(e.getKey() + " = " + e.getValue());
            }
        }
    }

    // ------------------------------------------------------------------ draw order

    private void drawDrawOrder(Host host) {
        ImGui.textDisabled("Assumed order: the map's render layers in Tiled order, then world, then the scenes'.");
        ImGui.textDisabled("The game's real order is set by renderer.setLayers(...) in code.");
        Map<String, MapDocument.LayerInfo> byPath = new LinkedHashMap<>();
        for (MapDocument.LayerInfo info : session.document().layers()) {
            byPath.put(info.path(), info);
        }
        for (DrawOrder.DrawOrderEntry entry : DrawOrder.of(session.document(), renderLayerNames(host))) {
            ImGui.text(entry.renderLayer());
            for (String path : entry.mapLayers()) {
                MapDocument.LayerInfo info = byPath.get(path);
                String parallax = info == null ? "" : info.effectiveParallaxX() == 1f && info.effectiveParallaxY() == 1f
                        ? "" : "  (parallax " + LayerOps.format(info.effectiveParallaxX()) + ", "
                                + LayerOps.format(info.effectiveParallaxY()) + ")";
                ImGui.bulletText(path + parallax);
            }
            if (entry.sprites()) {
                ImGui.bulletText("(sprites)");
            }
        }
    }

    // ------------------------------------------------------------------ map properties

    private static final String[] PROPERTY_TYPES = {"string", "bool", "int", "float"};

    private void drawMapProperties() {
        MapDocument doc = session.document();
        ImGui.text("Size: " + doc.width() + " x " + doc.height() + " tiles");
        ImGui.text("Tile size: " + doc.tileWidth() + " x " + doc.tileHeight() + " px (read-only)");
        ImGui.beginDisabled(readOnly());
        ImGui.setNextItemWidth(90f);
        ImGui.inputInt("Width##resize", resizeWidth);
        ImGui.setNextItemWidth(90f);
        ImGui.inputInt("Height##resize", resizeHeight);
        ImGui.text("Anchor (where the old tiles stay):");
        for (int i = 0; i < 9; i++) {
            if (i % 3 != 0) {
                ImGui.sameLine();
            }
            if (ImGui.radioButton("##anchor" + i, anchor == i)) {
                anchor = i;
            }
        }
        if (ImGui.button("Resize")) {
            float ax = (anchor % 3) / 2f;
            float ay = (anchor / 3) / 2f;
            run(() -> session.record(session.mapOps().resize(resizeWidth.get(), resizeHeight.get(), ax, ay)));
        }
        ImGui.separator();
        ImGui.text("Custom properties");
        Map<String, String> props = MapDocument.properties(doc.root());
        if (ImGui.beginTable("##mapProps", 4, ImGuiTableFlags.Borders | ImGuiTableFlags.SizingStretchProp)) {
            for (Map.Entry<String, String> e : props.entrySet()) {
                String type = MapDocument.propertyType(doc.root(), e.getKey());
                ImGui.tableNextRow();
                ImGui.tableSetColumnIndex(0);
                ImGui.text(e.getKey());
                ImGui.tableSetColumnIndex(1);
                ImGui.textDisabled(type);
                ImGui.tableSetColumnIndex(2);
                ImGui.pushID(e.getKey());
                boolean editable = List.of(PROPERTY_TYPES).contains(type);
                if (editable) {
                    ImString value = new ImString(e.getValue() == null ? "" : e.getValue(), 256);
                    ImGui.setNextItemWidth(-1f);
                    ImGui.inputText("##value", value);
                    if (ImGui.isItemDeactivatedAfterEdit()) {
                        String v = value.get();
                        run(() -> session.record(session.mapOps().setProperty(e.getKey(), type, v)));
                    }
                } else {
                    ImGui.textDisabled(e.getValue() + " (edit in Tiled)");
                }
                ImGui.tableSetColumnIndex(3);
                if (ImGui.smallButton("x")) {
                    run(() -> session.record(session.mapOps().setProperty(e.getKey(), type, null)));
                }
                ImGui.popID();
            }
            ImGui.endTable();
        }
        ImGui.setNextItemWidth(90f);
        ImGui.inputTextWithHint("##propName", "name", propName);
        ImGui.sameLine();
        ImGui.setNextItemWidth(70f);
        ImGui.combo("##propType", propType, PROPERTY_TYPES);
        ImGui.sameLine();
        ImGui.setNextItemWidth(80f);
        ImGui.inputTextWithHint("##propValue", "value", propValue);
        ImGui.sameLine();
        if (ImGui.smallButton("Add")) {
            String name = propName.get().trim();
            String type = PROPERTY_TYPES[propType.get()];
            String value = propValue.get();
            run(() -> {
                session.record(session.mapOps().setProperty(name, type, value));
                propName.set("");
                propValue.set("");
            });
        }
        ImGui.endDisabled();
    }

    // ================================================================== lifetime

    @Override
    public void dispose() {
        runtime.dispose();
        rendererMap = null;
        mapRenderer = null;
        if (materials != null) {
            materials.dispose();
            materials = null;
        }
        renderer = null;
        if (frameBuffer != null) {
            frameBuffer.dispose();
            frameBuffer = null;
        }
        if (batch != null) {
            batch.dispose();
            batch = null;
        }
    }

    /** ImGui's packed colour (ABGR). */
    static int color(float r, float g, float b, float a) {
        return (Math.round(a * 255f) << 24) | (Math.round(b * 255f) << 16) | (Math.round(g * 255f) << 8)
                | Math.round(r * 255f);
    }

    /** Game time for animated tiles: still unless "Animate" is on, then real time. */
    private static final class AnimationTime implements Time {
        private double elapsed;
        private long last;

        void tick(boolean running) {
            long now = System.nanoTime();
            if (running && last != 0L) {
                elapsed += (now - last) / 1e9;
            }
            last = now;
        }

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
            return 0f;
        }

        @Override
        public double elapsed() {
            return elapsed;
        }

        @Override
        public double unscaledElapsed() {
            return elapsed;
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
}
