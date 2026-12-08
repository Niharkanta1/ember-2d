package dev.ember2d.editor.lighting;

import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.viewport.Viewport;
import dev.ember2d.camera.CameraRig;
import dev.ember2d.render.MaterialLibrary;
import dev.ember2d.render.RenderLayer;
import dev.ember2d.render.RenderMode;
import dev.ember2d.render.RenderPass;
import dev.ember2d.render.RenderPassContext;
import dev.ember2d.render.Renderer;
import dev.ember2d.render.post.PostProcessing;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The renderer of the lit Scene View (F-060): the Scene View's batch and view camera, the preview's render layers,
 * pixels per unit and material library, plus render passes, run by {@link #runPasses} with the view as their
 * context, as the game's renderer runs them before the world pass. There is no game camera, viewport or
 * post-processing; those methods fail if called.
 */
public final class PassRenderer implements Renderer {

    private final Batch batch;
    private final OrthographicCamera camera;
    private final float pixelsPerUnit;
    private final MaterialLibrary materials;
    private List<RenderLayer> layers = List.of(new RenderLayer("world", dev.ember2d.render.SortMode.Z));
    private final List<RenderPass> passes = new ArrayList<>();
    private int imageWidth = 1;
    private int imageHeight = 1;

    public PassRenderer(Batch batch, OrthographicCamera camera, float pixelsPerUnit, MaterialLibrary materials) {
        this.batch = Objects.requireNonNull(batch, "batch");
        this.camera = Objects.requireNonNull(camera, "camera");
        this.pixelsPerUnit = pixelsPerUnit;
        this.materials = Objects.requireNonNull(materials, "materials");
    }

    /** Runs the passes in the order they were added, for an image of this size (the frame buffer). */
    public void runPasses(int width, int height) {
        imageWidth = Math.max(1, width);
        imageHeight = Math.max(1, height);
        RenderPassContext context = new Context();
        for (RenderPass pass : List.copyOf(passes)) {
            try {
                pass.render(context);
            } catch (RuntimeException e) {
                throw new IllegalStateException("Render pass \"" + pass.name() + "\" failed: " + e.getMessage(), e);
            }
        }
    }

    /** The passes added now (tests). */
    List<RenderPass> passes() {
        return List.copyOf(passes);
    }

    @Override
    public Batch batch() {
        return batch;
    }

    @Override
    public OrthographicCamera worldCamera() {
        return camera;
    }

    @Override
    public Viewport viewport() {
        throw new UnsupportedOperationException("The Scene View has no game viewport");
    }

    @Override
    public CameraRig camera() {
        throw new UnsupportedOperationException("The Scene View has no game camera");
    }

    @Override
    public void setLayers(RenderLayer... renderLayers) {
        layers = List.of(renderLayers);
    }

    @Override
    public List<RenderLayer> layers() {
        return layers;
    }

    @Override
    public Vector2 screenToWorld(float screenX, float screenY, Vector2 out) {
        throw new UnsupportedOperationException("Use SceneViewCamera.screenToWorld");
    }

    @Override
    public Rectangle safeArea(Rectangle out) {
        return out.set(0f, 0f, imageWidth, imageHeight);
    }

    @Override
    public int scale() {
        return 1;
    }

    @Override
    public float pixelsPerUnit() {
        return pixelsPerUnit;
    }

    @Override
    public RenderMode mode() {
        return RenderMode.PIXEL_PERFECT;
    }

    @Override
    public void addPass(RenderPass pass) {
        if (!passes.contains(pass)) {
            passes.add(pass);
        }
    }

    @Override
    public void removePass(RenderPass pass) {
        passes.remove(pass);
    }

    @Override
    public PostProcessing post() {
        throw new UnsupportedOperationException("The Scene View has no post-processing");
    }

    @Override
    public MaterialLibrary materialLibrary() {
        return materials;
    }

    @Override
    public int renderCallsLastFrame() {
        return 0;
    }

    /** The view as the passes see it: the camera's visible world rectangle and the image size. */
    private final class Context implements RenderPassContext {

        @Override
        public Batch batch() {
            return batch;
        }

        @Override
        public OrthographicCamera worldCamera() {
            return camera;
        }

        @Override
        public Rectangle view(Rectangle out) {
            float w = camera.viewportWidth * camera.zoom;
            float h = camera.viewportHeight * camera.zoom;
            return out.set(camera.position.x - w / 2f, camera.position.y - h / 2f, w, h);
        }

        @Override
        public int imageWidth() {
            return imageWidth;
        }

        @Override
        public int imageHeight() {
            return imageHeight;
        }

        @Override
        public float pixelsPerUnit() {
            return pixelsPerUnit;
        }

        @Override
        public RenderMode mode() {
            return RenderMode.PIXEL_PERFECT;
        }
    }
}
