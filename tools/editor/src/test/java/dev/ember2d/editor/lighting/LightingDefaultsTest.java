package dev.ember2d.editor.lighting;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.editor.scene.SceneLightingDocument;
import dev.ember2d.light.CompositeMode;
import dev.ember2d.light.DirectionalLight;
import dev.ember2d.light.LightingEnvironment;
import dev.ember2d.light.LightingSettings;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

/** The defaults Scene Settings shows for an unset lighting value are the runtime's (F-060). */
class LightingDefaultsTest {

    @Test
    void sectionDefaultsMatchTheRuntime() {
        LightingEnvironment env = new LightingEnvironment();
        assertThat(SceneLightingSection.AMBIENT).containsExactly(env.ambient.r, env.ambient.g, env.ambient.b,
                env.ambient.a);
        assertThat(SceneLightingSection.AMBIENT_INTENSITY).isEqualTo(env.ambientIntensity);
        DirectionalLight sun = new DirectionalLight();
        assertThat(sun.enabled).isFalse();
        assertThat(SceneLightingSection.SUN_COLOR).containsExactly(sun.color.r, sun.color.g, sun.color.b,
                sun.color.a);
        assertThat(SceneLightingSection.SUN_INTENSITY).isEqualTo(sun.intensity);
        assertThat(SceneLightingSection.SUN_ANGLE).isEqualTo(sun.angle);
        assertThat(sun.castShadows).isTrue();
        assertThat(SceneLightingSection.SUN_SHADOW_LENGTH).isEqualTo(sun.shadowLength);
        assertThat(SceneLightingSection.SUN_SOURCE_SPREAD).isEqualTo(sun.sourceSpread);
        assertThat(SceneLightingSection.SUN_SHADOW_LAYERS).isEqualTo(sun.shadowLayers);
        assertThat(SceneLightingSection.SUN_ELEVATION).isEqualTo(sun.elevation);
        LightingSettings settings = new LightingSettings();
        assertThat(settings.normalMaps).isFalse();
        assertThat(settings.bands).isZero();
        assertThat(settings.lightmapScale).isEqualTo(1f);
        assertThat(settings.compositeLayer).isEqualTo(SceneLightingDocument.EMPTY.compositeLayerOrDefault());
        assertThat(SceneLightingDocument.MODES.get(0)).isEqualTo(settings.mode.name());
        assertThat(SceneLightingDocument.MODES)
                .containsExactlyElementsOf(Arrays.stream(CompositeMode.values()).map(Enum::name).toList());
    }
}
