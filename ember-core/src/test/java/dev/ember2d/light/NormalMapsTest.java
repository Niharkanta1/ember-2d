package dev.ember2d.light;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember2d.HeadlessGdx;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.light.internal.NormalBatch;
import dev.ember2d.render.RenderLayer;
import dev.ember2d.render.RenderMode;
import dev.ember2d.render.RenderTestKit;
import dev.ember2d.render.SortMode;
import dev.ember2d.render.Sprite;
import dev.ember2d.render.SpriteRenderSystem;
import dev.ember2d.render.internal.GdxRenderer;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Normal maps (F-031, I-730): the normal batch's encoding and redrawing the lit layers, headless. */
class NormalMapsTest {

    @BeforeAll
    static void gdx() {
        HeadlessGdx.install();
    }

    @AfterAll
    static void clear() {
        HeadlessGdx.clear();
    }

    @Test
    void texturesAreSwappedForTheirNormalMapsWithRotationAndFlipsInTheColour() {
        List<Object[]> calls = new ArrayList<>();
        Batch real = HeadlessGdx.recorder(Batch.class, (name, args) -> calls.add(prepend(name, args)));
        Texture diffuse = new Texture(1, 1, com.badlogic.gdx.graphics.Pixmap.Format.RGBA8888);
        Texture normal = new Texture(1, 1, com.badlogic.gdx.graphics.Pixmap.Format.RGBA8888);
        Texture plain = new Texture(1, 1, com.badlogic.gdx.graphics.Pixmap.Format.RGBA8888);
        ObjectMap<Texture, Texture> map = new ObjectMap<>();
        map.put(diffuse, normal);
        NormalBatch batch = new NormalBatch(real, map);

        batch.draw(diffuse, 0f, 0f, 0f, 0f, 1f, 1f, 1f, 1f, 90f, 0, 0, 1, 1, true, false);
        batch.draw(plain, 0f, 0f, 0f, 0f, 1f, 1f, 1f, 1f, 0f, 0, 0, 1, 1, false, false);
        batch.setShader(null);
        batch.setColor(Color.RED);

        assertThat(calls).extracting(c -> (String) c[0])
                .containsExactly("setColor", "draw", "setColor", "draw");   // shader and colour changes ignored
        assertThat(calls.get(0)).containsExactly("setColor", 1f, 0.25f, 0.5f, 1f);   // mapped, 90 / 360, flipX
        assertThat(calls.get(1)[1]).isSameAs(normal);
        assertThat(calls.get(2)).containsExactly("setColor", 0f, 0f, 0f, 1f);       // flat
        assertThat(calls.get(3)[1]).isSameAs(plain);

        calls.clear();
        float[] vertices = new float[20];
        batch.draw(diffuse, vertices, 0, 20);
        float[] sent = (float[]) calls.get(0)[2];
        assertThat(calls.get(0)[1]).isSameAs(normal);
        assertThat(sent[2]).as("vertex colour: mapped").isEqualTo(Color.toFloatBits(1f, 0f, 0f, 1f));
        assertThat(vertices[2]).as("the caller's vertices are not changed").isZero();
    }

    private static Object[] prepend(String name, Object[] args) {
        Object[] out = new Object[args.length + 1];
        out[0] = name;
        System.arraycopy(args, 0, out, 1, args.length);
        return out;
    }

    @Test
    void theLitLayersAreRedrawnInOrderWithoutMaterials() {
        RenderTestKit kit = new RenderTestKit();
        GdxRenderer renderer = kit.renderer(RenderMode.PIXEL_PERFECT);
        renderer.setLayers(new RenderLayer("floor", SortMode.NONE), new RenderLayer("world", SortMode.Y_SORT),
                new RenderLayer("lighting", SortMode.NONE), new RenderLayer("fx", SortMode.NONE));
        World world = new World(false);
        SpriteRenderSystem sprites = new SpriteRenderSystem(world, renderer, null, kit.time);
        world.addSystem(sprites);
        Texture t = new Texture(4, 4, com.badlogic.gdx.graphics.Pixmap.Format.RGBA8888);
        int low = sprite(world, t, "world", 1f);
        int high = sprite(world, t, "world", 5f);
        sprite(world, t, "fx", 0f);
        world.get(low, Sprite.class).flash = 1f;   // a material: skipped in the redraw
        List<String> content = new ArrayList<>();
        sprites.addLayerContent((layer, b) -> content.add(layer));
        world.runPhase(dev.ember2d.core.Phase.RENDER, kit.time);   // registers the family members
        kit.calls.clear();
        content.clear();

        sprites.drawLayersBefore("lighting", kit.batch);

        assertThat(content).containsExactly("floor", "world");
        List<RenderTestKit.Call> draws = kit.calls("draw");
        assertThat(draws).hasSize(2);                       // the fx sprite is after the lighting layer
        assertThat((float) draws.get(0).args()[2]).as("higher y first (Y_SORT)").isGreaterThan((float) draws.get(1).args()[2]);
        assertThat(kit.calls("setShader")).as("no material shader").isEmpty();
        assertThat(high).isNotEqualTo(low);
    }

    private static int sprite(World world, Texture t, String layer, float y) {
        int e = world.create();
        world.add(e, new Transform()).teleport(0f, y);
        Sprite s = world.add(e, new Sprite());
        s.region = new TextureRegion(t);
        s.layer = layer;
        return e;
    }
}
