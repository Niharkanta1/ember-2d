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
import com.badlogic.gdx.utils.Disposable;
import dev.ember2d.core.PublicApi;
import dev.ember2d.core.Time;
import dev.ember2d.ecs.Family;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.light.internal.LightBuilder;
import dev.ember2d.light.internal.LightShaders;
import dev.ember2d.render.LayerContent;
import dev.ember2d.render.RenderLayer;
import dev.ember2d.render.RenderMode;
import dev.ember2d.render.RenderPass;
import dev.ember2d.render.RenderPassContext;
import dev.ember2d.render.Renderer;
import dev.ember2d.render.SpriteRenderSystem;
import java.util.Objects;

/**
 * A scene's lighting (F-031, ADR-023). Create it in the scene's {@code enter()}, {@link #attach} it to the sprite
 * renderer, and {@link #dispose()} it in {@code exit()}:
 * <ul>
 *   <li>every frame a render pass builds the lightmap: cleared to the ambient light, the sun added, then every
 *       visible {@link Light} (unshadowed lights in one draw call);</li>
 *   <li>in the world pass, at the start of {@link LightingSettings#compositeLayer}, the lightmap is multiplied over
 *       everything drawn so far ({@link CompositeMode}); that layer and the ones after it, and the UI, are unlit.</li>
 * </ul>
 * GL resources are made on the first frame, so lighting can be created in headless tests. With
 * {@link LightingEnvironment#enabled} off the pass returns at once and nothing is composited.
 */
@PublicApi
public final class Lighting implements Disposable {

    private final World world;
    private final Renderer renderer;
    private final Time time;
    private final LightingSettings settings;
    private final LightingEnvironment environment = new LightingEnvironment();
    private final LightingStats stats = new LightingStats();
    private final Family lights;
    private final LightBuilder builder = new LightBuilder();
    private final Rectangle view = new Rectangle();
    private final Matrix4 projection = new Matrix4();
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
    private ShaderProgram flatShader;
    private Mesh lightMesh;
    private Mesh flatMesh;
    private final float[] flat = new float[6 * 3];
    private FrameBuffer lightmap;
    private boolean ready;
    private boolean disposed;

    public Lighting(World world, Renderer renderer, Time time, LightingSettings settings) {
        this.world = Objects.requireNonNull(world, "world");
        this.renderer = Objects.requireNonNull(renderer, "renderer");
        this.time = Objects.requireNonNull(time, "time");
        this.settings = Objects.requireNonNull(settings, "settings");
        settings.validate();
        this.lights = world.family(Light.class, Transform.class);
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
    }

    public LightingEnvironment environment() {
        return environment;
    }

    public LightingSettings settings() {
        return settings;
    }

    /** What the last frame did. */
    public LightingStats stats() {
        return stats;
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
        builder.build(world, lights, time.alpha(), view, settings.maxLights, settings.maxShadowedLights);
        stats.lights = builder.total;
        stats.visible = builder.visible;
        stats.culled = builder.culled;
        stats.overBudget = builder.overBudget;
        stats.drawn = builder.drawn;
        stats.lightmapWidth = width;
        stats.lightmapHeight = height;

        float k = settings.mode == CompositeMode.MULTIPLY_2X ? 0.5f : 1f;
        projection.setToOrtho2D(view.x, view.y, view.width, view.height);
        GL20 gl = Gdx.gl;
        lightmap.begin();
        float ai = environment.ambientIntensity;
        gl.glClearColor(clamp(environment.ambient.r * ai * k), clamp(environment.ambient.g * ai * k),
                clamp(environment.ambient.b * ai * k), 1f);
        gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        gl.glEnable(GL20.GL_BLEND);
        gl.glColorMask(true, true, true, false);
        gl.glBlendFunc(GL20.GL_ONE, GL20.GL_ONE);
        DirectionalLight sun = environment.sun;
        if (sun.enabled && sun.intensity > 0f) {
            drawSun(sun, k);
        }
        if (builder.drawn > 0) {
            lightShader.bind();
            lightShader.setUniformMatrix("u_proj", projection);
            lightShader.setUniformf("u_scale", k);
            lightShader.setUniformf("u_bands", settings.bands);
            lightShader.setUniformf("u_normals", 0f);
            lightMesh.setVertices(builder.vertices, 0, builder.drawn * LightBuilder.LIGHT_FLOATS);
            lightMesh.render(lightShader, GL20.GL_TRIANGLES, 0, builder.drawn * 6);
            stats.drawCalls++;
        }
        lightmap.end();
        ready = true;
        stats.buildMillis = (System.nanoTime() - start) / 1_000_000f;
    }

    private void drawSun(DirectionalLight sun, float k) {
        float x0 = view.x;
        float y0 = view.y;
        float x1 = view.x + view.width;
        float y1 = view.y + view.height;
        float[] v = flat;
        int o = 0;
        float[] corners = {x0, y0, x1, y0, x1, y1, x1, y1, x0, y1, x0, y0};
        for (int i = 0; i < 12; i += 2) {
            v[o++] = corners[i];
            v[o++] = corners[i + 1];
            v[o++] = 1f;
        }
        flatShader.bind();
        flatShader.setUniformMatrix("u_proj", projection);
        float s = sun.intensity * k;
        flatShader.setUniformf("u_color", sun.color.r * s, sun.color.g * s, sun.color.b * s);
        float e = MathUtils.clamp(sun.elevation, 0f, 1f);
        flatShader.setUniformf("u_dir", -MathUtils.cosDeg(sun.angle) * (1f - e), -MathUtils.sinDeg(sun.angle) * (1f - e),
                Math.max(e, 0.001f));
        flatShader.setUniformf("u_normals", 0f);
        flatMesh.setVertices(v, 0, 18);
        flatMesh.render(flatShader, GL20.GL_TRIANGLES, 0, 6);
        stats.drawCalls++;
    }

    // ---- the composite ----

    private void composite(String layer, Batch batch) {
        if (!ready || !layer.equals(settings.compositeLayer)) {
            return;
        }
        int src = batch.getBlendSrcFunc();
        int dst = batch.getBlendDstFunc();
        batch.setBlendFunction(GL20.GL_DST_COLOR,
                settings.mode == CompositeMode.MULTIPLY_2X ? GL20.GL_SRC_COLOR : GL20.GL_ZERO);
        Texture texture = lightmap.getColorBufferTexture();
        batch.draw(texture, view.x, view.y, view.width, view.height, 0, 0, texture.getWidth(), texture.getHeight(),
                false, true);
        batch.setBlendFunction(src, dst);
    }

    // ---- resources ----

    private void createResources() {
        if (lightShader != null) {
            return;
        }
        lightShader = compile("light", LightShaders.LIGHT_VERTEX, LightShaders.LIGHT_FRAGMENT);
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
        flatMesh = new Mesh(false, 6, 0,
                new VertexAttribute(VertexAttributes.Usage.Position, 2, "a_position"),
                new VertexAttribute(VertexAttributes.Usage.Generic, 1, "a_alpha"));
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
        renderer.removePass(pass);
        if (sprites != null) {
            sprites.removeLayerContent(composite);
        }
        if (lightmap != null) {
            lightmap.dispose();
        }
        if (lightShader != null) {
            lightShader.dispose();
            flatShader.dispose();
            lightMesh.dispose();
            flatMesh.dispose();
        }
        ready = false;
    }
}
