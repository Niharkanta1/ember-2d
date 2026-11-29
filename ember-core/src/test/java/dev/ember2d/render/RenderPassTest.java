package dev.ember2d.render;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.math.Rectangle;
import dev.ember2d.HeadlessGdx;
import dev.ember2d.render.internal.GdxRenderer;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Render passes (F-031, I-700): order, this frame's camera, state restored, failures. */
class RenderPassTest {

    private final RenderTestKit kit = new RenderTestKit();
    private final List<String> gl = new ArrayList<>();

    @BeforeAll
    static void gdx() {
        HeadlessGdx.install();
    }

    @AfterAll
    static void clear() {
        HeadlessGdx.clear();
    }

    @BeforeEach
    void recordGl() {
        GL20 recorder = HeadlessGdx.recorder(GL20.class, (name, args) -> {
            StringBuilder s = new StringBuilder(name);
            for (Object a : args) {
                s.append(' ').append(a);
            }
            gl.add(s.toString());
        });
        Gdx.gl = recorder;
        Gdx.gl20 = recorder;
    }

    private RenderPass pass(String name, Runnable body) {
        return new RenderPass() {
            @Override
            public void render(RenderPassContext context) {
                body.run();
            }

            @Override
            public String name() {
                return name;
            }
        };
    }

    @Test
    void passesRunInOrderAfterTheCameraAndBeforeTheWorldTarget() {
        GdxRenderer renderer = kit.renderer(RenderMode.PIXEL_PERFECT);
        renderer.camera().position.set(10.03f, 5.47f);
        float[] seen = new float[2];
        renderer.addPass(new RenderPass() {
            @Override
            public void render(RenderPassContext context) {
                kit.target.events.add("first");
                seen[0] = context.worldCamera().position.x;
                seen[1] = context.worldCamera().position.y;
            }
        });
        renderer.addPass(pass("second", () -> kit.target.events.add("second")));
        kit.target.events.clear();

        renderer.beginFrame();
        renderer.endFrame();

        assertThat(kit.target.events).containsExactly("first", "second", "begin", "end");
        assertThat(seen[0]).as("this frame's camera, snapped").isEqualTo(160f / 16f);
        assertThat(seen[1]).isEqualTo(88f / 16f);
    }

    @Test
    void addingTwiceRunsOnceAndRemovedPassesStop() {
        GdxRenderer renderer = kit.renderer(RenderMode.PIXEL_PERFECT);
        int[] runs = new int[1];
        RenderPass p = pass("p", () -> runs[0]++);
        renderer.addPass(p);
        renderer.addPass(p);
        renderer.beginFrame();
        renderer.endFrame();
        renderer.removePass(p);
        renderer.beginFrame();
        renderer.endFrame();

        assertThat(runs[0]).isEqualTo(1);
        assertThat(renderer.passCount()).isZero();
    }

    @Test
    void theStateIsRestoredAfterEveryPass() {
        GdxRenderer renderer = kit.renderer(RenderMode.PIXEL_PERFECT);
        renderer.resize(1280, 720);
        renderer.addPass(pass("messy", () -> {
            Gdx.gl.glEnable(GL20.GL_SCISSOR_TEST);
            Gdx.gl.glColorMask(false, false, false, true);
        }));
        kit.calls.clear();
        gl.clear();

        renderer.beginFrame();
        renderer.endFrame();

        assertThat(gl).containsSubsequence("glEnable 3089", "glBindFramebuffer 36160 0", "glColorMask true true true true",
                "glDisable 3089", "glDisable 2929", "glDisable 2960", "glEnable 3042", "glBlendFunc 770 771",
                "glActiveTexture 33984", "glViewport 0 0 1280 720");
        assertThat(kit.calls).extracting(RenderTestKit.Call::name)
                .containsSubsequence("setShader", "setColor", "enableBlending", "setBlendFunction", "setProjectionMatrix",
                        "begin");
        assertThat(kit.calls("setShader").get(0).args()[0]).isNull();
    }

    @Test
    void aFailingPassStopsADevRun() {
        GdxRenderer renderer = kit.renderer(RenderMode.PIXEL_PERFECT);
        renderer.setDevMode(true);
        renderer.addPass(pass("lighting", () -> {
            throw new IllegalArgumentException("boom");
        }));

        assertThatThrownBy(renderer::beginFrame).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("\"lighting\"").hasRootCauseMessage("boom");
        assertThat(gl).as("state restored even so").contains("glColorMask true true true true");
    }

    @Test
    void inReleaseAFailingPassIsRemovedAndTheFrameGoesOn() {
        GdxRenderer renderer = kit.renderer(RenderMode.PIXEL_PERFECT);
        int[] after = new int[1];
        renderer.addPass(pass("broken", () -> {
            throw new IllegalArgumentException("boom");
        }));
        renderer.addPass(pass("fine", () -> after[0]++));
        kit.target.events.clear();

        renderer.beginFrame();
        renderer.endFrame();
        renderer.beginFrame();
        renderer.endFrame();

        assertThat(after[0]).as("later passes still run").isEqualTo(2);
        assertThat(renderer.passCount()).isEqualTo(1);
        assertThat(renderer.failedPasses()).isEqualTo(1);
        assertThat(kit.target.events).containsExactly("begin", "end", "begin", "end");
    }

    @Test
    void theContextDescribesTheViewAndTheImage() {
        GdxRenderer pixel = kit.renderer(RenderMode.PIXEL_PERFECT_FILL);
        pixel.resize(2400, 1080);
        pixel.camera().position.set(20f, 10f);
        RenderPassContext[] got = new RenderPassContext[1];
        Rectangle view = new Rectangle();
        int[] size = new int[2];
        pixel.addPass(new RenderPass() {
            @Override
            public void render(RenderPassContext context) {
                got[0] = context;
                context.view(view);
                size[0] = context.imageWidth();
                size[1] = context.imageHeight();
            }
        });
        pixel.beginFrame();
        pixel.endFrame();

        assertThat(size).containsExactly(400, 180);   // fill mode widens the virtual image
        assertThat(view).isEqualTo(new Rectangle(20f - 12.5f, 10f - 5.625f, 25f, 11.25f));
        assertThat(got[0].pixelsPerUnit()).isEqualTo(16f);
        assertThat(got[0].mode()).isEqualTo(RenderMode.PIXEL_PERFECT_FILL);

        GdxRenderer smooth = kit.renderer(RenderMode.SMOOTH);
        smooth.resize(1920, 1080);
        smooth.addPass(new RenderPass() {
            @Override
            public void render(RenderPassContext context) {
                size[0] = context.imageWidth();
                size[1] = context.imageHeight();
            }
        });
        smooth.beginFrame();
        smooth.endFrame();
        assertThat(size).as("the window's world area").containsExactly(1920, 1080);
    }
}
