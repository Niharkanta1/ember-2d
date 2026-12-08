package dev.ember2d.render;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.GLOnlyTextureData;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import dev.ember2d.HeadlessGdx;
import dev.ember2d.core.Phase;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.render.internal.GdxRenderer;
import dev.ember2d.render.internal.MaterialSources;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Custom sprite materials (F-035, I-850): batching, per-sprite values, wind, headless. */
class MaterialsTest {

    final RenderTestKit kit = new RenderTestKit();
    final World world = new World(false);
    GdxRenderer renderer;
    TextureRegion region;
    SpriteRenderSystem sprites;

    @BeforeAll
    static void gdx() {
        HeadlessGdx.install();
    }

    @AfterAll
    static void clear() {
        HeadlessGdx.clear();
    }

    @BeforeEach
    void setUp() {
        GL20 recorder = HeadlessGdx.recorder(GL20.class, (name, args) -> { });
        Gdx.gl = recorder;
        Gdx.gl20 = recorder;
        renderer = kit.renderer(RenderMode.PIXEL_PERFECT);
        sprites = new SpriteRenderSystem(world, renderer, null, kit.time);
        world.addSystem(sprites);
        Texture t = new Texture(new GLOnlyTextureData(64, 64, 0, GL20.GL_RGBA, GL20.GL_RGBA, GL20.GL_UNSIGNED_BYTE));
        region = new TextureRegion(t, 0, 0, 16, 32);
    }

    static final MaterialLibrary.Frame FRAME = new MaterialLibrary.Frame() {
        @Override
        public float time() {
            return 0f;
        }

        @Override
        public com.badlogic.gdx.math.Rectangle screen(com.badlogic.gdx.math.Rectangle out) {
            return out.set(0f, 0f, 1f, 1f);
        }
    };

    /** A material with an (uncompiled, headless) shader. */
    Material material(String id) {
        Material m = new Material(id);
        m.shader = new ShaderProgram(MaterialSources.VERTEX, MaterialSources.DISSOLVE);
        m.defaults.set("u_progress", 0f);
        renderer.materialLibrary().register(m);
        return m;
    }

    int sprite(float x, String materialId) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, 0f);
        Sprite s = world.add(e, new Sprite());
        s.region = region;
        s.materialId = materialId;
        return e;
    }

    void frame() {
        kit.calls.clear();
        renderer.beginFrame();
        world.runPhase(Phase.RENDER, kit.time);
        renderer.endFrame();
    }

    /** Sprite draws (with a texture; the world image's blit to the window passes a region). */
    List<RenderTestKit.Call> spriteDraws() {
        return kit.calls("draw").stream().filter(c -> c.args()[0] instanceof Texture).toList();
    }

    List<String> drawCalls() {
        return kit.calls.stream().map(RenderTestKit.Call::name)
                .filter(n -> n.equals("draw") || n.equals("flush") || n.equals("setShader")).toList();
    }

    @Test
    void spritesOfOneMaterialWithoutTheirOwnValuesBatchTogether() {
        Material m = material("m");
        sprite(1f, "m");
        sprite(2f, "m");
        sprite(3f, "m");
        sprite(4f, null);
        frame();
        // one switch to the material, three draws, one switch back, the plain sprite
        assertThat(drawCalls()).startsWith("flush", "setShader", "draw", "draw", "draw", "flush", "setShader", "draw");
        List<RenderTestKit.Call> shaders = kit.calls("setShader");
        assertThat(shaders.get(0).args()[0]).isSameAs(m.shader());
        assertThat(shaders.get(1).args()[0]).isNull();
    }

    @Test
    void aSpriteWithItsOwnValuesFlushesAroundIt() {
        material("m");
        sprite(1f, "m");
        int own = sprite(2f, "m");
        world.get(own, Sprite.class).params.set("u_progress", 0.5f);
        sprite(3f, "m");
        frame();
        assertThat(drawCalls()).startsWith("flush", "setShader", "draw", "flush", "draw", "flush", "draw");
        assertThat(kit.calls("setShader").stream().filter(c -> c.args()[0] != null)).hasSize(1);   // bound once
    }

    @Test
    void windSwaysTheTopEdgeAndKeepsTheDefaultShader() {
        int a = sprite(1f, MaterialLibrary.WIND);
        sprite(3f, MaterialLibrary.WIND);
        world.get(a, Sprite.class).params.set("u_phase", 0.25f);
        frame();
        List<RenderTestKit.Call> draws = spriteDraws();
        assertThat(draws).hasSize(2);
        assertThat(kit.calls("setShader")).allSatisfy(c -> assertThat(c.args()[0]).isNull());
        float[] first = (float[]) draws.get(0).args()[1];
        float[] second = (float[]) draws.get(1).args()[1];
        float[] v = first[0] < 2f ? first : second;   // the sprite at x = 1 (same z: either order)
        float[] w = v == first ? second : first;
        // bottom corners where the sprite stands (16 px = 1 unit wide at 16 px per unit); the top moved sideways
        assertThat(v[0]).isCloseTo(1f, within(1e-4f));
        assertThat(v[15]).isCloseTo(2f, within(1e-4f));
        float sway = v[5] - v[0];
        assertThat(Math.abs(sway)).isGreaterThan(0.001f);
        assertThat(v[10] - v[15]).isCloseTo(sway, within(1e-4f));
        assertThat(w[5] - w[0]).as("another phase, another sway").isNotCloseTo(sway, within(1e-3f));
    }

    @Test
    void theWindScalesTheSwayAndLeansTheTops() {
        int e = sprite(1f, MaterialLibrary.WIND);
        frame();
        float calm = sway(spriteDraws().get(0));
        sprites.setWind(2f, 0f);
        frame();
        assertThat(sway(spriteDraws().get(0))).isCloseTo(calm * 2f, within(1e-4f));
        sprites.setWind(1f, 0.5f);
        frame();
        // the lean adds strength (0.08) x height (2 units) x lean x 2
        assertThat(sway(spriteDraws().get(0))).isCloseTo(calm + 0.08f * 2f * 0.5f * 2f, within(1e-4f));
        assertThat(world.get(e, Sprite.class).materialId).isEqualTo(MaterialLibrary.WIND);
        assertThatThrownBy(() -> sprites.setWind(-1f, 0f)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> sprites.setWind(1f, 2f)).isInstanceOf(IllegalArgumentException.class);
    }

    private static float sway(RenderTestKit.Call draw) {
        float[] v = (float[]) draw.args()[1];
        return v[5] - v[0];
    }

    @Test
    void compileLogHoldsTheLastFailedCompile() {
        // the headless GL never compiles: every build fails and keeps its driver log
        MaterialLibrary failing = new MaterialLibrary(FRAME);
        assertThat(failing.compileLog(MaterialLibrary.DISSOLVE)).isNull();
        assertThat(failing.get(MaterialLibrary.DISSOLVE)).isNull();
        assertThat(failing.compileLog(MaterialLibrary.DISSOLVE)).isNotNull();
        assertThat(failing.compileLog(MaterialLibrary.SCROLL)).isNull();
        assertThat(failing.compileLog("material.unknown")).isNull();
    }

    @Test
    void unknownMaterialsDrawPlainly() {
        sprite(1f, "material.nothing");
        frame();
        assertThat(spriteDraws()).hasSize(1);
        assertThat(kit.calls("setShader").stream().filter(c -> c.args()[0] != null)).isEmpty();
    }

    @Test
    void paramsAreSmallTypedValues() {
        MaterialParams p = new MaterialParams();
        p.set("a", 1f).set("b", 1f, 2f).set("c", Color.RED).set("a", 3f);
        assertThat(p.size()).isEqualTo(3);
        assertThat(p.get("a", 0f)).isEqualTo(3f);
        assertThat(p.get("z", 7f)).isEqualTo(7f);
        for (int i = 0; i < 10; i++) {
            p.set("x" + i, i);
        }
        assertThat(p.get("x9", 0f)).isEqualTo(9f);
        p.clear();
        assertThat(p.isEmpty()).isTrue();
    }

    @Test
    void shadersAvoidGlslEsReservedWords() throws Exception {
        List<String> reserved = List.of("packed", "input", "output", "filter", "sizeof", "cast", "namespace", "using",
                "class", "union", "enum", "typedef", "template", "this", "goto", "inline", "noinline", "volatile",
                "public", "static", "extern", "external", "interface", "long", "short", "double", "half", "fixed",
                "unsigned", "superp", "asm", "default", "switch", "hvec2", "fvec2", "sample");
        int checked = 0;
        for (java.lang.reflect.Field f : MaterialSources.class.getFields()) {
            String source = (String) f.get(null);
            checked++;
            for (String word : reserved) {
                assertThat(source.matches("(?s).*\\b" + word + "\\b.*")).as(f.getName() + " uses " + word).isFalse();
            }
        }
        assertThat(checked).isEqualTo(4);
    }
}
