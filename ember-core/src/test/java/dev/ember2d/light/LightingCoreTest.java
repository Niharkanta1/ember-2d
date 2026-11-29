package dev.ember2d.light;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.light.internal.LightBuilder;
import org.junit.jupiter.api.Test;

/** The lighting core's logic (F-031, I-710): choosing and writing lights, the environment, settings. */
class LightingCoreTest {

    final World world = new World(false);
    final LightBuilder builder = new LightBuilder();
    final Rectangle view = new Rectangle(0f, 0f, 20f, 10f);

    int light(float x, float y, float radius) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, y);
        Light l = world.add(e, new Light());
        l.radius = radius;
        return e;
    }

    void build(int max, int maxShadowed) {
        builder.build(world, world.family(Light.class, Transform.class), 1f, view, max, maxShadowed);
    }

    @Test
    void lightsOutsideTheViewAreCulledAndDisabledOnesIgnored() {
        light(5f, 5f, 2f);
        light(-3f, 5f, 2f);       // reaches to x = -1: culled
        light(-1.5f, 5f, 2f);     // reaches to x = 0.5: kept
        int off = light(10f, 5f, 2f);
        world.get(off, Light.class).enabled = false;
        build(256, 32);

        assertThat(builder.total).isEqualTo(3);
        assertThat(builder.visible).isEqualTo(2);
        assertThat(builder.culled).isEqualTo(1);
        assertThat(builder.drawn).isEqualTo(2);
    }

    @Test
    void overBudgetKeepsHighPriorityThenTheNearest() {
        int far = light(1f, 1f, 1f);
        int near = light(10f, 5f, 1f);
        int important = light(19f, 9f, 1f);
        world.get(important, Light.class).priority = 5;
        light(15f, 5f, 1f);
        build(2, 32);

        assertThat(builder.drawn).isEqualTo(2);
        assertThat(builder.overBudget).isEqualTo(2);
        assertThat(builder.entity[0]).isEqualTo(important);
        assertThat(builder.entity[1]).isEqualTo(near);
        assertThat(far).isNotIn(builder.entity[0], builder.entity[1]);
    }

    @Test
    void shadowsGoToTheMostImportantLightsWithinTheirBudget() {
        int a = light(10f, 5f, 1f);
        int b = light(12f, 5f, 1f);
        int c = light(2f, 5f, 1f);
        world.get(c, Light.class).castShadows = false;
        build(256, 1);

        assertThat(builder.shadowedCount).isEqualTo(1);
        assertThat(builder.shadowsOverBudget).isEqualTo(1);
        assertThat(builder.entity[0]).isEqualTo(a);   // nearest the centre (10, 5)
        assertThat(builder.shadowed[0]).isTrue();
        assertThat(builder.entity[1]).isEqualTo(b);
        assertThat(builder.shadowed[1]).isFalse();
    }

    @Test
    void verticesCarryTheLightsShapeAndTurnWithTheEntity() {
        int e = light(4f, 3f, 2f);
        Light l = world.get(e, Light.class);
        l.type = LightType.SPOT;
        l.color.set(Color.RED);
        l.intensity = 2f;
        l.angle = 0f;
        l.followRotation = true;
        l.innerAngle = 10f;
        l.outerAngle = 20f;
        l.offset.set(1f, 0f);
        Transform t = world.get(e, Transform.class);
        t.rotation = 90f;
        t.previousRotation = 90f;
        build(256, 32);

        float[] v = builder.vertices;
        assertThat(builder.x[0]).isCloseTo(4f, within(1e-5f));    // offset (1, 0) turned 90 degrees: (0, 1)
        assertThat(builder.y[0]).isCloseTo(4f, within(1e-5f));
        assertThat(v[0]).isCloseTo(2f, within(1e-5f));             // first corner: (-1, -1) x radius 2
        assertThat(v[1]).isCloseTo(2f, within(1e-5f));
        assertThat(v[2]).isEqualTo(2f);                            // red x intensity 2
        assertThat(v[3]).isZero();
        assertThat(v[6]).isEqualTo(-1f);                           // light-space corner
        assertThat(v[8]).isCloseTo(MathUtils.cosDeg(10f), within(1e-5f));
        assertThat(v[9]).isCloseTo(MathUtils.cosDeg(20f), within(1e-5f));
        assertThat(v[11]).isEqualTo(1f);                           // spot
        assertThat(v[12]).isCloseTo(0f, within(1e-5f));             // aims up with the entity
        assertThat(v[13]).isCloseTo(1f, within(1e-5f));
        assertThat(v[14]).isEqualTo(2f);                           // radius for normal maps
        assertThat(LightBuilder.VERTEX_FLOATS).isEqualTo(16);
    }

    @Test
    void theEnvironmentFadesOnGameTimeTheShortWayRound() {
        LightingEnvironment env = new LightingEnvironment();
        env.ambient.set(1f, 1f, 1f, 1f);
        env.sun.enabled = true;
        env.sun.angle = 350f;
        LightingEnvironment night = new LightingEnvironment();
        night.ambient.set(0f, 0f, 0.2f, 1f);
        night.sun.enabled = true;
        night.sun.angle = 10f;
        env.transitionTo(night, 2f);
        env.update(1f);

        assertThat(env.inTransition()).isTrue();
        assertThat(env.ambient.r).isCloseTo(0.5f, within(1e-5f));
        assertThat(env.sun.angle).as("350 -> 10 through 0").isCloseTo(360f, within(1e-3f));
        env.update(0f);   // paused game: no progress
        assertThat(env.ambient.r).isCloseTo(0.5f, within(1e-5f));
        env.update(1.5f);
        assertThat(env.inTransition()).isFalse();
        assertThat(env.ambient.b).isCloseTo(0.2f, within(1e-5f));
    }

    @Test
    void aSunSwitchedOnFadesUpAndOneSwitchedOffFadesDown() {
        LightingEnvironment env = new LightingEnvironment();
        LightingEnvironment day = new LightingEnvironment();
        day.sun.enabled = true;
        day.sun.intensity = 0.8f;
        env.transitionTo(day, 1f);
        env.update(0.5f);
        assertThat(env.sun.enabled).isTrue();
        assertThat(env.sun.intensity).isCloseTo(0.4f, within(1e-5f));
        env.update(0.5f);

        LightingEnvironment dark = new LightingEnvironment();
        env.transitionTo(dark, 1f);
        env.update(0.5f);
        assertThat(env.sun.enabled).isTrue();
        assertThat(env.sun.intensity).isCloseTo(0.4f, within(1e-5f));
        env.update(0.5f);
        assertThat(env.sun.enabled).isFalse();
    }

    /** GLSL ES 1.00 reserves words desktop GLSL accepts (S-05 found "packed" only on the emulator). */
    @Test
    void shadersAvoidGlslEsReservedWords() throws Exception {
        java.util.List<String> reserved = java.util.List.of("packed", "input", "output", "filter", "sizeof", "cast",
                "namespace", "using", "class", "union", "enum", "typedef", "template", "this", "goto", "inline",
                "noinline", "volatile", "public", "static", "extern", "external", "interface", "long", "short",
                "double", "half", "fixed", "unsigned", "superp", "asm", "default", "switch", "hvec2", "fvec2");
        for (java.lang.reflect.Field f : dev.ember2d.light.internal.LightShaders.class.getFields()) {
            String source = (String) f.get(null);
            for (String word : reserved) {
                assertThat(source.matches("(?s).*\\b" + word + "\\b.*")).as(f.getName() + " uses " + word).isFalse();
            }
        }
    }

    @Test
    void settingsAreValidated() {
        LightingSettings s = new LightingSettings();
        s.validate();
        s.lightmapScale = 0.3f;
        assertThatThrownBy(s::validate).hasMessageContaining("lightmapScale");
        s.lightmapScale = 0.5f;
        s.maxLights = LightingSettings.MAX_LIGHTS_LIMIT + 1;
        assertThatThrownBy(s::validate).hasMessageContaining("maxLights");
        s.maxLights = 10;
        s.bands = -1;
        assertThatThrownBy(s::validate).hasMessageContaining("bands");
    }
}
