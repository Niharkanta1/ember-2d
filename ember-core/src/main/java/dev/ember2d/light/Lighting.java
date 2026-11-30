package dev.ember2d.light;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.maps.tiled.TiledMapTile;
import com.badlogic.gdx.maps.tiled.TiledMapTileSet;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember2d.assets.Assets;
import dev.ember2d.core.Log;
import dev.ember2d.core.PublicApi;
import dev.ember2d.core.Time;
import dev.ember2d.ecs.Family;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.light.internal.Contour;
import dev.ember2d.light.internal.LightBuilder;
import dev.ember2d.light.internal.LightShaders;
import dev.ember2d.light.internal.NormalBatch;
import dev.ember2d.light.internal.ShadowBuilder;
import dev.ember2d.render.LayerContent;
import dev.ember2d.render.RenderLayer;
import dev.ember2d.render.RenderMode;
import dev.ember2d.render.RenderPass;
import dev.ember2d.render.RenderPassContext;
import dev.ember2d.render.Renderer;
import dev.ember2d.render.SpriteRenderSystem;
import dev.ember2d.tilemap.TileMap;
import java.util.Objects;

/**
 * A scene's lighting (F-031, ADR-023). Create it in the scene's {@code enter()}, {@link #attach} it to the sprite
 * renderer, and {@link #dispose()} it in {@code exit()}:
 * <ul>
 *   <li>every frame a render pass builds the lightmap: cleared to the ambient light; the sun added (with its shadows);
 *       each shadowed light added through an alpha mask of its shadows, scissored to its bounds; then every other
 *       visible {@link Light} in one draw call;</li>
 *   <li>in the world pass, at the start of {@link LightingSettings#compositeLayer}, the lightmap is multiplied over
 *       everything drawn so far ({@link CompositeMode}); that layer and the ones after it, and the UI, are unlit.</li>
 * </ul>
 * Occluders are {@link LightOccluder} components (static ones go into {@link #occluders()} once) plus whatever the
 * adapters ({@link Occluders}) add to the index. GL resources are made on the first frame, so lighting can be created
 * in headless tests. With {@link LightingEnvironment#enabled} off the pass returns at once and nothing is composited.
 */
@PublicApi
public final class Lighting implements Disposable {

    private static final Log LOG = Log.get("light");
    /** Attached and not yet disposed, for diagnostics (the F3 overlay line, the dev tools' Lighting panel). */
    private static final Array<Lighting> ATTACHED = new Array<>(false, 2, Lighting[]::new);

    private final World world;
    private final Renderer renderer;
    private final Time time;
    private final LightingSettings settings;
    private final LightingEnvironment environment = new LightingEnvironment();
    private final LightingStats stats = new LightingStats();
    private final Family lights;
    private final Family occluderEntities;
    private final OccluderIndex index;
    private final LightBuilder builder = new LightBuilder();
    private final ShadowBuilder shadows = new ShadowBuilder();
    private final Rectangle view = new Rectangle();
    private final Matrix4 projection = new Matrix4();
    private final Vector2 position = new Vector2();
    private final Array<Contour> dynamic = new Array<>(false, 16, Contour[]::new);
    private final Array<Contour> pool = new Array<>(false, 16, Contour[]::new);
    private final Array<Contour> found = new Array<>(false, 64, Contour[]::new);
    private final IntArray staticEntities = new IntArray();
    private final IntArray staticHandles = new IntArray();
    private int[] shadowStart = new int[16];
    private int[] shadowEnd = new int[16];
    private int sunStart;
    private int sunEnd;
    private final RenderPass pass = new RenderPass() {
        @Override
        public void render(RenderPassContext context) {
            build(context);
        }

        @Override
        public String name() {
            return "Lighting";
        }
    };
    private final LayerContent composite = this::composite;
    private SpriteRenderSystem sprites;
    private ShaderProgram lightShader;
    private ShaderProgram shadowShader;
    private ShaderProgram flatShader;
    private Mesh lightMesh;
    private Mesh shadowMesh;
    private int shadowCapacity;
    private Mesh flatMesh;
    private final float[] flat = new float[6 * 3];
    private FrameBuffer lightmap;
    private final ObjectMap<Texture, Texture> normalMaps = new ObjectMap<>();
    private ShaderProgram normalShader;
    private NormalBatch normalBatch;
    private FrameBuffer normalBuffer;
    private boolean normalsThisFrame;
    private boolean ready;
    private boolean disposed;

    public Lighting(World world, Renderer renderer, Time time, LightingSettings settings) {
        this.world = Objects.requireNonNull(world, "world");
        this.renderer = Objects.requireNonNull(renderer, "renderer");
        this.time = Objects.requireNonNull(time, "time");
        this.settings = Objects.requireNonNull(settings, "settings");
        settings.validate();
        this.lights = world.family(Light.class, Transform.class);
        this.occluderEntities = world.family(LightOccluder.class, Transform.class);
        this.index = new OccluderIndex(settings.occluderGridCell);
    }

    /**
     * Starts lighting: registers the render pass and the composite. Once.
     *
     * @throws IllegalArgumentException if the renderer has no layer named {@link LightingSettings#compositeLayer}
     */
    public void attach(SpriteRenderSystem sprites) {
        if (this.sprites != null) {
            throw new IllegalStateException("Lighting is already attached");
        }
        boolean found = false;
        for (RenderLayer layer : renderer.layers()) {
            found |= layer.name().equals(settings.compositeLayer);
        }
        if (!found) {
            throw new IllegalArgumentException("Lighting: no render layer named \"" + settings.compositeLayer
                    + "\" (LightingSettings.compositeLayer); add it with renderer.setLayers(...)");
        }
        this.sprites = Objects.requireNonNull(sprites, "sprites");
        renderer.addPass(pass);
        sprites.addLayerContent(composite);
        ATTACHED.add(this);
    }

    /**
     * Lighting instances attached and not yet disposed: a diagnostics hook for the engine's F3 overlay and the dev
     * tools' Lighting panel. Games keep their own reference instead.
     */
    public static Array<Lighting> attached() {
        return ATTACHED;
    }

    /**
     * The occluder edges in a rectangle as x1, y1, x2, y2 quadruples (static ones and this frame's moving ones), for
     * debug drawing. Adds to {@code out}.
     */
    public void outlines(float x0, float y0, float x1, float y1, com.badlogic.gdx.utils.FloatArray out) {
        gather(x0, y0, x1, y1, ~0);
        for (int i = 0; i < found.size; i++) {
            Contour c = found.get(i);
            for (int e = 0; e < c.edges(); e++) {
                int j = (e + 1) % c.count;
                out.add(c.x(e), c.y(e), c.x(j), c.y(j));
            }
        }
    }

    /** One line for the F3 overlay: light counts, shadows, draw calls and the pass time. */
    public void describe(StringBuilder out) {
        out.append("lights ").append(stats.drawn).append('/').append(stats.lights)
                .append("   shadowed ").append(stats.shadowed)
                .append("   draws ").append(stats.drawCalls)
                .append("   lightmap ").append(stats.lightmapWidth).append('x').append(stats.lightmapHeight)
                .append("   ").append(Math.round(stats.buildMillis * 100f) / 100f).append(" ms");
    }

    public LightingEnvironment environment() {
        return environment;
    }

    public LightingSettings settings() {
        return settings;
    }

    /** Static occluder outlines: fill it with {@link Occluders} adapters or {@link OccluderIndex#addStatic}. */
    public OccluderIndex occluders() {
        return index;
    }

    /** What the last frame did. */
    public LightingStats stats() {
        return stats;
    }

    // ---- normal maps (I-730) ----

    /**
     * Gives a texture a normal map with the same layout (a sprite sheet, an atlas page or a tileset image and its
     * normal map, drawn the same size): every region drawn from {@code texture} in a lit layer is lit by the
     * direction of each light. Needs {@link LightingSettings#normalMaps}. {@code null} removes it.
     *
     * <p>Format: tangent-space normals, red = x (right), green = y (up, the OpenGL convention), blue = z (towards the
     * viewer); alpha = coverage, like the texture. Use Nearest filtering for pixel art.
     */
    public void setNormalMap(Texture texture, Texture normalMap) {
        Objects.requireNonNull(texture, "texture");
        if (normalMap == null) {
            normalMaps.remove(texture);
        } else {
            normalMaps.put(texture, normalMap);
        }
    }

    /** {@link #setNormalMap(Texture, Texture)} with texture asset IDs. */
    public void setNormalMap(Assets assets, String textureId, String normalMapId) {
        setNormalMap(assets.get(textureId, Texture.class), assets.get(normalMapId, Texture.class));
    }

    /**
     * Uses the normal maps named by the map's tilesets: a tileset property {@code normalMap} holds the texture asset ID
     * of a normal map with the same layout as the tileset image. Returns the number of tilesets with one.
     */
    public int normalMapsFromTilesets(TileMap map, Assets assets) {
        int count = 0;
        for (TiledMapTileSet set : map.tiled().getTileSets()) {
            String id = set.getProperties().get("normalMap", null, String.class);
            if (id == null) {
                continue;
            }
            for (TiledMapTile tile : set) {
                setNormalMap(tile.getTextureRegion().getTexture(), assets.get(id, Texture.class));
                count++;
                break;
            }
        }
        return count;
    }

    // ---- the pass ----

    private void build(RenderPassContext context) {
        long start = System.nanoTime();
        ready = false;
        stats.clear();
        environment.update(time.delta());
        if (!environment.enabled) {
            stats.buildMillis = 0f;
            return;
        }
        createResources();
        context.view(view);
        int width = Math.max(1, Math.round(context.imageWidth() * settings.lightmapScale));
        int height = Math.max(1, Math.round(context.imageHeight() * settings.lightmapScale));
        resizeLightmap(width, height, context.mode());
        float alpha = time.alpha();
        normalsThisFrame = settings.normalMaps && sprites != null;
        if (normalsThisFrame) {
            drawNormals(width, height, context.mode());
        }
        syncOccluders(alpha);
        builder.build(world, lights, alpha, view, settings.maxLights, settings.maxShadowedLights);
        buildShadows();
        stats.lights = builder.total;
        stats.visible = builder.visible;
        stats.culled = builder.culled;
        stats.overBudget = builder.overBudget;
        stats.drawn = builder.drawn;
        stats.shadowed = builder.shadowedCount + (sunEnd > sunStart ? 1 : 0);
        stats.shadowsOverBudget = builder.shadowsOverBudget;
        stats.segmentsTested = shadows.segmentsTested;
        stats.shadowQuads = shadows.quads;
        stats.fins = shadows.fins;
        stats.staticSegments = index.staticSegmentCount();
        stats.lightmapWidth = width;
        stats.lightmapHeight = height;

        float k = settings.mode == CompositeMode.MULTIPLY_2X ? 0.5f : 1f;
        projection.setToOrtho2D(view.x, view.y, view.width, view.height);
        if (builder.drawn > 0) {
            lightMesh.setVertices(builder.vertices, 0, builder.drawn * LightBuilder.LIGHT_FLOATS);
        }
        if (shadows.vertexCount > 0) {
            ensureShadowCapacity(shadows.vertexCount);
            shadowMesh.setVertices(shadows.vertices, 0, shadows.vertexCount * 3);
        }
        GL20 gl = Gdx.gl;
        lightmap.begin();
        float ai = environment.ambientIntensity;
        gl.glClearColor(clamp(environment.ambient.r * ai * k), clamp(environment.ambient.g * ai * k),
                clamp(environment.ambient.b * ai * k), 1f);
        gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        gl.glEnable(GL20.GL_BLEND);
        DirectionalLight sun = environment.sun;
        if (sun.enabled && sun.intensity > 0f) {
            if (sunEnd > sunStart) {
                maskAlpha(sunStart, sunEnd);
                gl.glBlendFunc(GL20.GL_DST_ALPHA, GL20.GL_ONE);
            } else {
                gl.glColorMask(true, true, true, false);
                gl.glBlendFunc(GL20.GL_ONE, GL20.GL_ONE);
            }
            drawSun(sun, k);
        }
        int shadowed = builder.shadowedCount;
        if (shadowed > 0) {
            float sx = lightmap.getWidth() / view.width;
            float sy = lightmap.getHeight() / view.height;
            gl.glEnable(GL20.GL_SCISSOR_TEST);
            for (int i = 0; i < shadowed; i++) {
                float r = builder.radius[i];
                int x0 = Math.max(0, (int) ((builder.x[i] - r - view.x) * sx));
                int y0 = Math.max(0, (int) ((builder.y[i] - r - view.y) * sy));
                int x1 = Math.min(lightmap.getWidth(), (int) Math.ceil((builder.x[i] + r - view.x) * sx));
                int y1 = Math.min(lightmap.getHeight(), (int) Math.ceil((builder.y[i] + r - view.y) * sy));
                if (x1 <= x0 || y1 <= y0) {
                    continue;
                }
                gl.glScissor(x0, y0, x1 - x0, y1 - y0);
                maskAlpha(shadowStart[i], shadowEnd[i]);
                gl.glBlendFunc(GL20.GL_DST_ALPHA, GL20.GL_ONE);
                drawLights(i, 1, k);
            }
            gl.glDisable(GL20.GL_SCISSOR_TEST);
        }
        if (builder.drawn > shadowed) {
            gl.glColorMask(true, true, true, false);
            gl.glBlendFunc(GL20.GL_ONE, GL20.GL_ONE);
            drawLights(shadowed, builder.drawn - shadowed, k);
        }
        gl.glColorMask(true, true, true, true);
        lightmap.end();
        ready = true;
        stats.buildMillis = (System.nanoTime() - start) / 1_000_000f;
    }

    /** Alpha = 1 (in the scissor, if on), then multiplied by the shadow triangles [from, to); leaves RGB writable. */
    private void maskAlpha(int from, int to) {
        GL20 gl = Gdx.gl;
        gl.glColorMask(false, false, false, true);
        gl.glClearColor(0f, 0f, 0f, 1f);
        gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        if (to > from) {
            gl.glBlendFunc(GL20.GL_ZERO, GL20.GL_ONE_MINUS_SRC_ALPHA);
            shadowShader.bind();
            shadowShader.setUniformMatrix("u_proj", projection);
            shadowMesh.render(shadowShader, GL20.GL_TRIANGLES, from, to - from);
            stats.drawCalls++;
        }
        gl.glColorMask(true, true, true, false);
    }

    private void drawLights(int first, int count, float k) {
        lightShader.bind();
        lightShader.setUniformMatrix("u_proj", projection);
        lightShader.setUniformf("u_scale", k);
        lightShader.setUniformf("u_bands", settings.bands);
        bindNormals(lightShader);
        lightMesh.render(lightShader, GL20.GL_TRIANGLES, first * 6, count * 6);
        stats.drawCalls++;
    }

    /** Shadow triangles for every shadowed light and the sun, in one buffer with a range per light. */
    private void buildShadows() {
        shadows.reset();
        int n = builder.shadowedCount;
        if (shadowStart.length < n) {
            shadowStart = new int[Math.max(n, shadowStart.length * 2)];
            shadowEnd = new int[shadowStart.length];
        }
        for (int i = 0; i < n; i++) {
            Light l = builder.light[i];
            float x = builder.x[i];
            float y = builder.y[i];
            float r = builder.radius[i];
            gather(x - r, y - r, x + r, y + r, l.shadowLayers);
            shadowStart[i] = shadows.vertexCount;
            shadows.point(found, x, y, r, l.sourceRadius);
            shadowEnd[i] = shadows.vertexCount;
        }
        sunStart = sunEnd = shadows.vertexCount;
        DirectionalLight sun = environment.sun;
        if (sun.enabled && sun.castShadows && sun.intensity > 0f && sun.shadowLength > 0f) {
            float m = sun.shadowLength;
            gather(view.x - m, view.y - m, view.x + view.width + m, view.y + view.height + m, sun.shadowLayers);
            shadows.directional(found, MathUtils.cosDeg(sun.angle), MathUtils.sinDeg(sun.angle), sun.shadowLength,
                    sun.sourceSpread);
            sunEnd = shadows.vertexCount;
        }
    }

    /** The static and dynamic outlines overlapping a rectangle, on the given layers. */
    private void gather(float x0, float y0, float x1, float y1, int layers) {
        found.clear();
        index.query(x0, y0, x1, y1, layers, found);
        for (int i = 0; i < dynamic.size; i++) {
            Contour c = dynamic.get(i);
            if ((c.layers & layers) != 0 && c.overlaps(x0, y0, x1, y1)) {
                found.add(c);
            }
        }
    }

    // ---- occluder components ----

    private void syncOccluders(float alpha) {
        for (int i = staticEntities.size - 1; i >= 0; i--) {
            int e = staticEntities.get(i);
            LightOccluder o = world.isAlive(e) ? world.get(e, LightOccluder.class) : null;
            if (o == null || !o.enabled || !o.isStatic) {
                index.removeStatic(staticHandles.get(i));
                if (o != null) {
                    o.handle = -1;
                }
                staticEntities.removeIndex(i);
                staticHandles.removeIndex(i);
            }
        }
        pool.addAll(dynamic);
        dynamic.clear();
        for (int i = 0; i < occluderEntities.size(); i++) {
            int e = occluderEntities.entities().get(i);
            LightOccluder o = world.get(e, LightOccluder.class);
            if (!o.enabled) {
                continue;
            }
            if (o.isStatic && o.handle >= 0) {
                continue;
            }
            Contour c = o.isStatic ? new Contour() : (pool.size > 0 ? pool.pop() : new Contour());
            if (!toContour(o, world.get(e, Transform.class), alpha, c)) {
                if (!o.isStatic) {
                    pool.add(c);
                }
                continue;
            }
            if (o.isStatic) {
                o.handle = index.add(c, o.layers, o.mode);
                staticEntities.add(e);
                staticHandles.add(o.handle);
            } else {
                c.layers = o.layers;
                c.mode = o.mode;
                c.bounds();
                dynamic.add(c);
            }
        }
    }

    /** The occluder's outline in world space; false (and one warning) for a bad shape. */
    private boolean toContour(LightOccluder o, Transform t, float alpha, Contour c) {
        c.clear();
        t.interpolated(alpha, position);
        float rotation = t.interpolatedRotation(alpha);
        float cos = MathUtils.cosDeg(rotation);
        float sin = MathUtils.sinDeg(rotation);
        switch (o.shape) {
            case BOX -> {
                float x0 = o.box.x;
                float y0 = o.box.y;
                float x1 = o.box.x + o.box.width;
                float y1 = o.box.y + o.box.height;
                point(c, x0, y0, cos, sin);
                point(c, x1, y0, cos, sin);
                point(c, x1, y1, cos, sin);
                point(c, x0, y1, cos, sin);
                c.closed = true;
            }
            case POLYGON, POLYLINE -> {
                boolean closed = o.shape == OccluderShape.POLYGON;
                if (o.points == null || o.points.length / 2 < (closed ? 3 : 2)) {
                    if (!o.warned) {
                        o.warned = true;
                        LOG.warn("LightOccluder " + o.shape + " needs at least " + (closed ? 3 : 2)
                                + " points; it is ignored");
                    }
                    return false;
                }
                for (int i = 0; i + 1 < o.points.length; i += 2) {
                    point(c, o.points[i], o.points[i + 1], cos, sin);
                }
                c.closed = closed;
                c.makeCounterClockwise();
            }
            case CIRCLE -> {
                int n = Occluders.sides(o.radius);
                for (int i = 0; i < n; i++) {
                    float a = MathUtils.PI2 * i / n;
                    c.add(position.x + MathUtils.cos(a) * o.radius, position.y + MathUtils.sin(a) * o.radius);
                }
                c.closed = true;
            }
        }
        return true;
    }

    private void point(Contour c, float lx, float ly, float cos, float sin) {
        c.add(position.x + lx * cos - ly * sin, position.y + lx * sin + ly * cos);
    }

    // ---- drawing helpers ----

    private void drawSun(DirectionalLight sun, float k) {
        float x0 = view.x;
        float y0 = view.y;
        float x1 = view.x + view.width;
        float y1 = view.y + view.height;
        float[] v = flat;
        float[] corners = {x0, y0, x1, y0, x1, y1, x1, y1, x0, y1, x0, y0};
        for (int i = 0, o = 0; i < 12; i += 2) {
            v[o++] = corners[i];
            v[o++] = corners[i + 1];
            v[o++] = 1f;
        }
        flatShader.bind();
        flatShader.setUniformMatrix("u_proj", projection);
        float s = sun.intensity * k;
        flatShader.setUniformf("u_color", sun.color.r * s, sun.color.g * s, sun.color.b * s);
        float e = MathUtils.clamp(sun.elevation, 0f, 1f);
        flatShader.setUniformf("u_cloud", MathUtils.clamp(sun.cloudShadows, 0f, 1f));   // F-039
        flatShader.setUniformf("u_cloudScale", Math.max(sun.cloudScale, 0.01f));
        flatShader.setUniformf("u_cloudOffset", sun.cloudOffsetX, sun.cloudOffsetY);
        flatShader.setUniformf("u_dir", -MathUtils.cosDeg(sun.angle) * (1f - e),
                -MathUtils.sinDeg(sun.angle) * (1f - e), Math.max(e, 0.001f));
        bindNormals(flatShader);
        flatMesh.setVertices(v, 0, 18);
        flatMesh.render(flatShader, GL20.GL_TRIANGLES, 0, 6);
        stats.drawCalls++;
    }

    /** The normal buffer on texture unit 1 for this shader, or normal mapping off. */
    private void bindNormals(ShaderProgram shader) {
        if (normalsThisFrame) {
            normalBuffer.getColorBufferTexture().bind(1);
            Gdx.gl.glActiveTexture(GL20.GL_TEXTURE0);
            shader.setUniformi("u_normalMap", 1);
            shader.setUniformf("u_normals", 1f);
        } else {
            shader.setUniformf("u_normals", 0f);
        }
    }

    /** Redraws the lit layers into the normal buffer, with each texture swapped for its normal map. */
    private void drawNormals(int width, int height, RenderMode mode) {
        if (normalBuffer == null || normalBuffer.getWidth() != width || normalBuffer.getHeight() != height) {
            if (normalBuffer != null) {
                normalBuffer.dispose();
            }
            normalBuffer = new FrameBuffer(Pixmap.Format.RGBA8888, width, height, false);
            boolean crisp = settings.lightmapScale == 1f && mode != RenderMode.SMOOTH;
            Texture.TextureFilter filter = crisp ? Texture.TextureFilter.Nearest : Texture.TextureFilter.Linear;
            normalBuffer.getColorBufferTexture().setFilter(filter, filter);
        }
        if (normalShader == null) {
            normalShader = compile("normal", LightShaders.NORMAL_VERTEX, LightShaders.NORMAL_FRAGMENT);
            normalBatch = new NormalBatch(renderer.batch(), normalMaps);
        }
        Batch batch = renderer.batch();
        normalBuffer.begin();
        Gdx.gl.glClearColor(0.5f, 0.5f, 0f, 0f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        batch.setShader(normalShader);
        batch.setProjectionMatrix(projection.setToOrtho2D(view.x, view.y, view.width, view.height));
        batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        batch.begin();
        sprites.drawLayersBefore(settings.compositeLayer, normalBatch);
        batch.end();
        batch.setShader(null);
        normalBuffer.end();
        stats.drawCalls++;
    }

    // ---- the composite ----

    private void composite(String layer, Batch batch) {
        if (!ready || !layer.equals(settings.compositeLayer)) {
            return;
        }
        int src = batch.getBlendSrcFunc();
        int dst = batch.getBlendDstFunc();
        int srcAlpha = batch.getBlendSrcFuncAlpha();
        int dstAlpha = batch.getBlendDstFuncAlpha();
        // Colour: world x light. Alpha: kept. The lightmap's alpha is the shadow mask; written into the world image it
        // would make shadowed pixels transparent when the image is drawn to the window (pixel-perfect modes).
        batch.setBlendFunctionSeparate(GL20.GL_DST_COLOR,
                settings.mode == CompositeMode.MULTIPLY_2X ? GL20.GL_SRC_COLOR : GL20.GL_ZERO, GL20.GL_ZERO,
                GL20.GL_ONE);
        Texture texture = lightmap.getColorBufferTexture();
        batch.draw(texture, view.x, view.y, view.width, view.height, 0, 0, texture.getWidth(), texture.getHeight(),
                false, true);
        batch.setBlendFunctionSeparate(src, dst, srcAlpha, dstAlpha);
    }

    // ---- resources ----

    private void createResources() {
        if (lightShader != null) {
            return;
        }
        lightShader = compile("light", LightShaders.LIGHT_VERTEX, LightShaders.LIGHT_FRAGMENT);
        shadowShader = compile("shadow", LightShaders.SHADOW_VERTEX, LightShaders.SHADOW_FRAGMENT);
        flatShader = compile("sun", LightShaders.FLAT_VERTEX, LightShaders.FLAT_FRAGMENT);
        int max = settings.maxLights;
        lightMesh = new Mesh(false, max * 4, max * 6,
                new VertexAttribute(VertexAttributes.Usage.Position, 2, "a_position"),
                new VertexAttribute(VertexAttributes.Usage.Generic, 4, "a_color"),
                new VertexAttribute(VertexAttributes.Usage.Generic, 2, "a_local"),
                new VertexAttribute(VertexAttributes.Usage.Generic, 4, "a_params"),
                new VertexAttribute(VertexAttributes.Usage.Generic, 2, "a_dir"),
                new VertexAttribute(VertexAttributes.Usage.Generic, 2, "a_extra"));
        short[] indices = new short[max * 6];
        for (int i = 0, v = 0; i < indices.length; i += 6, v += 4) {
            indices[i] = (short) v;
            indices[i + 1] = (short) (v + 1);
            indices[i + 2] = (short) (v + 2);
            indices[i + 3] = (short) (v + 2);
            indices[i + 4] = (short) (v + 3);
            indices[i + 5] = (short) v;
        }
        lightMesh.setIndices(indices);
        flatMesh = shadowLayoutMesh(6);
        ensureShadowCapacity(3 * 1024);
    }

    private static Mesh shadowLayoutMesh(int vertices) {
        return new Mesh(false, vertices, 0,
                new VertexAttribute(VertexAttributes.Usage.Position, 2, "a_position"),
                new VertexAttribute(VertexAttributes.Usage.Generic, 1, "a_alpha"));
    }

    private void ensureShadowCapacity(int vertices) {
        if (shadowMesh != null && shadowCapacity >= vertices) {
            return;
        }
        int capacity = Math.max(vertices, shadowCapacity * 2);
        if (shadowMesh != null) {
            shadowMesh.dispose();
        }
        shadowMesh = shadowLayoutMesh(capacity);
        shadowCapacity = capacity;
    }

    private static ShaderProgram compile(String name, String vertex, String fragment) {
        ShaderProgram shader = new ShaderProgram(vertex, fragment);
        if (!shader.isCompiled()) {
            String log = shader.getLog();
            shader.dispose();
            throw new IllegalStateException("Lighting: the " + name + " shader does not compile: " + log);
        }
        return shader;
    }

    private void resizeLightmap(int width, int height, RenderMode mode) {
        if (lightmap != null && lightmap.getWidth() == width && lightmap.getHeight() == height) {
            return;
        }
        if (lightmap != null) {
            lightmap.dispose();
        }
        lightmap = new FrameBuffer(Pixmap.Format.RGBA8888, width, height, false);
        boolean crisp = settings.lightmapScale == 1f && mode != RenderMode.SMOOTH;
        Texture.TextureFilter filter = crisp ? Texture.TextureFilter.Nearest : Texture.TextureFilter.Linear;
        lightmap.getColorBufferTexture().setFilter(filter, filter);
    }

    private static float clamp(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    /** Detaches from the renderer and frees the lightmap, meshes and shaders. Safe to call twice. */
    @Override
    public void dispose() {
        if (disposed) {
            return;
        }
        disposed = true;
        ATTACHED.removeValue(this, true);
        renderer.removePass(pass);
        if (sprites != null) {
            sprites.removeLayerContent(composite);
        }
        if (lightmap != null) {
            lightmap.dispose();
        }
        if (normalBuffer != null) {
            normalBuffer.dispose();
        }
        if (normalShader != null) {
            normalShader.dispose();
        }
        if (lightShader != null) {
            lightShader.dispose();
            shadowShader.dispose();
            flatShader.dispose();
            lightMesh.dispose();
            flatMesh.dispose();
            shadowMesh.dispose();
        }
        index.clear();
        ready = false;
    }
}
