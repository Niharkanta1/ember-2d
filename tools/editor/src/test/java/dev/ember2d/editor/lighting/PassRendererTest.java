package dev.ember2d.editor.lighting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.GdxNativesLoader;
import dev.ember2d.render.MaterialLibrary;
import dev.ember2d.render.RenderPass;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The lit preview's renderer (F-060): passes run in the order added, with the view and image size; removal. */
class PassRendererTest {

    static PassRenderer renderer() {
        GdxNativesLoader.load();   // the camera's matrices
        Batch batch = (Batch) Proxy.newProxyInstance(Batch.class.getClassLoader(), new Class<?>[] {Batch.class},
                (proxy, method, args) -> method.getReturnType() == boolean.class ? false
                        : method.getReturnType() == int.class ? 0 : method.getReturnType() == float.class ? 0f : null);
        OrthographicCamera camera = new OrthographicCamera(20f, 10f);
        camera.position.set(10f, 5f, 0f);
        MaterialLibrary materials = new MaterialLibrary(new MaterialLibrary.Frame() {
            @Override
            public float time() {
                return 0f;
            }

            @Override
            public Rectangle screen(Rectangle out) {
                return out.set(0f, 0f, 320f, 160f);
            }
        });
        return new PassRenderer(batch, camera, 16f, materials);
    }

    @Test
    void passesRunInOrderWithTheViewAndImageSize() {
        PassRenderer r = renderer();
        List<String> ran = new ArrayList<>();
        Rectangle view = new Rectangle();
        RenderPass first = context -> {
            ran.add("first " + context.imageWidth() + "x" + context.imageHeight());
            context.view(view);
        };
        RenderPass second = context -> ran.add("second " + context.pixelsPerUnit());
        r.addPass(first);
        r.addPass(second);
        r.runPasses(320, 160);
        assertThat(ran).containsExactly("first 320x160", "second 16.0");
        assertThat(view).isEqualTo(new Rectangle(0f, 0f, 20f, 10f));

        r.removePass(first);
        ran.clear();
        r.runPasses(0, 0);
        assertThat(ran).containsExactly("second 16.0");
        assertThat(r.passes()).containsExactly(second);
    }

    @Test
    void aFailingPassIsNamed() {
        PassRenderer r = renderer();
        r.addPass(new RenderPass() {
            @Override
            public void render(dev.ember2d.render.RenderPassContext context) {
                throw new IllegalArgumentException("no layer");
            }

            @Override
            public String name() {
                return "Lighting";
            }
        });
        assertThatThrownBy(() -> r.runPasses(10, 10)).hasMessage("Render pass \"Lighting\" failed: no layer");
    }
}
