package dev.ember2d.editor.sceneview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.GdxNativesLoader;
import org.junit.jupiter.api.Test;

/** The Scene View's camera math (F-050). */
class SceneViewCameraTest {

    private static SceneViewCamera camera() {
        SceneViewCamera camera = new SceneViewCamera();
        camera.resize(800f, 600f);
        camera.set(10f, 5f, 0.05f);
        return camera;
    }

    @Test
    void screenAndWorldRoundTrip() {
        SceneViewCamera camera = camera();
        assertThat(camera.screenToWorld(400f, 300f)).isEqualTo(new Vector2(10f, 5f));
        Vector2 world = camera.screenToWorld(0f, 0f);   // top-left: left and up
        assertThat(world.x).isCloseTo(10f - 400f * 0.05f, within(1e-4f));
        assertThat(world.y).isCloseTo(5f + 300f * 0.05f, within(1e-4f));
        Vector2 back = camera.worldToScreen(world.x, world.y);
        assertThat(back.x).isCloseTo(0f, within(1e-3f));
        assertThat(back.y).isCloseTo(0f, within(1e-3f));
    }

    @Test
    void panningMovesTheViewAgainstTheMouse() {
        SceneViewCamera camera = camera();
        camera.pan(20f, 10f);   // drag right and down: the world moves with the mouse
        assertThat(camera.x()).isCloseTo(10f - 1f, within(1e-4f));
        assertThat(camera.y()).isCloseTo(5f + 0.5f, within(1e-4f));
    }

    @Test
    void zoomKeepsThePointUnderTheCursor() {
        SceneViewCamera camera = camera();
        Vector2 before = camera.screenToWorld(100f, 50f);
        camera.zoomAt(2f, 100f, 50f);
        assertThat(camera.unitsPerPixel()).isCloseTo(0.05f / (1.2f * 1.2f), within(1e-5f));
        Vector2 after = camera.screenToWorld(100f, 50f);
        assertThat(after.x).isCloseTo(before.x, within(1e-4f));
        assertThat(after.y).isCloseTo(before.y, within(1e-4f));

        camera.zoomAt(-500f, 0f, 0f);
        assertThat(camera.unitsPerPixel()).isEqualTo(SceneViewCamera.MAX_UNITS_PER_PIXEL);
    }

    @Test
    void frameFitsARectangleWithAMargin() {
        SceneViewCamera camera = camera();
        camera.frame(new Rectangle(0f, 0f, 20f, 11.25f));   // a 320 x 180 view at 16 px per unit
        assertThat(camera.x()).isEqualTo(10f);
        assertThat(camera.y()).isEqualTo(5.625f);
        assertThat(camera.viewWidth()).isGreaterThan(20f);
        assertThat(camera.viewHeight()).isGreaterThan(11.25f);
        assertThat(camera.viewWidth()).isLessThan(20f * 1.2f);
    }

    @Test
    void ctrlDraggingSnapsToTheGrid() {
        assertThat(SceneViewCamera.snap(3.33f, 1f)).isEqualTo(3f);
        assertThat(SceneViewCamera.snap(-0.6f, 1f)).isEqualTo(-1f);
        assertThat(SceneViewCamera.snap(0.8f, 0.5f)).isEqualTo(1f);
        assertThat(SceneViewCamera.snap(0.8f, 0f)).isEqualTo(0.8f);
    }

    @Test
    void appliesTheViewToALibgdxCamera() {
        GdxNativesLoader.load();   // the camera's frustum uses native matrix code
        SceneViewCamera camera = camera();
        OrthographicCamera gl = new OrthographicCamera();
        camera.apply(gl);
        assertThat(gl.viewportWidth).isEqualTo(40f);
        assertThat(gl.viewportHeight).isEqualTo(30f);
        assertThat(gl.position.x).isEqualTo(10f);
        assertThat(gl.zoom).isEqualTo(1f);
    }
}
