package dev.ember2d.light;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.ember2d.HeadlessGdx;
import dev.ember2d.ecs.World;
import dev.ember2d.render.RenderLayer;
import dev.ember2d.render.RenderMode;
import dev.ember2d.render.RenderTestKit;
import dev.ember2d.render.SortMode;
import dev.ember2d.render.SpriteRenderSystem;
import dev.ember2d.render.internal.GdxRenderer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Attaching and disposing lighting (F-031, I-710), headless: no GL resources are made. */
class LightingAttachTest {

    final RenderTestKit kit = new RenderTestKit();
    final World world = new World(false);

    @BeforeAll
    static void gdx() {
        HeadlessGdx.install();
    }

    @AfterAll
    static void clear() {
        HeadlessGdx.clear();
    }

    @Test
    void attachNeedsTheCompositeLayerAndDisposeDetaches() {
        GdxRenderer renderer = kit.renderer(RenderMode.PIXEL_PERFECT);
        SpriteRenderSystem sprites = new SpriteRenderSystem(world, renderer, null, kit.time);
        Lighting lighting = new Lighting(world, renderer, kit.time, new LightingSettings());

        assertThatThrownBy(() -> lighting.attach(sprites)).hasMessageContaining("\"lighting\"");

        renderer.setLayers(new RenderLayer("world", SortMode.Z), new RenderLayer("lighting", SortMode.NONE));
        lighting.attach(sprites);
        assertThat(renderer.passCount()).isEqualTo(1);
        assertThatThrownBy(() -> lighting.attach(sprites)).hasMessageContaining("already");

        lighting.dispose();
        lighting.dispose();
        assertThat(renderer.passCount()).isZero();
    }

    @Test
    void aDisabledEnvironmentDoesNoWork() {
        GdxRenderer renderer = kit.renderer(RenderMode.PIXEL_PERFECT);
        renderer.setLayers(new RenderLayer("world", SortMode.Z), new RenderLayer("lighting", SortMode.NONE));
        SpriteRenderSystem sprites = new SpriteRenderSystem(world, renderer, null, kit.time);
        Lighting lighting = new Lighting(world, renderer, kit.time, new LightingSettings());
        lighting.attach(sprites);
        lighting.environment().enabled = false;
        int e = world.create();
        world.add(e, new dev.ember2d.ecs.Transform());
        world.add(e, new Light());

        renderer.beginFrame();   // the pass runs; it must not touch GL (the stub cannot make frame buffers)
        renderer.endFrame();

        assertThat(lighting.stats().drawn).isZero();
        assertThat(lighting.stats().lightmapWidth).isZero();
        lighting.dispose();
    }

    @Test
    void settingsAreCheckedOnCreation() {
        LightingSettings bad = new LightingSettings();
        bad.lightmapScale = 2f;
        GdxRenderer renderer = kit.renderer(RenderMode.PIXEL_PERFECT);
        assertThatThrownBy(() -> new Lighting(world, renderer, kit.time, bad)).hasMessageContaining("lightmapScale");
    }
}
