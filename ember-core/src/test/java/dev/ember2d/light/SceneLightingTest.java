package dev.ember2d.light;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.Color;
import dev.ember2d.HeadlessGdx;
import dev.ember2d.data.SceneLightingData;
import dev.ember2d.data.SceneLightingDataAccess;
import dev.ember2d.ecs.World;
import dev.ember2d.render.RenderMode;
import dev.ember2d.render.RenderTestKit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** A scene's lighting block applied to settings and a lighting (F-060), headless. */
class SceneLightingTest {

    final RenderTestKit kit = new RenderTestKit();

    @BeforeAll
    static void gdx() {
        HeadlessGdx.install();
    }

    @AfterAll
    static void clear() {
        HeadlessGdx.clear();
    }

    static SceneLightingData parse(String json) {
        List<String> problems = new ArrayList<>();
        SceneLightingData data = SceneLightingDataAccess.parse(json, problems);
        assertThat(problems).isEmpty();
        return data;
    }

    @Test
    void noBlockMeansTheDefaults() {
        LightingSettings s = SceneLighting.settings(null);
        LightingSettings defaults = new LightingSettings();
        assertThat(s.compositeLayer).isEqualTo(defaults.compositeLayer);
        assertThat(s.mode).isEqualTo(defaults.mode);
        LightingEnvironment env = new LightingEnvironment();
        SceneLighting.environment(null, env);
        assertThat(env.ambient).isEqualTo(Color.WHITE);
    }

    @Test
    void theBlockSetsOnlyWhatItNames() {
        SceneLightingData block = parse("""
                { "ambient": "#4a4670ff", "normalMaps": true, "bands": 4, "mode": "MULTIPLY_2X",
                  "lightmapScale": 0.5, "compositeLayer": "glow",
                  "sun": { "enabled": true, "angle": 200, "elevation": 0.3 } }
                """);
        LightingSettings s = SceneLighting.settings(block);
        assertThat(s.normalMaps).isTrue();
        assertThat(s.bands).isEqualTo(4);
        assertThat(s.mode).isEqualTo(CompositeMode.MULTIPLY_2X);
        assertThat(s.lightmapScale).isEqualTo(0.5f);
        assertThat(s.compositeLayer).isEqualTo("glow");
        assertThat(s.maxLights).isEqualTo(new LightingSettings().maxLights);
        s.validate();

        LightingEnvironment env = new LightingEnvironment();
        SceneLighting.environment(block, env);
        assertThat(env.ambient).isEqualTo(Color.valueOf("4a4670ff"));
        assertThat(env.ambientIntensity).isEqualTo(1f);
        assertThat(env.sun.enabled).isTrue();
        assertThat(env.sun.angle).isEqualTo(200f);
        assertThat(env.sun.elevation).isEqualTo(0.3f);
        assertThat(env.sun.intensity).isEqualTo(new DirectionalLight().intensity);
    }

    @Test
    void applySetsTheLightingsEnvironment() {
        SceneLightingData block = parse("{ \"ambient\": \"#102030\", \"ambientIntensity\": 0.5 }");
        Lighting lighting = new Lighting(new World(false), kit.renderer(RenderMode.PIXEL_PERFECT), kit.time,
                SceneLighting.settings(block));
        SceneLighting.apply(block, lighting, null);
        assertThat(lighting.environment().ambient).isEqualTo(Color.valueOf("102030ff"));
        assertThat(lighting.environment().ambientIntensity).isEqualTo(0.5f);
        SceneLighting.apply(null, lighting, null);
        assertThat(lighting.environment().ambientIntensity).isEqualTo(0.5f);
        lighting.dispose();
    }

    @Test
    void everyModeNameIsACompositeMode() {
        assertThat(SceneLightingData.MODES)
                .containsExactlyInAnyOrderElementsOf(Arrays.stream(CompositeMode.values()).map(Enum::name).toList());
    }
}
