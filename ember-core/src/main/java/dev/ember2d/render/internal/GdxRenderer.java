package dev.ember2d.render.internal;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.SnapshotArray;
import com.badlogic.gdx.utils.viewport.Viewport;
import dev.ember2d.camera.CameraRig;
import dev.ember2d.core.Log;
import dev.ember2d.core.Time;
import dev.ember2d.render.RenderLayer;
import dev.ember2d.render.RenderMode;
import dev.ember2d.render.RenderPass;
import dev.ember2d.render.RenderPassContext;
import dev.ember2d.render.Renderer;
import dev.ember2d.render.SortMode;
import dev.ember2d.render.SpriteMaterials;
import dev.ember2d.render.MaterialLibrary;
import dev.ember2d.render.post.PostProcessing;
import dev.ember2d.render.post.PostStage;
import dev.ember2d.render.post.internal.FrameBufferPostBuffer;
import dev.ember2d.render.post.internal.PostPipeline;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * The engine's {@link Renderer} (F-004). Per frame the engine calls {@link #beginFrame()} before the render systems
 * and {@link #endFrame()} after them; {@link #resize(int, int)} when the window changes.
 *
 * <p>Pixel-perfect modes draw the world into a {@link RenderTarget} at the virtual resolution (wider in fill mode),
 * with the camera snapped to whole virtual pixels, then draw that image to the window at the layout's whole-number
 * scale with black bars. {@code SMOOTH} draws straight into the fitted window rectangle.
 */
public final class GdxRenderer implements Renderer, Disposable {

    private static final Log LOG = Log.get("render");
    private final MaterialShader materials = new MaterialShader();

    /** Libgdx's viewport with its fields set by the layout (never applied: the renderer sets GL state itself). */
    private static final class LayoutViewport extends Viewport {
        LayoutViewport(OrthographicCamera camera) {
            setCamera(camera);
        }

        void set(float worldWidth, float worldHeight, ScreenLayout layout) {
            setWorldSize(worldWidth, worldHeight);
            setScreenBounds(layout.x(), layout.y(), layout.width(), layout.height());
        }
    }

    private final int virtualWidth;
    private final int virtualHeight;
    private final float pixelsPerUnit;
    private final RenderMode mode;
    private final Color background;
    private final Time time;
    private final Batch batch;
    private final RenderTarget target;
    private final OrthographicCamera worldCamera = new OrthographicCamera();
    private final LayoutViewport viewport = new LayoutViewport(worldCamera);
    private final CameraRig rig = new CameraRig();
    private final Matrix4 screenProjection = new Matrix4();
    private final Matrix4 postProjection = new Matrix4();
    private List<RenderLayer> layers = List.of(new RenderLayer("world", SortMode.Z));
    private ScreenLayout layout;
    private int screenWidth;
    private int screenHeight;
    private int renderCallsLastFrame;
    private int insetLeft;
    private int insetTop;
    private int insetRight;
    private int insetBottom;
    private final SnapshotArray<RenderPass> passes = new SnapshotArray<>(true, 4, RenderPass[]::new);
    private final PassContext passContext = new PassContext();
    private boolean devMode;
    private long passNanos;
    private int failedPasses;
    private final PostProcessing post = new PostProcessing();
    private final MaterialLibrary materialLibrary = new MaterialLibrary(new MaterialLibrary.Frame() {
        @Override
        public float time() {
            return (float) time.elapsed();
        }

        @Override
        public Rectangle screen(Rectangle out) {
            if (target != null) {
                return out.set(0, 0, layout.worldWidth(), layout.worldHeight());
            }
            return smoothPost ? out.set(0, 0, layout.width(), layout.height())
                    : out.set(layout.x(), layout.y(), layout.width(), layout.height());
        }
    });
    private final PostPipeline pipeline;
    /** SMOOTH with active effects this frame: the world is drawn into the pipeline's copy buffer. */
    private boolean smoothPost;
    private float postTime;

    public GdxRenderer(int virtualWidth, int virtualHeight, float pixelsPerUnit, RenderMode mode, Color background,
            Time time, Batch batch, RenderTarget target) {
        this(virtualWidth, virtualHeight, pixelsPerUnit, mode, background, time, batch, target,
                FrameBufferPostBuffer::new);
    }

    /** With a buffer factory for the post chain (tests). */
    public GdxRenderer(int virtualWidth, int virtualHeight, float pixelsPerUnit, RenderMode mode, Color background,
            Time time, Batch batch, RenderTarget target, PostPipeline.Buffers postBuffers) {
        this.virtualWidth = virtualWidth;
        this.virtualHeight = virtualHeight;
        this.pixelsPerUnit = pixelsPerUnit;
        this.mode = Objects.requireNonNull(mode, "mode");
        this.background = new Color(Objects.requireNonNull(background, "background"));
        this.time = Objects.requireNonNull(time, "time");
        this.batch = Objects.requireNonNull(batch, "batch");
        this.target = mode == RenderMode.SMOOTH ? null : Objects.requireNonNull(target, "target");
        this.pipeline = new PostPipeline(batch, postBuffers);
        resize(virtualWidth, virtualHeight);
    }

    /** The real renderer, or null when there is no OpenGL (headless backends). */
    public static GdxRenderer create(int virtualWidth, int virtualHeight, float pixelsPerUnit, RenderMode mode,
            Color background, Time time) {
        if (Gdx.gl == null) {
            return null;
        }
        GdxRenderer renderer = new GdxRenderer(virtualWidth, virtualHeight, pixelsPerUnit, mode, background, time,
                new SpriteBatch(), mode == RenderMode.SMOOTH ? null : new FrameBufferTarget());
        renderer.resize(Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        return renderer;
    }

    /** Recomputes the layout for a window size in back-buffer pixels. */
    public void resize(int width, int height) {
        screenWidth = Math.max(1, width);
        screenHeight = Math.max(1, height);
        layout = ScreenLayout.compute(screenWidth, screenHeight, virtualWidth, virtualHeight, mode);
        if (target != null) {
            target.resize(layout.worldWidth(), layout.worldHeight());
        }
        float worldWidth = layout.worldWidth() / pixelsPerUnit;
        float worldHeight = layout.worldHeight() / pixelsPerUnit;
        rig.viewSize.set(worldWidth, worldHeight);
        viewport.set(worldWidth, worldHeight, layout);
        screenProjection.setToOrtho2D(0, 0, screenWidth, screenHeight);
    }

    /** Applies the camera rig and starts the world pass; the batch is begun when this returns. */
    public void beginFrame() {
        if (batch instanceof SpriteBatch sprites) {
            renderCallsLastFrame = -sprites.totalRenderCalls;   // completed in endFrame
        }
        updateCamera();
        runPasses();
        postTime += time.delta();
        pipeline.beginFrame(worldCamera, postTime);
        bindWorldTarget();
    }

    /** This frame's camera: the rig with its shake, snapped to whole virtual pixels in the pixel-perfect modes. */
    private void updateCamera() {
        rig.update(time.delta());
        float x = rig.position.x + rig.shakeOffset().x;
        float y = rig.position.y + rig.shakeOffset().y;
        if (mode != RenderMode.SMOOTH) {
            x = snap(x);
            y = snap(y);
        }
        worldCamera.viewportWidth = layout.worldWidth() / pixelsPerUnit;
        worldCamera.viewportHeight = layout.worldHeight() / pixelsPerUnit;
        worldCamera.zoom = rig.zoom;
        worldCamera.position.set(x, y, 0f);
        worldCamera.update();
    }

    private void bindWorldTarget() {
        GL20 gl = Gdx.gl;
        smoothPost = target == null && (post.hasActive(PostStage.WORLD) || post.hasActive(PostStage.SCREEN));
        if (smoothPost) {
            pipeline.copyBuffer(layout.width(), layout.height()).begin();   // F-034: the world into a buffer
            gl.glClearColor(background.r, background.g, background.b, background.a);
            gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        } else if (target != null) {
            target.begin();
            gl.glClearColor(background.r, background.g, background.b, background.a);
            gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        } else {
            gl.glViewport(0, 0, screenWidth, screenHeight);
            gl.glClearColor(0f, 0f, 0f, 1f);
            gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
            gl.glEnable(GL20.GL_SCISSOR_TEST);
            gl.glScissor(layout.x(), layout.y(), layout.width(), layout.height());
            gl.glClearColor(background.r, background.g, background.b, background.a);
            gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
            gl.glDisable(GL20.GL_SCISSOR_TEST);
            gl.glViewport(layout.x(), layout.y(), layout.width(), layout.height());
        }
        batch.setColor(Color.WHITE);
        batch.setProjectionMatrix(worldCamera.combined);
        batch.begin();
    }

    /**
     * Runs the render passes (I-700). Each gets this frame's camera and leaves the GL state as the world pass expects
     * it: the renderer restores it after every pass, even after an exception.
     */
    private void runPasses() {
        passNanos = 0L;
        if (passes.size == 0) {
            return;
        }
        RenderPass[] items = passes.begin();
        for (int i = 0, n = passes.size; i < n; i++) {
            RenderPass pass = items[i];
            long start = System.nanoTime();
            try {
                pass.render(passContext);
            } catch (RuntimeException e) {
                failedPasses++;
                if (devMode) {
                    throw new IllegalStateException("Render pass \"" + pass.name() + "\" failed", e);
                }
                LOG.error("Render pass \"" + pass.name() + "\" failed and is removed", e);
                passes.removeValue(pass, true);
            } finally {
                restoreState();
                passNanos += System.nanoTime() - start;
            }
        }
        passes.end();
    }

    /** What a pass may have changed, back to what the world pass expects. */
    private void restoreState() {
        if (batch.isDrawing()) {
            batch.end();
        }
        batch.setShader(null);
        batch.setColor(Color.WHITE);
        batch.enableBlending();
        batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        GL20 gl = Gdx.gl;
        FrameBuffer.unbind();
        gl.glColorMask(true, true, true, true);
        gl.glDisable(GL20.GL_SCISSOR_TEST);
        gl.glDisable(GL20.GL_DEPTH_TEST);
        gl.glDisable(GL20.GL_STENCIL_TEST);
        gl.glEnable(GL20.GL_BLEND);
        gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        gl.glActiveTexture(GL20.GL_TEXTURE0);
        gl.glViewport(0, 0, screenWidth, screenHeight);
    }

    @Override
    public void addPass(RenderPass pass) {
        Objects.requireNonNull(pass, "pass");
        if (!passes.contains(pass, true)) {
            passes.add(pass);
        }
    }

    @Override
    public void removePass(RenderPass pass) {
        passes.removeValue(pass, true);
    }

    /** Engine: in dev mode a failing pass stops the game; in release it is logged and removed. */
    public void setDevMode(boolean devMode) {
        this.devMode = devMode;
        PostProcessing.devMode = devMode;
    }

    /** Render passes added now. */
    public int passCount() {
        return passes.size;
    }

    /** Time the passes took in the last frame, in milliseconds (CPU time, plus any GPU waits the passes caused). */
    public float passMillisLastFrame() {
        return passNanos / 1_000_000f;
    }

    /** Passes that threw since the start. */
    public int failedPasses() {
        return failedPasses;
    }

    /** The context handed to passes; one instance, valid during {@link RenderPass#render}. */
    private final class PassContext implements RenderPassContext {
        @Override
        public Batch batch() {
            return batch;
        }

        @Override
        public OrthographicCamera worldCamera() {
            return worldCamera;
        }

        @Override
        public Rectangle view(Rectangle out) {
            float w = worldCamera.viewportWidth * worldCamera.zoom;
            float h = worldCamera.viewportHeight * worldCamera.zoom;
            return out.set(worldCamera.position.x - w / 2f, worldCamera.position.y - h / 2f, w, h);
        }

        @Override
        public int imageWidth() {
            return target != null ? layout.worldWidth() : layout.width();
        }

        @Override
        public int imageHeight() {
            return target != null ? layout.worldHeight() : layout.height();
        }

        @Override
        public float pixelsPerUnit() {
            return pixelsPerUnit;
        }

        @Override
        public RenderMode mode() {
            return mode;
        }
    }

    /** Ends the world pass, runs the post chain (F-034) and draws the world image to the window. */
    public void endFrame() {
        batch.end();
        GL20 gl = Gdx.gl;
        if (smoothPost) {
            PostPipeline.Buffer world = pipeline.copyBuffer(layout.width(), layout.height());
            world.end();
            Texture image = pipeline.run(post, PostStage.WORLD, world.texture(), layout.width(), layout.height());
            image = pipeline.run(post, PostStage.SCREEN, image, layout.width(), layout.height());
            present(image);
        } else if (target != null && (post.hasActive(PostStage.WORLD) || post.hasActive(PostStage.SCREEN))) {
            target.end();
            Texture image = target.region().getTexture();
            image = pipeline.run(post, PostStage.WORLD, image, layout.worldWidth(), layout.worldHeight());
            if (post.hasActive(PostStage.SCREEN)) {
                // scale the world image to the window size first, then the SCREEN effects at full resolution
                PostPipeline.Buffer scaled = pipeline.copyBuffer(layout.width(), layout.height());
                scaled.begin();
                batch.setShader(null);
                batch.setColor(Color.WHITE);
                batch.setProjectionMatrix(postProjection.setToOrtho2D(0, 0, layout.width(), layout.height()));
                batch.disableBlending();
                batch.begin();
                batch.draw(image, 0, 0, layout.width(), layout.height(), 0f, 0f, 1f, 1f);
                batch.end();
                batch.enableBlending();
                scaled.end();
                image = pipeline.run(post, PostStage.SCREEN, scaled.texture(), layout.width(), layout.height());
            }
            present(image);
        } else if (target != null) {
            target.end();
            gl.glViewport(0, 0, screenWidth, screenHeight);
            gl.glClearColor(0f, 0f, 0f, 1f);
            gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
            batch.setColor(Color.WHITE);
            batch.setProjectionMatrix(screenProjection);
            batch.begin();
            batch.draw(target.region(), layout.x(), layout.y(), layout.width(), layout.height());
            batch.end();
        }
        gl.glViewport(0, 0, screenWidth, screenHeight);
        if (batch instanceof SpriteBatch sprites) {
            renderCallsLastFrame += sprites.totalRenderCalls;
        }
    }

    /** Draws a post-processed image (OpenGL orientation) to the layout rectangle of the window. */
    private void present(Texture image) {
        GL20 gl = Gdx.gl;
        gl.glViewport(0, 0, screenWidth, screenHeight);
        gl.glClearColor(0f, 0f, 0f, 1f);
        gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        batch.setShader(null);
        batch.setColor(Color.WHITE);
        batch.setProjectionMatrix(screenProjection);
        batch.disableBlending();
        batch.begin();
        batch.draw(image, layout.x(), layout.y(), layout.width(), layout.height(), 0f, 0f, 1f, 1f);
        batch.end();
        batch.enableBlending();
    }

    @Override
    public PostProcessing post() {
        return post;
    }

    @Override
    public MaterialLibrary materialLibrary() {
        return materialLibrary;
    }

    /** Full-screen post passes drawn in the last frame (F-034). */
    public int postPassesLastFrame() {
        return pipeline.passesLastFrame();
    }

    public float postMillisLastFrame() {
        return pipeline.millisLastFrame();
    }

    /** Engine: the safe-area insets in back-buffer pixels (I-225). */
    public void setSafeInsets(int left, int top, int right, int bottom) {
        insetLeft = Math.max(0, left);
        insetTop = Math.max(0, top);
        insetRight = Math.max(0, right);
        insetBottom = Math.max(0, bottom);
    }

    @Override
    public Rectangle safeArea(Rectangle out) {
        return out.set(insetLeft, insetBottom, Math.max(0, screenWidth - insetLeft - insetRight),
                Math.max(0, screenHeight - insetTop - insetBottom));
    }

    /** Draw calls the batch issued in the last frame (0 for batches that do not count them). */
    @Override
    public int renderCallsLastFrame() {
        return Math.max(0, renderCallsLastFrame);
    }

    /** Window width in back-buffer pixels. */
    public int screenWidth() {
        return screenWidth;
    }

    /** Window height in back-buffer pixels. */
    public int screenHeight() {
        return screenHeight;
    }

    /** Rounds a world coordinate to a whole virtual pixel. */
    public float snap(float worldCoordinate) {
        return Math.round(worldCoordinate * pixelsPerUnit) / pixelsPerUnit;
    }

    public ScreenLayout layout() {
        return layout;
    }

    @Override
    public Batch batch() {
        return batch;
    }

    @Override
    public SpriteMaterials materials() {
        return materials;
    }

    @Override
    public OrthographicCamera worldCamera() {
        return worldCamera;
    }

    @Override
    public Viewport viewport() {
        return viewport;
    }

    @Override
    public CameraRig camera() {
        return rig;
    }

    @Override
    public void setLayers(RenderLayer... newLayers) {
        if (newLayers.length == 0) {
            throw new IllegalArgumentException("At least one render layer is required");
        }
        Set<String> names = new HashSet<>();
        for (RenderLayer layer : newLayers) {
            if (!names.add(layer.name())) {
                throw new IllegalArgumentException("Render layer \"" + layer.name() + "\" is listed twice");
            }
        }
        layers = List.of(newLayers);
    }

    @Override
    public List<RenderLayer> layers() {
        return layers;
    }

    @Override
    public Vector2 screenToWorld(float screenX, float screenY, Vector2 out) {
        float fromBottom = screenHeight - screenY;
        float viewWidth = worldCamera.viewportWidth * worldCamera.zoom;
        float viewHeight = worldCamera.viewportHeight * worldCamera.zoom;
        return out.set(
                worldCamera.position.x + ((screenX - layout.x()) / layout.width() - 0.5f) * viewWidth,
                worldCamera.position.y + ((fromBottom - layout.y()) / layout.height() - 0.5f) * viewHeight);
    }

    @Override
    public int scale() {
        return layout.scale();
    }

    @Override
    public float pixelsPerUnit() {
        return pixelsPerUnit;
    }

    @Override
    public RenderMode mode() {
        return mode;
    }

    @Override
    public void dispose() {
        post.clear();
        pipeline.dispose();
        materialLibrary.dispose();
        materials.dispose();
        batch.dispose();
        if (target != null) {
            target.dispose();
        }
    }
}
