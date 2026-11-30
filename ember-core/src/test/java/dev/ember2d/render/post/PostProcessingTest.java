package dev.ember2d.render.post;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.glutils.GLOnlyTextureData;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember2d.HeadlessGdx;
import dev.ember2d.render.RenderMode;
import dev.ember2d.render.RenderTestKit;
import dev.ember2d.render.internal.GdxRenderer;
import dev.ember2d.render.post.internal.PostPipeline;
import dev.ember2d.render.post.internal.PostShaders;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The post-processing chain (F-034, I-840), headless with a recording GL and fake buffers. */
class PostProcessingTest {

    final RenderTestKit kit = new RenderTestKit();
    final List<FakeBuffer> created = new ArrayList<>();
    final List<String> log = new ArrayList<>();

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
        GL20 recorder = HeadlessGdx.recorder(GL20.class, (name, args) -> { });
        Gdx.gl = recorder;
        Gdx.gl20 = recorder;
    }

    static Texture texture() {
        return new Texture(new GLOnlyTextureData(1, 1, 0, GL20.GL_RGBA, GL20.GL_RGBA, GL20.GL_UNSIGNED_BYTE));
    }

    final class FakeBuffer implements PostPipeline.Buffer {
        final int w;
        final int h;
        final boolean smooth;
        final Texture texture = texture();
        final String id;

        FakeBuffer(int w, int h, boolean smooth) {
            this.w = w;
            this.h = h;
            this.smooth = smooth;
            id = "buf" + created.size() + " " + w + "x" + h + (smooth ? " smooth" : "");
            created.add(this);
        }

        @Override
        public Texture texture() {
            return texture;
        }

        @Override
        public int width() {
            return w;
        }

        @Override
        public int height() {
            return h;
        }

        @Override
        public void begin() {
            log.add("begin " + id);
        }

        @Override
        public void end() {
            log.add("end " + id);
        }

        @Override
        public void dispose() {
            log.add("dispose " + id);
        }
    }

    GdxRenderer renderer(RenderMode mode) {
        return new GdxRenderer(320, 180, 16f, mode, new Color(0.1f, 0.2f, 0.3f, 1f), kit.time, kit.batch, kit.target,
                FakeBuffer::new);
    }

    /** A test effect: records its input and output, draws nothing. */
    final class Probe implements PostEffect {
        final String name;
        final PostStage stage;
        boolean on = true;
        final List<Object[]> runs = new ArrayList<>();

        Probe(String name, PostStage stage) {
            this.name = name;
            this.stage = stage;
        }

        @Override
        public PostStage stage() {
            return stage;
        }

        @Override
        public boolean active() {
            return on;
        }

        @Override
        public void apply(PostContext context, Texture input, PostBuffer output) {
            runs.add(new Object[] {input, output, context.width(), context.height()});
            log.add(name + " -> " + ((FakeBuffer) output).id);
            context.begin(output, null);
            context.draw(input);
            context.end();
        }
    }

    @Test
    void anEmptyOrInactiveChainCostsNothing() {
        for (RenderMode mode : RenderMode.values()) {
            GdxRenderer r = renderer(mode);
            Probe off = r.post().add(new Probe("off", PostStage.WORLD));
            off.on = false;
            r.beginFrame();
            r.endFrame();
            r.post().enabled = false;
            off.on = true;
            r.beginFrame();
            r.endFrame();
            assertThat(created).as(mode.name()).isEmpty();
            assertThat(off.runs).isEmpty();
            assertThat(r.postPassesLastFrame()).isZero();
        }
    }

    @Test
    void theNoPostFrameIsUnchanged() {
        GdxRenderer plain = renderer(RenderMode.PIXEL_PERFECT);
        plain.beginFrame();
        plain.endFrame();
        List<String> before = kit.calls.stream().map(RenderTestKit.Call::name).toList();
        kit.calls.clear();
        GdxRenderer withEmpty = renderer(RenderMode.PIXEL_PERFECT);
        withEmpty.post().add(new Probe("off", PostStage.SCREEN)).on = false;
        withEmpty.beginFrame();
        withEmpty.endFrame();
        assertThat(kit.calls.stream().map(RenderTestKit.Call::name).toList()).isEqualTo(before);
    }

    @Test
    void worldEffectsPingPongAtTheVirtualResolutionThenScreenEffectsAtTheWindowSize() {
        GdxRenderer r = renderer(RenderMode.PIXEL_PERFECT);
        r.resize(1280, 720);   // scale 4
        kit.target.region.setTexture(texture());
        Probe w1 = r.post().add(new Probe("w1", PostStage.WORLD));
        Probe s1 = r.post().add(new Probe("s1", PostStage.SCREEN));
        Probe w2 = r.post().add(new Probe("w2", PostStage.WORLD));
        r.beginFrame();
        r.endFrame();
        // WORLD stage in order, alternating two buffers at 320x180, nearest filtered
        assertThat(w1.runs.get(0)[0]).isSameAs(kit.target.region.getTexture());
        FakeBuffer a = (FakeBuffer) w1.runs.get(0)[1];
        FakeBuffer b = (FakeBuffer) w2.runs.get(0)[1];
        assertThat(a).isNotSameAs(b);
        assertThat(w2.runs.get(0)[0]).isSameAs(a.texture());
        assertThat(a.w).isEqualTo(320);
        assertThat(a.smooth).isFalse();
        assertThat(w1.runs.get(0)[2]).isEqualTo(320);
        // SCREEN: the scaled copy at 1280x720, then the effect at full size
        FakeBuffer out = (FakeBuffer) s1.runs.get(0)[1];
        assertThat(out.w).isEqualTo(1280);
        assertThat(out.smooth).isTrue();
        assertThat(s1.runs.get(0)[2]).isEqualTo(1280);
        assertThat(log.indexOf("w2 -> " + b.id)).isLessThan(log.indexOf("s1 -> " + out.id));
        assertThat(r.postPassesLastFrame()).isZero();   // counted at the next frame start
        r.beginFrame();
        assertThat(r.postPassesLastFrame()).isEqualTo(3);
        r.endFrame();
        int buffers = created.size();
        r.beginFrame();
        r.endFrame();
        assertThat(created).as("buffers are reused").hasSize(buffers);
    }

    @Test
    void smoothModeDrawsTheWorldIntoABufferOnlyWhileEffectsAreActive() {
        GdxRenderer r = renderer(RenderMode.SMOOTH);
        r.resize(1280, 720);
        Probe p = r.post().add(new Probe("p", PostStage.WORLD));
        r.beginFrame();
        r.endFrame();
        assertThat(p.runs).hasSize(1);
        FakeBuffer world = created.get(0);
        assertThat(log.get(0)).isEqualTo("begin " + world.id);
        assertThat(p.runs.get(0)[0]).isSameAs(world.texture());
        log.clear();
        p.on = false;
        r.beginFrame();
        r.endFrame();
        assertThat(log).isEmpty();
    }

    @Test
    void adjacentGradingEffectsMergeIntoOnePass() {
        PostPipeline pipeline = new PostPipeline(kit.batch, FakeBuffer::new);
        PostProcessing post = new PostProcessing();
        ColorGrade grade = post.add(new ColorGrade());
        Vignette vignette = post.add(new Vignette());
        Probe screen = post.add(new Probe("screen", PostStage.SCREEN));   // other stage: does not break adjacency
        FilmGrain grain = post.add(new FilmGrain());
        grain.stage = PostStage.WORLD;
        Bloom bloom = post.add(new Bloom());
        ChromaticAberration ca = post.add(new ChromaticAberration());
        ca.stage = PostStage.WORLD;
        Vignette off = post.add(new Vignette());
        off.enabled = false;

        List<List<PostEffect>> plan = pipeline.plan(post, PostStage.WORLD);
        assertThat(plan).hasSize(3);
        assertThat(plan.get(0)).containsExactly(grade, vignette, grain);
        assertThat(plan.get(1)).containsExactly(bloom);
        assertThat(plan.get(2)).containsExactly(ca);
        assertThat(pipeline.plan(post, PostStage.SCREEN)).hasSize(1);
        assertThat(pipeline.plan(post, PostStage.SCREEN).get(0)).containsExactly(screen);
        post.enabled = false;
        assertThat(pipeline.plan(post, PostStage.WORLD)).isEmpty();
    }

    @Test
    void effectsAreBuiltFromJson() {
        PostProcessing post = new PostProcessing();
        post.addFromJson(new JsonReader().parse("""
                [ { "type": "Bloom", "threshold": 0.8, "intensity": 1.5 },
                  { "type": "Vignette", "intensity": 0.3, "color": [0.1, 0, 0.2] },
                  { "type": "GodRays", "sourceX": 12, "samples": 24 },
                  { "type": "Nope" },
                  { "type": "FilmGrain", "strength": 0.1, "stage": "WORLD", "unknownField": 1 } ]
                """));
        assertThat(post.effects()).hasSize(4);
        Bloom bloom = post.find(Bloom.class);
        assertThat(bloom.threshold).isEqualTo(0.8f);
        assertThat(bloom.intensity).isEqualTo(1.5f);
        Vignette v = post.find(Vignette.class);
        assertThat(v.intensity).isEqualTo(0.3f);
        assertThat(v.color.b).isEqualTo(0.2f);
        assertThat(post.find(GodRays.class).samples).isEqualTo(24);
        assertThat(post.find(FilmGrain.class).stage).isEqualTo(PostStage.WORLD);
        post.clear();
        assertThat(post.isEmpty()).isTrue();
    }

    @Test
    void shadersAvoidGlslEsReservedWords() throws Exception {
        List<String> reserved = List.of("packed", "input", "output", "filter", "sizeof", "cast", "namespace", "using",
                "class", "union", "enum", "typedef", "template", "this", "goto", "inline", "noinline", "volatile",
                "public", "static", "extern", "external", "interface", "long", "short", "double", "half", "fixed",
                "unsigned", "superp", "asm", "default", "switch", "hvec2", "fvec2", "sample");
        int checked = 0;
        for (java.lang.reflect.Field f : PostShaders.class.getFields()) {
            String source = (String) f.get(null);
            checked++;
            for (String word : reserved) {
                assertThat(source.matches("(?s).*\\b" + word + "\\b.*")).as(f.getName() + " uses " + word).isFalse();
            }
        }
        assertThat(checked).isEqualTo(5);
    }

    @Test
    void fogMergesWithTheGradeAndSetsItsUniforms() {
        PostPipeline pipeline = new PostPipeline(kit.batch, FakeBuffer::new);
        PostProcessing post = new PostProcessing();
        Fog fog = post.add(new Fog());
        ColorGrade grade = post.add(new ColorGrade());
        assertThat(pipeline.plan(post, PostStage.WORLD)).as("no fog: inactive").containsExactly(List.of(grade));
        fog.density = 0.5f;
        assertThat(pipeline.plan(post, PostStage.WORLD)).containsExactly(List.of(fog, grade));

        java.util.Map<String, float[]> set = new java.util.HashMap<>();
        com.badlogic.gdx.graphics.glutils.ShaderProgram shader = new com.badlogic.gdx.graphics.glutils.ShaderProgram(
                "void main(){}", "void main(){}") {
            @Override
            public void setUniformf(String name, float value) {
                set.put(name, new float[] {value});
            }

            @Override
            public void setUniformf(String name, float a, float b) {
                set.put(name, new float[] {a, b});
            }

            @Override
            public void setUniformf(String name, float a, float b, float c) {
                set.put(name, new float[] {a, b, c});
            }
        };
        fog.amount = 0.5f;
        fog.color.set(0.2f, 0.4f, 0.6f, 1f);
        fog.angle = 90f;
        fog.height = 0.4f;
        fog.uniforms(shader, null);
        assertThat(set.get("u_fog")).containsExactly(0.25f);
        assertThat(set.get("u_fogColor")).containsExactly(0.2f, 0.4f, 0.6f);
        assertThat(set.get("u_fogDrift")[0]).isCloseTo(0f, within(1e-6f));
        assertThat(set.get("u_fogDrift")[1]).isCloseTo(0.02f, within(1e-6f));
        assertThat(set.get("u_fogHeight")).containsExactly(0.4f);
        assertThat(set.get("u_fogScale")).containsExactly(3f);
        assertThat(PostShaders.GRADE).contains("uniform float u_fog;", "u_fogColor", "u_fogDrift", "u_fogHeight");

        PostProcessing fromJson = new PostProcessing();
        fromJson.addFromJson(new JsonReader().parse("[{\"type\": \"Fog\", \"density\": 0.3, \"height\": 0.5}]"));
        assertThat(fromJson.find(Fog.class).density).isEqualTo(0.3f);
        assertThat(fromJson.find(Fog.class).height).isEqualTo(0.5f);
    }
}
