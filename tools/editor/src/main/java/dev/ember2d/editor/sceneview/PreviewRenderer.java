package dev.ember2d.editor.sceneview;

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
import dev.ember2d.render.SortMode;
import dev.ember2d.render.post.PostProcessing;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The part of {@link dev.ember2d.render.Renderer} the runtime's {@code TileMapRenderer} uses, for the Scene View
 * (F-050): the batch, the view camera, the render layers, pixels per unit and the material library. There is no game
 * camera, viewport, pass or post-processing in the editor; those methods are not used and fail if called.
 */
public final class PreviewRenderer implements dev.ember2d.render.Renderer {

    private final Batch batch;
    private final OrthographicCamera camera;
    private final float pixelsPerUnit;
    private final MaterialLibrary materials;
    private List<RenderLayer> layers = List.of(new RenderLayer(PreviewSceneBuilder.DEFAULT_LAYER, SortMode.Z));

    public PreviewRenderer(Batch batch, OrthographicCamera camera, float pixelsPerUnit, MaterialLibrary materials) {
        this.batch = Objects.requireNonNull(batch, "batch");
        this.camera = Objects.requireNonNull(camera, "camera");
        this.pixelsPerUnit = pixelsPerUnit;
        this.materials = Objects.requireNonNull(materials, "materials");
    }

    /** Sets the layers from their names, in drawing order. */
    public void setLayerNames(List<String> names) {
        List<RenderLayer> list = new ArrayList<>();
        for (String name : names) {
            list.add(new RenderLayer(name, SortMode.Z));
        }
        layers = list.isEmpty() ? List.of(new RenderLayer(PreviewSceneBuilder.DEFAULT_LAYER, SortMode.Z))
                : List.copyOf(list);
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
        return out.set(0f, 0f, camera.viewportWidth, camera.viewportHeight);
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
        throw new UnsupportedOperationException("The Scene View has no render passes");
    }

    @Override
    public void removePass(RenderPass pass) {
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
}
