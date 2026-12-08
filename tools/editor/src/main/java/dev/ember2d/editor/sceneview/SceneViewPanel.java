package dev.ember2d.editor.sceneview;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureAtlas;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.maps.MapGroupLayer;
import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.MapLayers;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Disposable;
import dev.ember2d.assets.FolderAssets;
import dev.ember2d.core.Time;
import dev.ember2d.editor.project.PreviewResolution;
import dev.ember2d.editor.scene.ComponentSchemaDocument;
import dev.ember2d.editor.scene.EcsSceneDocument;
import dev.ember2d.editor.scene.ScenePicker;
import dev.ember2d.editor.scene.SceneSettingsDocument;
import dev.ember2d.editor.ui.Theme;
import dev.ember2d.render.MaterialLibrary;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.TileMapRenderer;
import imgui.ImDrawList;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.flag.ImGuiButtonFlags;
import imgui.flag.ImGuiKey;
import imgui.type.ImBoolean;
import imgui.type.ImFloat;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The Scene View (F-050): the open scene drawn with the runtime's own map renderer and the sprite and text drawing
 * rules of {@code SpriteRenderSystem} and {@code TextRenderer}, into a frame buffer shown in an ImGui window. The view
 * has its own camera (pan, zoom); parallax layers sit where the game camera would put them. Clicking selects an
 * entity and dragging moves it. Overlays (camera frame, bounds, grid, markers, selection) are drawn by ImGui on top.
 * Owns every GL resource it creates and frees them in {@link #close()} and {@link #dispose()}.
 */
public final class SceneViewPanel implements Disposable {

    /** What the panel asks of the editor. */
    public interface Host {
        /** Selects an entity, or clears the selection for null. */
        void select(String entityId);

        /** Moves an entity: called every frame of a drag; one drag is one undo step. */
        void move(String entityId, float x, float y);

        /** The user changed the preview resolution; the editor remembers it for the game. */
        void resolutionChanged(PreviewResolution resolution);
    }

    private static final float MARKER_PIXELS = 14f;
    private static final int COLOR_FRAME = color(1f, 1f, 1f, 0.75f);
    private static final int COLOR_BOUNDS = color(0.95f, 0.76f, 0.31f, 0.9f);
    private static final int COLOR_GRID = color(1f, 1f, 1f, 0.08f);
    private static final int COLOR_MARKER = color(0.56f, 0.88f, 0.68f, 0.95f);
    private static final int COLOR_SELECTION = color(0.94f, 0.48f, 0.23f, 1f);
    private static final int COLOR_TEXT = color(1f, 1f, 1f, 0.85f);
    private static final Time STILL = new StillTime();

    private final SceneViewCamera camera = new SceneViewCamera();
    private final ImBoolean showFrame = new ImBoolean(true);
    private final ImBoolean showBounds = new ImBoolean(true);
    private final ImBoolean showGrid = new ImBoolean(false);
    private final ImBoolean showMarkers = new ImBoolean(true);
    private final int[] resolutionInput = new int[2];
    private final ImFloat ppuInput = new ImFloat();
    private final GlyphLayout layout = new GlyphLayout();

    private Path assetsDir;
    private PreviewResolution resolution = PreviewResolution.DEFAULT;
    private boolean homePending = true;

    // scene state, rebuilt when the document or schema changes
    private EcsSceneDocument builtDocument;
    private ComponentSchemaDocument builtSchema;
    private List<PreviewSceneBuilder.PreviewItem> items = List.of();
    private List<String> itemProblems = List.of();
    private List<ScenePicker.Target> targets = List.of();

    // assets, reloaded when the needed IDs change or on Refresh
    private boolean reloadRequested = true;
    private String loadedMapId;
    private List<String> loadedIds;
    private float loadedPpu;
    private FolderAssets assets;
    private TileMap map;
    private TileMapRenderer mapRenderer;
    private ParallaxMatch parallax;
    private MaterialLibrary materials;
    private PreviewRenderer renderer;
    private final Set<String> failedIds = new HashSet<>();
    private final Map<String, TextureRegion> regions = new HashMap<>();
    private List<String> assetProblems = List.of();
    private int assetsVersion;

    // GL
    private SpriteBatch batch;
    private final OrthographicCamera glCamera = new OrthographicCamera();
    private Texture white;
    private FrameBuffer frameBuffer;
    private Object drawnKey;
    private String stopped;

    // dragging
    private String dragId;
    private final Vector2 dragStartWorld = new Vector2();
    private final Vector2 dragStartPosition = new Vector2();

    /** Starts previewing a game's scene; frees what the previous game loaded. */
    public void open(Path gameAssetsDir, PreviewResolution previewResolution) {
        close();
        assetsDir = Objects.requireNonNull(gameAssetsDir, "gameAssetsDir");
        resolution = Objects.requireNonNull(previewResolution, "previewResolution");
        syncResolutionInputs();
        homePending = true;
        reloadRequested = true;
    }

    /** Frees everything the preview loaded; the panel shows nothing until {@link #open}. */
    public void close() {
        disposeAssets();
        assetsDir = null;
        builtDocument = null;
        builtSchema = null;
        items = List.of();
        itemProblems = List.of();
        targets = List.of();
        loadedMapId = null;
        loadedIds = null;
        stopped = null;
        dragId = null;
        drawnKey = null;
    }

    /** Reloads every asset from disk on the next draw (changed textures and maps). */
    public void refresh() {
        reloadRequested = true;
        stopped = null;
    }

    PreviewResolution resolution() {
        return resolution;
    }

    /** The render layers the open scene's sprites and texts use, in scene order (F-056 render layer choices). */
    public List<String> sceneRenderLayers() {
        Set<String> names = new LinkedHashSet<>();
        for (PreviewSceneBuilder.PreviewItem item : items) {
            if (item.sprite() != null) {
                names.add(item.sprite().layer());
            }
            if (item.text() != null) {
                names.add(item.text().layer());
            }
        }
        return List.copyOf(names);
    }

    /** Problems to list in the Problems panel: missing asset IDs and assets that failed to load. */
    public List<String> problems() {
        List<String> all = new ArrayList<>();
        for (String problem : itemProblems) {
            all.add("Scene View: " + problem);
        }
        all.addAll(assetProblems);
        if (stopped != null) {
            all.add("Scene View: preview stopped: " + stopped);
        }
        return all;
    }

    /** Draws the panel's contents into the current ImGui window. */
    public void draw(EcsSceneDocument document, ComponentSchemaDocument schema, String selectedId, boolean readOnly,
            Host host) {
        if (assetsDir == null) {
            ImGui.textDisabled("No ECS World open.");
            return;
        }
        drawToolbar(document, host);
        if (stopped != null) {
            Theme.error("Preview stopped: " + stopped + " - Refresh");
            return;
        }
        rebuildItems(document, schema);
        float width = Math.max(1f, ImGui.getContentRegionAvailX());
        float height = Math.max(1f, ImGui.getContentRegionAvailY());
        camera.resize(width, height);
        try {
            ensureGl();
            reloadAssetsIfNeeded(document.settings());
            if (homePending) {
                home(document.settings());
                homePending = false;
            }
            renderIfNeeded((int) width, (int) height);
        } catch (RuntimeException e) {
            stopped = e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage());
            disposeAssets();
            return;
        }
        float originX = ImGui.getCursorScreenPosX();
        float originY = ImGui.getCursorScreenPosY();
        ImGui.invisibleButton("##sceneViewCanvas", width, height,
                ImGuiButtonFlags.MouseButtonLeft | ImGuiButtonFlags.MouseButtonMiddle);
        boolean hovered = ImGui.isItemHovered();
        boolean active = ImGui.isItemActive();
        ImDrawList draw = ImGui.getWindowDrawList();
        draw.addImage(frameBuffer.getColorBufferTexture().getTextureObjectHandle(), originX, originY,
                originX + width, originY + height, 0f, 1f, 1f, 0f);
        draw.pushClipRect(originX, originY, originX + width, originY + height, true);
        drawOverlays(draw, originX, originY, document.settings(), selectedId);
        draw.popClipRect();
        handleInput(originX, originY, hovered, active, document, selectedId, readOnly, host);
    }

    private void drawToolbar(EcsSceneDocument document, Host host) {
        ImGui.checkbox("Frame", showFrame);
        ImGui.setItemTooltip("The game camera's view at the scene camera start (virtual resolution x zoom)");
        ImGui.sameLine();
        ImGui.checkbox("Bounds", showBounds);
        ImGui.sameLine();
        ImGui.checkbox("Grid", showGrid);
        ImGui.sameLine();
        ImGui.checkbox("Markers", showMarkers);
        ImGui.sameLine();
        if (ImGui.smallButton("Home")) {
            homePending = true;
        }
        ImGui.setItemTooltip("Back to the scene camera start (Home)");
        ImGui.sameLine();
        if (ImGui.smallButton("Refresh")) {
            refresh();
        }
        ImGui.setItemTooltip("Reload the map, textures and fonts from disk");
        ImGui.sameLine();
        ImGui.setNextItemWidth(ImGui.getFontSize() * 7f);
        ImGui.inputInt2("##resolution", resolutionInput);
        boolean done = ImGui.isItemDeactivatedAfterEdit();
        ImGui.setItemTooltip("Virtual resolution (EngineConfig.virtualWidth / virtualHeight)");
        ImGui.sameLine();
        ImGui.setNextItemWidth(ImGui.getFontSize() * 3.5f);
        ImGui.inputFloat("##ppu", ppuInput, 0f, 0f, "%g");
        done |= ImGui.isItemDeactivatedAfterEdit();
        ImGui.setItemTooltip("Pixels per unit (EngineConfig.pixelsPerUnit)");
        ImGui.sameLine();
        ImGui.textDisabled("px/unit");
        if (done) {
            try {
                PreviewResolution updated = new PreviewResolution(resolutionInput[0], resolutionInput[1], ppuInput.get());
                if (!updated.equals(resolution)) {
                    resolution = updated;
                    host.resolutionChanged(updated);
                    homePending = true;
                }
            } catch (IllegalArgumentException e) {
                syncResolutionInputs();   // keep the last valid values
            }
        }
        int problemCount = itemProblems.size() + assetProblems.size();
        if (problemCount > 0) {
            ImGui.sameLine();
            Theme.warning(problemCount + " asset problem(s), see Problems");
        }
    }

    private void syncResolutionInputs() {
        resolutionInput[0] = resolution.virtualWidth();
        resolutionInput[1] = resolution.virtualHeight();
        ppuInput.set(resolution.pixelsPerUnit());
    }

    private void rebuildItems(EcsSceneDocument document, ComponentSchemaDocument schema) {
        if (document == builtDocument && schema == builtSchema) {
            return;
        }
        List<String> found = new ArrayList<>();
        Set<String> listed = listedIds();
        items = PreviewSceneBuilder.build(document, schema, id -> listed == null || listed.contains(id), found::add);
        itemProblems = List.copyOf(found);
        builtDocument = document;
        builtSchema = schema;
        drawnKey = null;
    }

    /** The manifest's IDs, or null before the assets are open (nothing is reported missing then). */
    private Set<String> listedIds() {
        return assets == null ? null : new HashSet<>(assets.ids());
    }

    private void ensureGl() {
        if (batch == null) {
            batch = new SpriteBatch();
        }
        if (white == null) {
            Pixmap pixmap = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
            pixmap.setColor(1f, 1f, 1f, 1f);
            pixmap.fill();
            white = new Texture(pixmap);
            pixmap.dispose();
        }
    }

    private void reloadAssetsIfNeeded(SceneSettingsDocument settings) {
        List<String> ids = PreviewSceneBuilder.assetIds(items);
        if (!reloadRequested && Objects.equals(settings.map(), loadedMapId) && ids.equals(loadedIds)
                && resolution.pixelsPerUnit() == loadedPpu) {
            return;
        }
        reloadRequested = false;
        disposeAssets();
        loadedMapId = settings.map();
        loadedIds = ids;
        loadedPpu = resolution.pixelsPerUnit();
        List<String> problems = new ArrayList<>();
        try {
            assets = FolderAssets.open(assetsDir.toString());
        } catch (RuntimeException e) {
            assetProblems = List.of("Scene View: " + e.getMessage());
            assetsVersion++;
            return;
        }
        materials = new MaterialLibrary(new MaterialLibrary.Frame() {
            @Override
            public float time() {
                return 0f;
            }

            @Override
            public Rectangle screen(Rectangle out) {
                return out.set(0f, 0f, camera.width(), camera.height());
            }
        });
        materials.setAssets(assets);
        renderer = new PreviewRenderer(batch, glCamera, resolution.pixelsPerUnit(), materials);
        List<String> needed = new ArrayList<>(ids);
        if (loadedMapId != null) {
            needed.add(0, loadedMapId);
        }
        Set<String> groups = new LinkedHashSet<>();
        for (String id : needed) {
            List<String> of = assets.groupsOf(id);
            if (of.isEmpty()) {
                failedIds.add(id);
                if (id.equals(loadedMapId)) {
                    problems.add("Scene View: map '" + id + "' is not in the manifest");
                }
            } else {
                groups.add(of.get(0));
            }
        }
        for (String group : groups) {
            try {
                assets.loadGroup(group).finish();
            } catch (RuntimeException e) {
                problems.add("Scene View: asset group '" + group + "' did not load: " + e.getMessage());
            }
        }
        loadMaterialInputs(needed, problems);
        for (String id : needed) {
            if (!failedIds.contains(id) && !assets.isLoaded(id)) {
                failedIds.add(id);
            }
        }
        if (loadedMapId != null && !failedIds.contains(loadedMapId)) {
            try {
                map = TileMap.load(assets, loadedMapId, resolution.pixelsPerUnit());
                mapRenderer = new TileMapRenderer(map, renderer, STILL);
                parallax = new ParallaxMatch(leafLayers(map.tiled().getLayers()));
            } catch (RuntimeException e) {
                problems.add("Scene View: map '" + loadedMapId + "' (" + assets.path(loadedMapId) + "): "
                        + e.getMessage());
                map = null;
                mapRenderer = null;
                parallax = null;
            }
        }
        assetProblems = List.copyOf(problems);
        Set<String> listed = listedIds();
        List<String> found = new ArrayList<>();
        items = PreviewSceneBuilder.build(builtDocument, builtSchema, listed::contains, found::add);
        itemProblems = List.copyOf(found);
        loadedIds = PreviewSceneBuilder.assetIds(items);   // unlisted IDs are now left out: no second reload
        assetsVersion++;
        drawnKey = null;
    }

    /** Loads the groups of the loaded game materials' shaders and textures (F-059), as the runtime needs them. */
    private void loadMaterialInputs(List<String> needed, List<String> problems) {
        Set<String> groups = new LinkedHashSet<>();
        for (String id : needed) {
            if (!"material".equals(assets.typeOf(id)) || !assets.isLoaded(id)) {
                continue;
            }
            try {
                com.badlogic.gdx.utils.JsonValue json = assets.get(id, com.badlogic.gdx.utils.JsonValue.class);
                List<String> inputs = new ArrayList<>();
                for (String key : List.of("fragment", "vertex")) {
                    String value = json.getString(key, null);
                    if (value != null) {
                        inputs.add(value);
                    }
                }
                com.badlogic.gdx.utils.JsonValue textures = json.get("textures");
                for (com.badlogic.gdx.utils.JsonValue t = textures == null ? null : textures.child; t != null;
                        t = t.next) {
                    if (t.isString()) {
                        inputs.add(t.asString());
                    }
                }
                for (String input : inputs) {
                    List<String> of = assets.groupsOf(input);
                    if (!of.isEmpty() && !assets.isLoaded(input)) {
                        groups.add(of.get(0));
                    }
                }
            } catch (RuntimeException e) {
                problems.add("Scene View: material '" + id + "': " + e.getMessage());
            }
        }
        for (String group : groups) {
            try {
                assets.loadGroup(group).finish();
            } catch (RuntimeException e) {
                problems.add("Scene View: asset group '" + group + "' did not load: " + e.getMessage());
            }
        }
    }

    private static List<MapLayer> leafLayers(MapLayers layers) {
        List<MapLayer> out = new ArrayList<>();
        for (MapLayer layer : layers) {
            if (layer instanceof MapGroupLayer group) {
                out.addAll(leafLayers(group.getLayers()));
            } else {
                out.add(layer);
            }
        }
        return out;
    }

    /** The render layers in drawing order: the map's (in Tiled order), then the ones only sprites and texts use. */
    private List<String> layerNames() {
        Set<String> names = new LinkedHashSet<>();
        if (map != null) {
            for (MapLayer layer : leafLayers(map.tiled().getLayers())) {
                names.add(renderLayerOf(layer));
            }
        }
        names.add(PreviewSceneBuilder.DEFAULT_LAYER);
        for (PreviewSceneBuilder.PreviewItem item : items) {
            if (item.sprite() != null) {
                names.add(item.sprite().layer());
            }
            if (item.text() != null) {
                names.add(item.text().layer());
            }
        }
        return List.copyOf(names);
    }

    private static String renderLayerOf(MapLayer layer) {
        for (MapLayer l = layer; l != null; l = l.getParent()) {
            Object value = l.getProperties().get(TileMapRenderer.RENDER_LAYER);
            if (value instanceof String s && !s.isBlank()) {
                return s;
            }
        }
        return TileMapRenderer.DEFAULT_LAYER;
    }

    private record DrawKey(float x, float y, float upp, int width, int height, Object items, int assets) {
    }

    private void renderIfNeeded(int width, int height) {
        if (frameBuffer == null || frameBuffer.getWidth() != width || frameBuffer.getHeight() != height) {
            if (frameBuffer != null) {
                frameBuffer.dispose();
            }
            frameBuffer = new FrameBuffer(Pixmap.Format.RGBA8888, width, height, false);
            drawnKey = null;
        }
        DrawKey key = new DrawKey(camera.x(), camera.y(), camera.unitsPerPixel(), width, height, items, assetsVersion);
        if (key.equals(drawnKey)) {
            return;
        }
        List<String> layers = layerNames();
        if (renderer != null) {
            renderer.setLayerNames(layers);
        }
        camera.apply(glCamera);
        List<ScenePicker.Target> drawn = new ArrayList<>();
        frameBuffer.begin();
        try {
            Gdx.gl.glClearColor(0.09f, 0.09f, 0.11f, 1f);
            Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
            batch.setProjectionMatrix(glCamera.combined);
            batch.setColor(1f, 1f, 1f, 1f);
            batch.begin();
            if (parallax != null) {
                float zoom = builtDocument.settings().zoom() == null ? 1f : builtDocument.settings().zoom();
                parallax.apply((resolution.worldWidth(zoom) - camera.viewWidth()) / 2f,
                        (resolution.worldHeight(zoom) - camera.viewHeight()) / 2f, resolution.pixelsPerUnit());
            }
            for (String layer : layers) {
                if (mapRenderer != null) {
                    mapRenderer.drawLayer(layer, batch);
                    batch.setShader(null);
                }
                drawSprites(layer, drawn);
                drawTexts(layer, drawn);
            }
        } finally {
            if (parallax != null) {
                parallax.restore();
            }
            if (batch.isDrawing()) {
                batch.end();
            }
            frameBuffer.end();
        }
        float marker = MARKER_PIXELS * camera.unitsPerPixel();
        List<ScenePicker.Target> all = new ArrayList<>();
        for (PreviewSceneBuilder.PreviewItem item : items) {
            if (item.marker()) {
                all.add(ScenePicker.Target.marker(item.entityId(), item.x(), item.y(), marker));
            }
        }
        all.addAll(drawn);   // drawn entities are above markers
        targets = List.copyOf(all);
        drawnKey = key;
    }

    private void drawSprites(String layer, List<ScenePicker.Target> drawn) {
        List<PreviewSceneBuilder.PreviewItem> inLayer = new ArrayList<>();
        for (PreviewSceneBuilder.PreviewItem item : items) {
            if (item.sprite() != null && item.sprite().layer().equals(layer)) {
                inLayer.add(item);
            }
        }
        inLayer.sort(Comparator.comparingDouble(i -> i.sprite().z()));   // stable: equal z keeps scene order
        float ppu = resolution.pixelsPerUnit();
        for (PreviewSceneBuilder.PreviewItem item : inLayer) {
            PreviewSceneBuilder.SpriteItem sprite = item.sprite();
            TextureRegion region = region(sprite);
            if (region == null) {   // missing asset: a magenta tile-sized box at the position
                batch.setColor(1f, 0f, 1f, 1f);
                batch.draw(white, item.x() - 0.5f, item.y() - 0.5f, 1f, 1f);
                drawn.add(new ScenePicker.Target(item.entityId(), item.x() - 0.5f, item.y() - 0.5f, 1f, 1f));
                continue;
            }
            // as SpriteRenderSystem: the origin is relative to an atlas region's original (unstripped) frame
            float offsetX = 0f;
            float offsetY = 0f;
            if (region instanceof TextureAtlas.AtlasRegion atlasRegion) {
                boolean flipX = sprite.flipX() != region.isFlipX();
                boolean flipY = sprite.flipY() != region.isFlipY();
                offsetX = flipX ? atlasRegion.originalWidth - atlasRegion.offsetX - atlasRegion.packedWidth
                        : atlasRegion.offsetX;
                offsetY = flipY ? atlasRegion.originalHeight - atlasRegion.offsetY - atlasRegion.packedHeight
                        : atlasRegion.offsetY;
            }
            float originX = (sprite.originX() - offsetX) / ppu;
            float originY = (sprite.originY() - offsetY) / ppu;
            float x = Math.round((item.x() - originX) * ppu) / ppu;
            float y = Math.round((item.y() - originY) * ppu) / ppu;
            float w = region.getRegionWidth() / ppu;
            float h = region.getRegionHeight() / ppu;
            float[] tint = sprite.tint();
            batch.setColor(tint[0], tint[1], tint[2], tint[3]);
            dev.ember2d.render.Material material = material(sprite);
            if (material != null) {   // F-059: as SpriteRenderSystem, with u_time at 0
                batch.flush();
                materials.bind(batch, material);
                materials.applySprite(material, PreviewSceneBuilder.params(sprite.paramsJson()), null);
            }
            batch.draw(region.getTexture(), x, y, originX, originY, w, h, item.scaleX(), item.scaleY(),
                    item.rotation(), region.getRegionX(), region.getRegionY(), region.getRegionWidth(),
                    region.getRegionHeight(), sprite.flipX() != region.isFlipX(), sprite.flipY() != region.isFlipY());
            if (material != null) {
                batch.flush();
                batch.setShader(null);
            }
            float left = x + originX - originX * item.scaleX();
            float bottom = y + originY - originY * item.scaleY();
            float sw = w * item.scaleX();
            float sh = h * item.scaleY();
            drawn.add(new ScenePicker.Target(item.entityId(), Math.min(left, left + sw), Math.min(bottom, bottom + sh),
                    Math.abs(sw), Math.abs(sh)));
        }
        batch.setColor(1f, 1f, 1f, 1f);
    }

    /** The sprite's material with a shader, or null (none, wind, missing or not compiling). */
    private dev.ember2d.render.Material material(PreviewSceneBuilder.SpriteItem sprite) {
        if (sprite.materialId() == null || materials == null) {
            return null;
        }
        dev.ember2d.render.Material m = materials.get(sprite.materialId());
        return m == null || m.shader() == null ? null : m;
    }

    private TextureRegion region(PreviewSceneBuilder.SpriteItem sprite) {
        if (sprite.missing() || assets == null || failedIds.contains(PreviewSceneBuilder.assetOf(sprite.regionId()))) {
            return null;
        }
        return regions.computeIfAbsent(sprite.regionId(), id -> {
            try {
                return assets.region(id);
            } catch (RuntimeException e) {
                return null;
            }
        });
    }

    private void drawTexts(String layer, List<ScenePicker.Target> drawn) {
        float ppu = resolution.pixelsPerUnit();
        for (PreviewSceneBuilder.PreviewItem item : items) {
            PreviewSceneBuilder.TextItem text = item.text();
            if (text == null || !text.layer().equals(layer)) {
                continue;
            }
            BitmapFont font = font(text);
            if (font == null) {
                batch.setColor(1f, 0f, 1f, 1f);
                batch.draw(white, item.x() - 0.5f, item.y() - 0.5f, 1f, 1f);
                batch.setColor(1f, 1f, 1f, 1f);
                drawn.add(new ScenePicker.Target(item.entityId(), item.x() - 0.5f, item.y() - 0.5f, 1f, 1f));
                continue;
            }
            // as TextRenderer: the font is scaled to world units only while drawing, then restored
            float oldScaleX = font.getData().scaleX;
            float oldScaleY = font.getData().scaleY;
            boolean oldInteger = font.usesIntegerPositions();
            font.setUseIntegerPositions(false);
            font.getData().setScale(text.scale() / ppu);
            try {
                float[] c = text.color();
                com.badlogic.gdx.graphics.Color color = new com.badlogic.gdx.graphics.Color(c[0], c[1], c[2], c[3]);
                int align = switch (text.align()) {
                    case "CENTER" -> Align.center;
                    case "RIGHT" -> Align.right;
                    default -> Align.left;
                };
                layout.setText(font, text.text(), 0, text.text().length(), color, text.wrapWidth(), align,
                        text.wrapWidth() > 0f, null);
                float anchorX = item.x() + text.offsetX();
                float x = text.wrapWidth() <= 0f ? anchorX : switch (text.align()) {
                    case "CENTER" -> anchorX - text.wrapWidth() / 2f;
                    case "RIGHT" -> anchorX - text.wrapWidth();
                    default -> anchorX;
                };
                float y = item.y() + text.offsetY() + font.getCapHeight();
                x = Math.round(x * ppu) / ppu;
                y = Math.round(y * ppu) / ppu;
                font.draw(batch, layout, x, y);
                float left = text.wrapWidth() > 0f ? x : switch (text.align()) {
                    case "CENTER" -> x - layout.width / 2f;
                    case "RIGHT" -> x - layout.width;
                    default -> x;
                };
                float width = text.wrapWidth() > 0f ? text.wrapWidth() : layout.width;
                drawn.add(new ScenePicker.Target(item.entityId(), left, y - layout.height, width, layout.height));
            } finally {
                font.getData().setScale(oldScaleX, oldScaleY);
                font.setUseIntegerPositions(oldInteger);
            }
        }
    }

    private BitmapFont font(PreviewSceneBuilder.TextItem text) {
        if (text.missing() || assets == null || failedIds.contains(text.font())) {
            return null;
        }
        try {
            return assets.get(text.font(), BitmapFont.class);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Centres the view on the scene camera start (or the map centre) and fits the game's view. */
    private void home(SceneSettingsDocument settings) {
        float zoom = settings.zoom() == null ? 1f : settings.zoom();
        Vector2 start = cameraStart(settings);
        float w = resolution.worldWidth(zoom);
        float h = resolution.worldHeight(zoom);
        camera.frame(new Rectangle(start.x - w / 2f, start.y - h / 2f, w, h));
        drawnKey = null;
    }

    private Vector2 cameraStart(SceneSettingsDocument settings) {
        if (settings.cameraPositionSet()) {
            return new Vector2(settings.cameraX(), settings.cameraY());
        }
        if (map != null) {
            return new Vector2(map.worldWidth() / 2f, map.worldHeight() / 2f);
        }
        return new Vector2();
    }

    private float gridSize() {
        return map != null ? map.tileWidth() : 1f;
    }

    private void drawOverlays(ImDrawList draw, float originX, float originY, SceneSettingsDocument settings,
            String selectedId) {
        if (showGrid.get()) {
            float size = gridSize();
            float pixels = size / camera.unitsPerPixel();
            if (pixels >= 4f) {
                Vector2 min = camera.screenToWorld(0f, camera.height());
                Vector2 max = camera.screenToWorld(camera.width(), 0f);
                for (float gx = (float) Math.floor(min.x / size) * size; gx <= max.x; gx += size) {
                    float sx = originX + camera.worldToScreen(gx, 0f).x;
                    draw.addLine(sx, originY, sx, originY + camera.height(), COLOR_GRID);
                }
                for (float gy = (float) Math.floor(min.y / size) * size; gy <= max.y; gy += size) {
                    float sy = originY + camera.worldToScreen(0f, gy).y;
                    draw.addLine(originX, sy, originX + camera.width(), sy, COLOR_GRID);
                }
            }
        }
        if (showBounds.get()) {
            Rectangle bounds = switch (settings.bounds()) {
                case MAP -> map == null ? null : map.bounds(new Rectangle());
                case CUSTOM -> new Rectangle(settings.boundsX(), settings.boundsY(), settings.boundsWidth(),
                        settings.boundsHeight());
                case NONE -> null;
            };
            if (bounds != null) {
                worldRect(draw, originX, originY, bounds, COLOR_BOUNDS, 2f);
                Vector2 label = camera.worldToScreen(bounds.x, bounds.y + bounds.height);
                draw.addText(originX + label.x + 4f, originY + label.y + 2f, COLOR_BOUNDS, "bounds");
            }
        }
        if (showFrame.get()) {
            float zoom = settings.zoom() == null ? 1f : settings.zoom();
            Vector2 start = settings.cameraPositionSet() ? new Vector2(settings.cameraX(), settings.cameraY())
                    : new Vector2();
            float w = resolution.worldWidth(zoom);
            float h = resolution.worldHeight(zoom);
            Rectangle frame = new Rectangle(start.x - w / 2f, start.y - h / 2f, w, h);
            worldRect(draw, originX, originY, frame, COLOR_FRAME, 1f);
            Vector2 label = camera.worldToScreen(frame.x, frame.y);
            draw.addText(originX + label.x + 4f, originY + label.y - ImGui.getTextLineHeight() - 2f, COLOR_FRAME,
                    settings.cameraPositionSet() ? "camera start" : "camera (default 0, 0)");
        }
        if (showMarkers.get()) {
            for (PreviewSceneBuilder.PreviewItem item : items) {
                if (!item.marker()) {
                    continue;
                }
                Vector2 p = camera.worldToScreen(item.x(), item.y());
                float r = MARKER_PIXELS / 2f;
                float sx = originX + p.x;
                float sy = originY + p.y;
                draw.addLine(sx - r, sy, sx + r, sy, COLOR_MARKER, 2f);
                draw.addLine(sx, sy - r, sx, sy + r, COLOR_MARKER, 2f);
                draw.addText(sx + r + 2f, sy - ImGui.getTextLineHeight(), COLOR_TEXT, item.name());
            }
        }
        if (selectedId != null) {
            for (ScenePicker.Target target : targets) {
                if (target.entityId().equals(selectedId)) {
                    worldRect(draw, originX, originY,
                            new Rectangle(target.x(), target.y(), target.width(), target.height()), COLOR_SELECTION,
                            2f);
                }
            }
        }
    }

    private void worldRect(ImDrawList draw, float originX, float originY, Rectangle r, int color, float thickness) {
        Vector2 a = camera.worldToScreen(r.x, r.y + r.height);
        Vector2 b = camera.worldToScreen(r.x + r.width, r.y);
        draw.addRect(originX + a.x, originY + a.y, originX + b.x, originY + b.y, color, 0f, 0, thickness);
    }

    private void handleInput(float originX, float originY, boolean hovered, boolean active, EcsSceneDocument document,
            String selectedId, boolean readOnly, Host host) {
        ImGuiIO io = ImGui.getIO();
        float mx = io.getMousePosX() - originX;
        float my = io.getMousePosY() - originY;
        boolean space = ImGui.isKeyDown(ImGuiKey.Space);
        if (hovered && io.getMouseWheel() != 0f) {
            camera.zoomAt(io.getMouseWheel(), mx, my);
        }
        if (active && (ImGui.isMouseDown(2) || (space && ImGui.isMouseDown(0)))) {
            camera.pan(io.getMouseDeltaX(), io.getMouseDeltaY());
        }
        if (hovered && !space && ImGui.isMouseClicked(0)) {
            Vector2 world = camera.screenToWorld(mx, my);
            String picked = ScenePicker.pick(targets, world.x, world.y);
            host.select(picked);
            EcsSceneDocument.EntityDocument entity = picked == null ? null : document.entity(picked);
            if (entity != null && !readOnly) {
                dragId = picked;
                dragStartWorld.set(world);
                dragStartPosition.set(entity.x(), entity.y());
            }
        }
        if (dragId != null) {
            if (!ImGui.isMouseDown(0) || space) {
                dragId = null;
            } else if (ImGui.isMouseDragging(0, 2f)) {
                Vector2 world = camera.screenToWorld(mx, my);
                float x = dragStartPosition.x + world.x - dragStartWorld.x;
                float y = dragStartPosition.y + world.y - dragStartWorld.y;
                if (io.getKeyCtrl()) {
                    x = SceneViewCamera.snap(x, gridSize());
                    y = SceneViewCamera.snap(y, gridSize());
                }
                EcsSceneDocument.EntityDocument entity = document.entity(dragId);
                if (entity != null && (entity.x() != x || entity.y() != y)) {
                    host.move(dragId, x, y);
                }
            }
        }
        if ((hovered || ImGui.isWindowFocused()) && !io.getWantTextInput()) {
            if (ImGui.isKeyPressed(ImGuiKey.Home, false)) {
                homePending = true;
            }
            if (ImGui.isKeyPressed(ImGuiKey.F, false) && selectedId != null) {
                for (ScenePicker.Target target : targets) {
                    if (target.entityId().equals(selectedId)) {
                        float pad = Math.max(target.width(), target.height()) * 0.5f + 1f;
                        camera.frame(new Rectangle(target.x() - pad, target.y() - pad, target.width() + 2f * pad,
                                target.height() + 2f * pad));
                    }
                }
            }
        }
    }

    private void disposeAssets() {
        if (parallax != null) {
            parallax.restore();
        }
        parallax = null;
        mapRenderer = null;
        map = null;
        renderer = null;
        regions.clear();
        failedIds.clear();
        assetProblems = List.of();
        if (materials != null) {
            materials.dispose();
            materials = null;
        }
        if (assets != null) {
            assets.dispose();
            assets = null;
        }
        drawnKey = null;
    }

    /** Whether the preview holds loaded assets (tests and the leak check). */
    boolean hasLoadedAssets() {
        return assets != null;
    }

    @Override
    public void dispose() {
        close();
        if (frameBuffer != null) {
            frameBuffer.dispose();
            frameBuffer = null;
        }
        if (batch != null) {
            batch.dispose();
            batch = null;
        }
        if (white != null) {
            white.dispose();
            white = null;
        }
    }

    /** ImGui's packed colour (ABGR); plain Java so the constants need no native call at class load. */
    static int color(float r, float g, float b, float a) {
        return (Math.round(a * 255f) << 24) | (Math.round(b * 255f) << 16) | (Math.round(g * 255f) << 8)
                | Math.round(r * 255f);
    }

    /** Game time stopped at 0: the preview is a still picture (animated tiles show their first frame). */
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
            return 0f;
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
            return true;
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
