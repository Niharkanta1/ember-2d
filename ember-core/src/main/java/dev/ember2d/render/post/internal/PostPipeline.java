package dev.ember2d.render.post.internal;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.IntMap;
import dev.ember2d.render.post.GradeEffect;
import dev.ember2d.render.post.PostBuffer;
import dev.ember2d.render.post.PostContext;
import dev.ember2d.render.post.PostEffect;
import dev.ember2d.render.post.PostProcessing;
import dev.ember2d.render.post.PostStage;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Runs a {@link PostProcessing} chain for the renderer (F-034): two ping-pong buffers per stage, pooled scratch
 * buffers, and adjacent {@link GradeEffect}s merged into one pass. Buffers are made on first use and when the size
 * changes.
 */
public final class PostPipeline implements PostContext, Disposable {

    /** An off-screen buffer the pipeline can bind. */
    public interface Buffer extends PostBuffer, Disposable {
        void begin();

        void end();
    }

    /** Makes buffers (frame buffers in the game; fakes in tests). */
    public interface Buffers {
        Buffer create(int width, int height, boolean smooth);
    }

    private final Batch batch;
    private final Buffers factory;
    private final Matrix4 projection = new Matrix4();
    /** [stage * 2 + i]: the ping-pong pair of each stage. */
    private final Buffer[] pairs = new Buffer[4];
    private Buffer copy;
    private final IntMap<Buffer> scratch = new IntMap<>();
    private final List<List<PostEffect>> groups = new ArrayList<>();
    private final List<List<PostEffect>> pool = new ArrayList<>();
    private final List<GradeEffect> grades = new ArrayList<>();
    private OrthographicCamera camera;
    private float time;
    private int width;
    private int height;
    private Buffer bound;
    private int passesThisFrame;
    private int passesLastFrame;
    private long nanosThisFrame;
    private long nanosLastFrame;

    public PostPipeline(Batch batch, Buffers factory) {
        this.batch = Objects.requireNonNull(batch, "batch");
        this.factory = Objects.requireNonNull(factory, "factory");
    }

    /** Starts a frame: the camera for world positions and the time for animated effects. */
    public void beginFrame(OrthographicCamera camera, float time) {
        this.camera = camera;
        this.time = time;
        passesLastFrame = passesThisFrame;
        nanosLastFrame = nanosThisFrame;
        passesThisFrame = 0;
        nanosThisFrame = 0L;
    }

    /** Full-screen passes the chain drew in the last frame. */
    public int passesLastFrame() {
        return passesLastFrame;
    }

    public float millisLastFrame() {
        return nanosLastFrame / 1_000_000f;
    }

    /**
     * The order of work for a stage: each group is one pass, either one effect or adjacent grading effects. Effects
     * of other stages and inactive ones are skipped and do not break adjacency. Valid until the next call.
     */
    public List<List<PostEffect>> plan(PostProcessing post, PostStage stage) {
        for (List<PostEffect> g : groups) {
            g.clear();
            pool.add(g);
        }
        groups.clear();
        if (!post.enabled) {
            return groups;
        }
        List<PostEffect> effects = post.effects();
        List<PostEffect> grading = null;
        for (int i = 0; i < effects.size(); i++) {
            PostEffect e = effects.get(i);
            if (e.stage() != stage || !e.active()) {
                continue;
            }
            if (e instanceof GradeEffect) {
                if (grading == null) {
                    grading = group();
                }
                grading.add(e);
            } else {
                grading = null;
                group().add(e);
            }
        }
        return groups;
    }

    private List<PostEffect> group() {
        List<PostEffect> g = pool.isEmpty() ? new ArrayList<>(4) : pool.remove(pool.size() - 1);
        groups.add(g);
        return g;
    }

    /**
     * Runs a stage's effects on {@code input} (w x h) and returns the texture holding the result: {@code input} itself
     * when nothing ran.
     */
    public Texture run(PostProcessing post, PostStage stage, Texture input, int w, int h) {
        List<List<PostEffect>> steps = plan(post, stage);
        if (steps.isEmpty()) {
            return input;
        }
        long start = System.nanoTime();
        width = w;
        height = h;
        int base = stage.ordinal() * 2;
        Buffer a = sized(base, w, h, stage == PostStage.SCREEN);
        Buffer b = sized(base + 1, w, h, stage == PostStage.SCREEN);
        Texture current = input;
        Buffer out = a;
        for (int i = 0; i < steps.size(); i++) {
            List<PostEffect> step = steps.get(i);
            PostEffect first = step.get(0);
            if (first instanceof GradeEffect) {
                grades.clear();
                for (int k = 0; k < step.size(); k++) {
                    grades.add((GradeEffect) step.get(k));
                }
                GradePass.apply(this, current, out, grades);
            } else {
                first.apply(this, current, out);
            }
            current = out.texture();
            out = out == a ? b : a;
        }
        nanosThisFrame += System.nanoTime() - start;
        return current;
    }

    /** The buffer the scaled world image is copied into before the {@code SCREEN} stage, and the smooth world. */
    public Buffer copyBuffer(int w, int h) {
        if (copy == null || copy.width() != w || copy.height() != h) {
            if (copy != null) {
                copy.dispose();
            }
            copy = factory.create(w, h, true);
        }
        return copy;
    }

    private Buffer sized(int slot, int w, int h, boolean smooth) {
        Buffer buffer = pairs[slot];
        if (buffer == null || buffer.width() != w || buffer.height() != h) {
            if (buffer != null) {
                buffer.dispose();
            }
            buffer = factory.create(w, h, smooth);
            pairs[slot] = buffer;
        }
        return buffer;
    }

    /** True once any buffer exists (an empty chain makes none). */
    public boolean hasBuffers() {
        return copy != null || scratch.size > 0 || pairs[0] != null || pairs[1] != null || pairs[2] != null
                || pairs[3] != null;
    }

    // ---- PostContext ----

    @Override
    public Batch batch() {
        return batch;
    }

    @Override
    public OrthographicCamera worldCamera() {
        return camera;
    }

    @Override
    public int width() {
        return width;
    }

    @Override
    public int height() {
        return height;
    }

    @Override
    public float time() {
        return time;
    }

    @Override
    public PostBuffer scratch(int index, float scale) {
        float s = Math.max(0.125f, Math.min(1f, scale));
        int w = Math.max(1, Math.round(width * s));
        int h = Math.max(1, Math.round(height * s));
        int key = index * 10_000 + Math.round(s * 1000f);
        Buffer buffer = scratch.get(key);
        if (buffer == null || buffer.width() != w || buffer.height() != h) {
            if (buffer != null) {
                buffer.dispose();
            }
            buffer = factory.create(w, h, true);
            scratch.put(key, buffer);
        }
        return buffer;
    }

    @Override
    public void begin(PostBuffer output, ShaderProgram shader) {
        if (bound != null) {
            throw new IllegalStateException("PostContext.begin without end");
        }
        bound = (Buffer) output;
        bound.begin();
        batch.setShader(shader);
        batch.setProjectionMatrix(projection.setToOrtho2D(0f, 0f, output.width(), output.height()));
        batch.setColor(Color.WHITE);
        batch.disableBlending();
        batch.begin();
        passesThisFrame++;
    }

    @Override
    public void draw(Texture texture) {
        // Post textures are in OpenGL orientation: v = 0 at the bottom.
        batch.draw(texture, 0f, 0f, bound.width(), bound.height(), 0f, 0f, 1f, 1f);
    }

    @Override
    public void drawAdditive(Texture texture) {
        batch.flush();
        batch.enableBlending();
        batch.setBlendFunction(GL20.GL_ONE, GL20.GL_ONE);
        draw(texture);
        batch.flush();
        batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        batch.disableBlending();
    }

    @Override
    public void end() {
        batch.end();
        batch.setShader(null);
        batch.enableBlending();
        batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        batch.setColor(Color.WHITE);
        Buffer b = bound;
        bound = null;
        b.end();
    }

    @Override
    public void dispose() {
        for (int i = 0; i < pairs.length; i++) {
            if (pairs[i] != null) {
                pairs[i].dispose();
                pairs[i] = null;
            }
        }
        if (copy != null) {
            copy.dispose();
            copy = null;
        }
        for (Buffer b : scratch.values()) {
            b.dispose();
        }
        scratch.clear();
        GradePass.dispose();
    }
}
