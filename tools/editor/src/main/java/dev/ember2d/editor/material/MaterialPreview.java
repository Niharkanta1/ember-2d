package dev.ember2d.editor.material;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.MapLayers;
import com.badlogic.gdx.maps.MapGroupLayer;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TiledMapImageLayer;
import com.badlogic.gdx.maps.tiled.TiledMapTileLayer;
import com.badlogic.gdx.maps.tiled.renderers.OrthogonalTiledMapRenderer;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.assets.FolderAssets;
import dev.ember2d.core.Log;
import dev.ember2d.render.Material;
import dev.ember2d.render.MaterialLibrary;
import dev.ember2d.render.MaterialParams;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * The Material tab's preview (F-059): the material drawn on a subject through the runtime's {@link MaterialLibrary}
 * over the game's {@link FolderAssets}, with the values being edited and a preview clock for {@code u_time}. A
 * {@link #reload()} builds a new library; the old one stays in use until the material compiles in the new one, so a
 * broken shader keeps the last good look. GL objects are made on the first {@link #draw}.
 */
public final class MaterialPreview implements Disposable {

    /** The name diagnostics give the runtime's own vertex shader. */
    public static final String BUILT_IN_VERTEX = "(built-in vertex shader)";
    private static final Log LOG = Log.get("editor");
    private static final int CARD = 128;
    private static final int MARGIN = 8;

    private final Path assetsDir;
    private FolderAssets assets;
    private MaterialLibrary library;
    private boolean libraryHasMaterial;
    private float time;
    private boolean playing = true;
    private float zoom = 1f;
    private float pixelsPerUnit = 16f;
    private final Color background = new Color(0.12f, 0.12f, 0.14f, 1f);

    private String materialId;
    private MaterialParams values = new MaterialParams();
    private PreviewSubject subject = new PreviewSubject.TestCard();
    private String vertexFile = BUILT_IN_VERTEX;
    private String fragmentFile = "fragment";

    private boolean reloadPending = true;
    private List<ShaderError> errors = List.of();
    private boolean usingLastGood;
    private String problem;

    private FrameBuffer buffer;
    private SpriteBatch batch;
    private OrthographicCamera camera;
    private Texture testCard;
    private OrthogonalTiledMapRenderer tiles;
    private TiledMap tilesMap;

    /** {@code assetsDir} may be null: built-in materials on the test card only. */
    public MaterialPreview(Path assetsDir) {
        this.assetsDir = assetsDir;
    }

    /** What to draw; takes effect on the next {@link #draw}. A new material or subject reloads. */
    public void show(String id, MaterialParams edited, PreviewSubject on) {
        Objects.requireNonNull(on, "subject");
        if (!Objects.equals(id, materialId) || !on.equals(subject)) {
            reloadPending = true;
        }
        materialId = id;
        values = edited == null ? new MaterialParams() : edited;
        subject = on;
    }

    /** The file names compile errors are reported against (the vertex may be null: the built-in one). */
    public void setFiles(String vertex, String fragment) {
        vertexFile = vertex == null ? BUILT_IN_VERTEX : vertex;
        fragmentFile = fragment == null ? "fragment" : fragment;
    }

    /** The material or one of its files changed on disk: rebuild on the next draw. */
    public void reload() {
        reloadPending = true;
    }

    public List<ShaderError> errors() {
        return errors;
    }

    /** True when the last rebuild failed to compile and an older, working build is drawn. */
    public boolean usingLastGood() {
        return usingLastGood;
    }

    /** A problem that is not a compile error (a missing material, map or region), or null. */
    public String problem() {
        return problem;
    }

    public float time() {
        return time;
    }

    public void setTime(float seconds) {
        time = Math.max(0f, seconds);
    }

    public boolean playing() {
        return playing;
    }

    public void setPlaying(boolean play) {
        playing = play;
    }

    public float zoom() {
        return zoom;
    }

    public void setZoom(float z) {
        zoom = Math.max(0.125f, Math.min(16f, z));
    }

    public Color background() {
        return background;
    }

    /** The game's pixels per world unit, so {@code v_worldPos} has the units it has in the game (default 16). */
    public void setPixelsPerUnit(float ppu) {
        if (ppu > 0f && ppu != pixelsPerUnit) {
            pixelsPerUnit = ppu;
            if (tiles != null) {
                tiles.dispose();
                tiles = null;
                tilesMap = null;
            }
        }
    }

    public float pixelsPerUnit() {
        return pixelsPerUnit;
    }

    /** Draws a frame and returns the buffer's texture (y is flipped, as every frame buffer). */
    public Texture draw(int width, int height, float deltaSeconds) {
        int w = Math.max(1, width);
        int h = Math.max(1, height);
        if (batch == null) {
            batch = new SpriteBatch();
            camera = new OrthographicCamera();
            Pixmap card = testCardPixmap();
            testCard = new Texture(card);
            card.dispose();
        }
        if (reloadPending) {
            reloadPending = false;
            rebuild();
        }
        if (playing) {
            time += deltaSeconds;
        }
        if (buffer == null || buffer.getWidth() != w || buffer.getHeight() != h) {
            if (buffer != null) {
                buffer.dispose();
            }
            buffer = new FrameBuffer(Pixmap.Format.RGBA8888, w, h, false);
        }
        camera.setToOrtho(false, w / (zoom * pixelsPerUnit), h / (zoom * pixelsPerUnit));
        camera.position.set(0f, 0f, 0f);
        camera.update();
        buffer.begin();
        try {
            Gdx.gl.glClearColor(background.r, background.g, background.b, 1f);
            Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
            Material m = material();
            if (subject instanceof PreviewSubject.TileLayer layer) {
                drawLayer(layer, m);
            } else {
                drawRegion(m, w, h);
            }
        } finally {
            if (batch.isDrawing()) {
                batch.end();
            }
            batch.setShader(null);
            buffer.end();
        }
        return buffer.getColorBufferTexture();
    }

    private Material material() {
        if (library == null || materialId == null) {
            return null;
        }
        Material m = library.get(materialId);
        return m == null || m.shader() == null ? null : m;
    }

    private void bind(Material m) {
        if (m != null) {
            batch.flush();
            library.bind(batch, m);
            library.applySprite(m, values, null);
            if (MaterialLibrary.WATER.equals(m.id()) && m.shader().hasUniform("u_reflectivity")) {
                m.shader().setUniformf("u_reflectivity", 0f);   // the preview has no WaterReflection to mirror
            }
        }
    }

    private void drawRegion(Material m, int w, int h) {
        TextureRegion region = region();
        float rw = region.getRegionWidth();
        float rh = region.getRegionHeight();
        float fit = Math.max(1f, (float) Math.floor(Math.min(w / zoom * 0.7f / rw, h / zoom * 0.7f / rh)));
        batch.setProjectionMatrix(camera.combined);
        batch.begin();
        bind(m);
        float ww = rw * fit / pixelsPerUnit;
        float wh = rh * fit / pixelsPerUnit;
        batch.draw(region, -ww / 2f, -wh / 2f, ww, wh);
    }

    private TextureRegion region() {
        if (subject instanceof PreviewSubject.Region r && assets != null) {
            try {
                return assets.region(r.id());
            } catch (RuntimeException e) {
                problem = "Region " + r.id() + ": " + e.getMessage();
            }
        }
        return new TextureRegion(testCard);
    }

    private void drawLayer(PreviewSubject.TileLayer subjectLayer, Material m) {
        TiledMap map = null;
        if (assets != null) {
            try {
                map = assets.get(subjectLayer.mapId(), TiledMap.class);
            } catch (RuntimeException e) {
                problem = "Map " + subjectLayer.mapId() + ": " + e.getMessage();
            }
        }
        MapLayer layer = map == null ? null : find(map.getLayers(), subjectLayer.layer());
        if (layer == null) {
            if (map != null) {
                problem = "Map " + subjectLayer.mapId() + " has no layer \"" + subjectLayer.layer() + "\"";
            }
            drawRegion(m, buffer.getWidth(), buffer.getHeight());
            return;
        }
        if (tiles == null || tilesMap != map) {
            if (tiles != null) {
                tiles.dispose();
            }
            tiles = new OrthogonalTiledMapRenderer(map, 1f / pixelsPerUnit, batch);
            tilesMap = map;
        }
        if (layer instanceof TiledMapTileLayer tl) {
            camera.position.set(tl.getWidth() * tl.getTileWidth() / pixelsPerUnit / 2f,
                    tl.getHeight() * tl.getTileHeight() / pixelsPerUnit / 2f, 0f);
            camera.update();
        }
        tiles.setView(camera);
        batch.begin();
        bind(m);
        if (layer instanceof TiledMapTileLayer tl) {
            tiles.renderTileLayer(tl);
        } else if (layer instanceof TiledMapImageLayer il) {
            tiles.renderImageLayer(il);
        }
    }

    private static MapLayer find(MapLayers layers, String name) {
        for (MapLayer l : layers) {
            if (l.getName() != null && l.getName().equals(name)) {
                return l;
            }
            if (l instanceof MapGroupLayer g) {
                MapLayer inner = find(g.getLayers(), name);
                if (inner != null) {
                    return inner;
                }
            }
        }
        return null;
    }

    /** The names of a map's tile and image layers, for the subject picker. */
    public static List<String> layerNames(TiledMap map) {
        List<String> out = new ArrayList<>();
        collect(map.getLayers(), out);
        return out;
    }

    private static void collect(MapLayers layers, List<String> out) {
        for (MapLayer l : layers) {
            if (l instanceof MapGroupLayer g) {
                collect(g.getLayers(), out);
            } else if (l instanceof TiledMapTileLayer || l instanceof TiledMapImageLayer) {
                out.add(l.getName());
            }
        }
    }

    // ---- rebuilding ----

    private void rebuild() {
        problem = null;
        FolderAssets nextAssets = null;
        if (assetsDir != null) {
            try {
                nextAssets = FolderAssets.open(assetsDir.toString());
            } catch (RuntimeException e) {
                problem = "Assets: " + e.getMessage();
            }
        }
        MaterialLibrary nextLibrary = new MaterialLibrary(new MaterialLibrary.Frame() {
            @Override
            public float time() {
                return time;
            }

            @Override
            public Rectangle screen(Rectangle out) {
                return out.set(0f, 0f, buffer == null ? 1f : buffer.getWidth(), buffer == null ? 1f : buffer.getHeight());
            }
        });
        if (nextAssets != null) {
            nextLibrary.setAssets(nextAssets);
            loadNeeded(nextAssets);
        }
        Material m = materialId == null ? null : nextLibrary.get(materialId);
        String log = materialId == null ? null : nextLibrary.compileLog(materialId);
        if (log != null) {
            errors = List.copyOf(ShaderDiagnostics.parse(log, vertexFile, fragmentFile));
            usingLastGood = library != null && libraryHasMaterial;
            if (usingLastGood) {
                nextLibrary.dispose();
                if (nextAssets != null) {
                    nextAssets.dispose();
                }
                return;
            }
        } else {
            errors = List.of();
            usingLastGood = false;
            if (m == null && materialId != null && problem == null) {
                problem = "No material " + materialId + " in the manifest (run Update Manifest)";
            }
        }
        disposeLibrary();
        library = nextLibrary;
        assets = nextAssets;
        libraryHasMaterial = m != null;
    }

    /** Loads the groups of the material, its shaders and textures, and the subject. */
    private void loadNeeded(FolderAssets next) {
        Set<String> ids = new LinkedHashSet<>();
        if (materialId != null && next.contains(materialId)) {
            ids.add(materialId);
        }
        if (subject instanceof PreviewSubject.Region r) {
            int slash = r.id().indexOf('/');
            ids.add(slash < 0 ? r.id() : r.id().substring(0, slash));
        } else if (subject instanceof PreviewSubject.TileLayer t) {
            ids.add(t.mapId());
        }
        load(next, ids);
        if (materialId != null && next.isLoaded(materialId)) {
            try {
                JsonValue json = next.get(materialId, JsonValue.class);
                Set<String> more = new LinkedHashSet<>();
                addIfString(more, json.get("fragment"));
                addIfString(more, json.get("vertex"));
                JsonValue textures = json.get("textures");
                for (JsonValue t = textures == null ? null : textures.child; t != null; t = t.next) {
                    addIfString(more, t);
                }
                load(next, more);
            } catch (RuntimeException e) {
                problem = "Material " + materialId + ": " + e.getMessage();
            }
        }
    }

    private static void addIfString(Set<String> ids, JsonValue v) {
        if (v != null && v.isString()) {
            ids.add(v.asString());
        }
    }

    private void load(FolderAssets next, Set<String> ids) {
        Set<String> groups = new LinkedHashSet<>();
        for (String id : ids) {
            List<String> of = next.groupsOf(id);
            if (of.isEmpty()) {
                if (problem == null && !MaterialTemplates.isBuiltIn(id)) {
                    problem = id + " is not in the manifest (run Update Manifest)";
                }
            } else if (!next.isLoaded(id)) {
                groups.add(of.get(0));
            }
        }
        for (String group : groups) {
            try {
                next.loadGroup(group).finish();
            } catch (RuntimeException e) {
                problem = "Asset group " + group + " did not load: " + e.getMessage();
                LOG.warn("Material preview: " + problem);
            }
        }
    }

    /**
     * The test card: a checker, a gradient band and a circle, 128 × 128, inside a transparent 8-pixel margin (so edge
     * effects such as outlines show).
     */
    public static Pixmap testCardPixmap() {
        Pixmap p = new Pixmap(CARD, CARD, Pixmap.Format.RGBA8888);
        p.setBlending(Pixmap.Blending.None);
        for (int y = 0; y < CARD; y++) {
            for (int x = 0; x < CARD; x++) {
                if (x < MARGIN || y < MARGIN || x >= CARD - MARGIN || y >= CARD - MARGIN) {
                    p.drawPixel(x, y, 0);
                    continue;
                }
                boolean light = ((x / 16) + (y / 16)) % 2 == 0;
                float v = light ? 0.78f : 0.52f;
                float r = v;
                float g = v;
                float b = v;
                if (y >= 96) {   // a hue gradient across the bottom band
                    float t = x / (float) (CARD - 1);
                    r = 1f - t;
                    g = 0.4f + 0.6f * (float) Math.sin(Math.PI * t);
                    b = t;
                }
                float dx = x - 64f;
                float dy = y - 48f;
                if (dx * dx + dy * dy <= 30f * 30f) {
                    r = 0.95f;
                    g = 0.55f;
                    b = 0.2f;
                }
                p.drawPixel(x, y, Color.rgba8888(r, g, b, 1f));
            }
        }
        return p;
    }

    private void disposeLibrary() {
        if (library != null) {
            library.dispose();
            library = null;
        }
        if (tiles != null) {
            tiles.dispose();
            tiles = null;
            tilesMap = null;
        }
        if (assets != null) {
            assets.dispose();
            assets = null;
        }
    }

    @Override
    public void dispose() {
        disposeLibrary();
        if (buffer != null) {
            buffer.dispose();
            buffer = null;
        }
        if (batch != null) {
            batch.dispose();
            batch = null;
        }
        if (testCard != null) {
            testCard.dispose();
            testCard = null;
        }
    }
}
