package dev.ember2d.climate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.GLOnlyTextureData;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.Disposable;
import dev.ember2d.HeadlessGdx;
import dev.ember2d.climate.ClimateFixtures.FakeAssets;
import dev.ember2d.climate.ClimateFixtures.FakeDevice;
import dev.ember2d.climate.ClimateFixtures.RecordingEvents;
import dev.ember2d.climate.WeatherTest.FakeAudio;
import dev.ember2d.core.Phase;
import dev.ember2d.core.internal.GameLoop;
import dev.ember2d.core.internal.TimeState;
import dev.ember2d.render.post.ColorGrade;
import dev.ember2d.render.post.Fog;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Weather effects (F-039, I-1130): precipitation, lightning, fog, cloud shadows; summer day 1 is always clear. */
class ClimateEffectsTest {

    static final String WEATHER = ClimateFixtures.WEATHER
            .replace("\"rain\": {\"sound\": \"sfx.rain\"}",
                    "\"rain\": {\"sound\": \"sfx.rain\", \"wind\": {\"direction\": 180}}")
            .replace("\"storm\": {\"sound\": \"sfx.storm\"}",
                    "\"storm\": {\"sound\": \"sfx.storm\", \"lightning\": {\"thunderSound\": \"sfx.thunder\"}}")
            .replace("\"transitionMinutes\": 20,", "\"transitionMinutes\": 20, \"effects\": {\"rain\": \"fx/drop\", "
                    + "\"snow\": \"fx/flake\", \"splash\": \"fx/splash\", \"bolt\": \"fx/bolt\"},");

    @BeforeAll
    static void gdx() {
        HeadlessGdx.install();
    }

    @AfterAll
    static void clear() {
        HeadlessGdx.clear();
    }

    final FakeAssets assets = new FakeAssets();
    final FakeAudio audio = new FakeAudio();
    final TimeState time = new TimeState(1f / 60f);
    final Climate climate;
    final GameLoop loop;
    final Texture texture = new Texture(new GLOnlyTextureData(64, 64, 0, GL20.GL_RGBA, GL20.GL_RGBA,
            GL20.GL_UNSIGNED_BYTE));
    final Matrix4 view = new Matrix4().setToOrtho2D(10f, 5f, 20f, 11.25f);

    ClimateEffectsTest() {
        assets.put("climate.calendar", ClimateFixtures.CALENDAR);
        assets.put("climate.sky", ClimateFixtures.SKY);
        assets.put("climate.weather", WEATHER);
        for (String id : new String[] {"sfx.rain", "sfx.storm", "sfx.thunder", "fx"}) {
            assets.put(id, "{}");
        }
        assets.regions.put("fx/drop", new TextureRegion(texture, 0, 0, 1, 8));
        assets.regions.put("fx/flake", new TextureRegion(texture, 2, 0, 2, 2));
        assets.regions.put("fx/splash", new TextureRegion(texture, 4, 0, 4, 2));
        assets.regions.put("fx/bolt", new TextureRegion(texture, 8, 0, 8, 32));
        climate = new Climate(ClimateSettings.fromPrefix("climate"), assets, new RecordingEvents(), time, audio,
                new FakeDevice(20_000, 0, 0));
        loop = new GameLoop(() -> Math.round(1_000_000_000d / 60d), time, phase -> {
            if (phase == Phase.UPDATE) {
                climate.update(time.delta());
            }
        }, 5);
        climate.clock().set(1, 1, 1, 600f);   // summer: clear unless forced
        climate.clock().setSpeed(0f);
    }

    void frames(int n) {
        for (int i = 0; i < n; i++) {
            loop.frame();
        }
    }

    CountingBatch batch() {
        return new CountingBatch(view, null);
    }

    int draw(PrecipitationLayer layer, CountingBatch batch) {
        batch.begin();
        layer.drawLayer("weather", batch);
        batch.end();
        return batch.renderCalls;
    }

    @Test
    void rainIsOneDrawCallSizedByDensityAndTheLimit() {
        climate.weather().force("rain", 0f);
        frames(2);
        PrecipitationLayer layer = new PrecipitationLayer(climate, assets, "weather", 1000, 3000);
        CountingBatch batch = batch();
        layer.drawLayer("other", batch);
        assertThat(layer.drawnLastFrame()).as("another layer").isZero();
        assertThat(draw(layer, batch)).as("draw calls").isEqualTo(1);
        assertThat(layer.drawnLastFrame()).isEqualTo(600);   // rain density 0.6

        PrecipitationLayer phone = new PrecipitationLayer(climate, assets, "weather", 2000, PrecipitationLayer.MOBILE_LIMIT);
        climate.weather().force("storm", 0f);
        frames(2);
        assertThat(phone.capacity()).isEqualTo(800);
        draw(phone, batch);
        assertThat(phone.drawnLastFrame()).as("storm density 1, the phone limit").isEqualTo(800);
        phone.setMaxDrops(100);
        draw(phone, batch);
        assertThat(phone.drawnLastFrame()).isEqualTo(100);

        climate.setIndoors(true, 0.5f);
        draw(layer, batch);
        assertThat(layer.drawnLastFrame()).as("indoors").isZero();
    }

    @Test
    void dropsStayInTheViewSlantWithTheWindAndSplash() {
        climate.weather().force("rain", 0f);   // the test's rain blows west (180 degrees)
        frames(2);
        PrecipitationLayer layer = new PrecipitationLayer(climate, assets, "weather", 200, 3000);
        List<float[]> draws = new ArrayList<>();
        Batch recorder = recorder(draws);
        for (int i = 0; i < 120; i++) {   // two seconds: every drop has wrapped
            frames(1);
            draws.clear();
            layer.drawLayer("weather", recorder);
        }
        List<float[]> drops = draws.stream().filter(d -> d[4] > 0.3f).toList();   // splashes are shorter
        assertThat(drops).hasSize(120);
        for (float[] d : drops) {
            float cx = d[0] + d[2];
            float cy = d[1] + d[3];
            assertThat(cx).isBetween(10f, 30f);
            assertThat(cy).isBetween(5f, 16.25f);
            assertThat(d[5]).as("rotation: slanted against the west wind").isNegative();
        }
        assertThat(draws.size()).as("splashes where rain lands").isGreaterThan(drops.size());
    }

    @Test
    void lightningFlashesTheLightAndTheGradeThunderFollowsAndABoltShows() {
        dev.ember2d.light.LightingEnvironment env = new dev.ember2d.light.LightingEnvironment();
        Disposable sky = lighting(env);
        ColorGrade grade = new ColorGrade();
        SkyGrade skyGrade = new SkyGrade(climate, grade);
        skyGrade.darkening = 0f;
        climate.weather().force("storm", 0f);
        frames(2);
        PrecipitationLayer layer = new PrecipitationLayer(climate, assets, "weather", 10, 3000);
        List<float[]> draws = new ArrayList<>();
        Batch recorder = recorder(draws);
        float calmAmbient = env.ambientIntensity;
        float calmExposure = grade.exposure;
        boolean struck = false;
        for (int i = 0; i < 60 * 120 && !struck; i++) {
            frames(1);
            struck = climate.weather().struckThisFrame();
        }
        assertThat(struck).isTrue();
        float flash = climate.weather().lightningFlash();
        assertThat(flash).isCloseTo(0.9f, within(1e-4f));
        assertThat(env.ambientIntensity).isGreaterThan(calmAmbient + 0.5f);
        assertThat(grade.exposure).isCloseTo(calmExposure * (1f + 0.8f * 0.9f), within(0.01f));
        draws.clear();
        layer.drawLayer("weather", recorder);
        assertThat(draws).as("a bolt from the top of the view").anySatisfy(d -> assertThat(d[1] + d[4])
                .isCloseTo(16.25f, within(1e-3f)));
        audio.take();
        frames(60 * 4);   // thunder comes 0.5 to 3 seconds later
        assertThat(audio.take()).filteredOn(c -> c.startsWith("play")).first().isEqualTo("play sfx.thunder 1.00");
        sky.dispose();
        skyGrade.dispose();
    }

    @Test
    void fogFollowsTheWeatherAndClearsIndoors() {
        Fog fog = new Fog();
        Disposable handle = climate.attachFog(fog);
        assertThat(fog.density).isZero();
        assertThat(fog.active()).isFalse();
        climate.weather().force("fog", 0f);
        frames(2);
        assertThat(fog.density).isCloseTo(0.6f, within(1e-6f));
        assertThat(fog.color).isEqualTo(Color.valueOf("c8ccd4"));
        assertThat(fog.active()).isTrue();
        climate.setIndoors(true, 1f);
        frames(1);
        assertThat(fog.density).isZero();
        climate.setIndoors(false, 0f);
        frames(1);
        handle.dispose();
        assertThat(fog.density).isZero();
        frames(1);
        assertThat(fog.density).as("detached").isZero();
    }

    @Test
    void cloudShadowsDriftWithTheWindOnCloudyDays() {
        dev.ember2d.light.LightingEnvironment env = new dev.ember2d.light.LightingEnvironment();
        Disposable sky = lighting(env);
        assertThat(env.sun.cloudShadows).isZero();
        climate.weather().force("cloudy", 0f);
        frames(2);
        assertThat(env.sun.cloudShadows).isCloseTo(0.45f, within(1e-6f));
        assertThat(env.sun.cloudScale).isCloseTo(14f, within(1e-6f));
        float x = env.sun.cloudOffsetX;
        float y = env.sun.cloudOffsetY;
        frames(60);
        assertThat(Math.abs(env.sun.cloudOffsetX - x) + Math.abs(env.sun.cloudOffsetY - y)).as("drifted")
                .isGreaterThan(0.05f);
        sky.dispose();
    }

    @Test
    void windDrivesSwayingSprites() {
        dev.ember2d.render.RenderTestKit kit = new dev.ember2d.render.RenderTestKit();
        dev.ember2d.render.SpriteRenderSystem sprites = new dev.ember2d.render.SpriteRenderSystem(
                new dev.ember2d.ecs.World(false), kit.renderer(dev.ember2d.render.RenderMode.PIXEL_PERFECT), null,
                kit.time);
        Disposable wind = climate.attachWind(sprites);
        climate.weather().force("sandstorm", 0f);   // blows north: sway, no lean
        frames(2);
        float strength = climate.weather().windStrength();
        assertThat(sprites.windScale()).isCloseTo(1f + 3f * strength, within(1e-5f));
        assertThat(sprites.windLean()).isCloseTo(0f, within(1e-5f));
        climate.weather().force("rain", 0f);   // west
        frames(2);
        assertThat(sprites.windLean()).isNegative();
        climate.setIndoors(true, 0f);
        frames(1);
        assertThat(sprites.windScale()).isEqualTo(1f);
        assertThat(sprites.windLean()).isZero();
        climate.setIndoors(false, 0f);
        frames(1);
        wind.dispose();
        assertThat(sprites.windScale()).isEqualTo(1f);
    }

    @Test
    void drawingRainAllocatesNothing() {
        climate.weather().force("storm", 0f);
        frames(2);
        PrecipitationLayer layer = new PrecipitationLayer(climate, assets, "weather", 3000, 3000);
        CountingBatch batch = batch();
        for (int i = 0; i < 100; i++) {
            frames(1);
            draw(layer, batch);
        }
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long tid = Thread.currentThread().getId();
        long allocated = 0;
        for (int i = 0; i < 300; i++) {   // the batch's flush goes to a proxy GL that allocates: measure the layer only
            batch.begin();
            long before = mx.getThreadAllocatedBytes(tid);
            layer.drawLayer("weather", batch);
            allocated += mx.getThreadAllocatedBytes(tid) - before;
            batch.end();
        }
        assertThat(allocated).as("bytes allocated drawing 300 frames of 3,000 drops").isLessThan(8 * 1024);
    }

    Disposable lighting(dev.ember2d.light.LightingEnvironment env) {
        return dev.ember2d.light.SkyLightingAccess.create(climate, env);
    }

    Batch recorder(List<float[]> draws) {
        return new CountingBatch(view, draws);
    }
}
