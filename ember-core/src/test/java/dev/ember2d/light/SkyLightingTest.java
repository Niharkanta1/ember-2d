package dev.ember2d.light;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import dev.ember2d.climate.Climate;
import dev.ember2d.climate.ClimateFixtures;
import dev.ember2d.climate.ClimateFixtures.FakeAssets;
import dev.ember2d.climate.ClimateFixtures.RecordingEvents;
import dev.ember2d.climate.ClimateSettings;
import dev.ember2d.core.internal.TimeState;
import org.junit.jupiter.api.Test;

/** The sky on the lighting environment (F-039, I-1110); fixture spring noon is 13:00. */
class SkyLightingTest {

    final FakeAssets assets = new FakeAssets();
    final Climate climate;
    final LightingEnvironment environment = new LightingEnvironment();

    SkyLightingTest() {
        assets.put("climate.calendar", ClimateFixtures.CALENDAR);
        assets.put("climate.sky", ClimateFixtures.SKY);
        climate = new Climate(ClimateSettings.fromPrefix("climate"), assets, new RecordingEvents(),
                new TimeState(1f / 60f));
        environment.ambient.set(1f, 0.9f, 0.8f, 1f);   // the interior light
        environment.ambientIntensity = 0.5f;
        environment.sun.enabled = false;
    }

    void at(int hour, int minute) {
        climate.clock().set(1, 0, 1, hour * 60 + minute);
        climate.update(0f);
    }

    @Test
    void writesAmbientAndSunEveryFrameAndRestoresOnDispose() {
        at(13, 0);
        SkyLighting sky = new SkyLighting(climate, environment);
        assertThat(environment.ambientIntensity).isCloseTo(0.8f, within(1e-6f));
        assertThat(environment.ambient.r).isEqualTo(1f);
        assertThat(environment.sun.enabled).isTrue();
        assertThat(environment.sun.intensity).isCloseTo(1f, within(1e-6f));
        assertThat(environment.sun.angle).isCloseTo(270f, within(1e-4f));
        assertThat(environment.sun.shadowLength).isCloseTo(0.5f, within(1e-6f));
        assertThat(environment.sun.elevation).isCloseTo(0.9f, within(1e-6f));

        at(0, 0);   // the moon
        assertThat(environment.ambientIntensity).isCloseTo(0.2f, within(1e-6f));
        assertThat(environment.sun.intensity).isCloseTo(0.2f, within(1e-6f));
        assertThat(environment.sun.angle).isEqualTo(250f);

        sky.dispose();
        sky.dispose();
        assertThat(environment.ambientIntensity).isEqualTo(0.5f);
        assertThat(environment.sun.enabled).isFalse();
        at(13, 0);
        assertThat(environment.ambientIntensity).as("detached").isEqualTo(0.5f);
    }

    @Test
    void indoorsKeepsTheInteriorAndAddsTheWindowsShareOfTheSky() {
        at(13, 0);
        new SkyLighting(climate, environment);
        climate.setIndoors(true, 0.5f);
        climate.update(0f);
        // interior (1, 0.9, 0.8) x 0.5 plus sky white x 0.8 x 0.5
        assertThat(environment.ambientIntensity).isCloseTo(0.9f, within(1e-5f));
        assertThat(environment.ambient.g).isCloseTo(0.85f / 0.9f, within(1e-5f));
        assertThat(environment.ambient.b).isCloseTo(0.8f / 0.9f, within(1e-5f));
        assertThat(environment.sun.enabled).as("the interior's own directional light").isFalse();

        climate.setIndoors(false, 0f);
        climate.update(0f);
        assertThat(environment.ambientIntensity).isCloseTo(0.8f, within(1e-6f));
        assertThat(environment.sun.enabled).isTrue();
    }
}
