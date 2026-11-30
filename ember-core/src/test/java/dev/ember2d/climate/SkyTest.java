package dev.ember2d.climate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember2d.climate.ClimateFixtures.FakeAssets;
import dev.ember2d.climate.ClimateFixtures.FakeDevice;
import dev.ember2d.climate.ClimateFixtures.RecordingEvents;
import dev.ember2d.core.internal.TimeState;
import dev.ember2d.render.post.ColorGrade;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Test;

/**
 * The sky (F-039, I-1110). Fixture spring: sunrise 06:00, sunset 20:00, twilight 60, so light from 05:00 to 21:00 and
 * noon at 13:00; keyframes at 00:00, 05:00, 13:00 and 21:00.
 */
class SkyTest {

    final FakeAssets assets = new FakeAssets();
    final RecordingEvents events = new RecordingEvents();
    final Climate climate;

    SkyTest() {
        assets.put("climate.calendar", ClimateFixtures.CALENDAR);
        assets.put("climate.sky", ClimateFixtures.SKY);
        climate = new Climate(ClimateSettings.fromPrefix("climate"), assets,
                events, new TimeState(1f / 60f), new FakeDevice(20_000, 0, 0));
    }

    Sky at(int seasonIndex, int hour, int minute) {
        climate.clock().set(1, seasonIndex, 1, hour * 60 + minute);
        climate.update(0f);
        return climate.sky();
    }

    @Test
    void keyframesBlendBetweenTheirTimes() {
        Sky sky = at(0, 6, 0);   // 1/8 of the way from 05:00 to 13:00
        assertThat(sky.ambientIntensity()).isCloseTo(0.3625f, within(1e-5f));
        assertThat(sky.ambient().r).isCloseTo(0.25098f + (1f - 0.25098f) * 0.125f, within(1e-4f));
        assertThat(sky.temperature()).isCloseTo(0.2f * 0.875f, within(1e-5f));
        float daylight = MathUtils.sin(MathUtils.PI * 60f / 960f);
        assertThat(sky.daylight()).isCloseTo(daylight, within(1e-5f));
        float moonWeight = 1f - daylight / Sky.MOON_HANDOVER;
        assertThat(sky.sun().moon).isFalse();
        assertThat(sky.sun().intensity).isCloseTo(0.125f * (1f - 2f * moonWeight), within(1e-5f));
        assertThat(sky.sun().angle).as("sunrise: light travels west").isCloseTo(180f, within(1e-4f));
        assertThat(sky.sun().shadowLength).isCloseTo(4f - 3.5f * 0.125f, within(1e-5f));

        sky = at(0, 13, 0);   // noon
        assertThat(sky.ambientIntensity()).isCloseTo(0.8f, within(1e-6f));
        assertThat(sky.sun().intensity).isCloseTo(1f, within(1e-6f));
        assertThat(sky.daylight()).isCloseTo(1f, within(1e-6f));
        assertThat(sky.exposure()).isCloseTo(1.1f, within(1e-6f));
        assertThat(sky.sun().angle).as("noon: straight down").isCloseTo(270f, within(1e-4f));
        assertThat(sky.sun().shadowLength).isCloseTo(0.5f, within(1e-6f));
    }

    @Test
    void theSunSwingsAndShadowsLengthenTowardsDusk() {
        float morning = at(0, 9, 0).sun().angle;
        float afternoon = at(0, 17, 0).sun().angle;
        float evening = at(0, 19, 30).sun().angle;
        assertThat(morning).isBetween(180f, 270f);
        assertThat(afternoon).isBetween(270f, 360f);
        assertThat(evening).isGreaterThan(afternoon);
        assertThat(at(0, 19, 30).sun().shadowLength).isGreaterThan(at(0, 15, 0).sun().shadowLength);
    }

    @Test
    void theMoonLightsTheNightAndTheLastKeyframeBlendsAcrossMidnight() {
        Sky sky = at(0, 0, 0);
        assertThat(sky.ambientIntensity()).isCloseTo(0.2f, within(1e-6f));
        assertThat(sky.daylight()).isZero();
        assertThat(sky.sun().moon).isTrue();
        assertThat(sky.sun().intensity).isCloseTo(0.2f, within(1e-6f));
        assertThat(sky.sun().angle).isEqualTo(250f);
        assertThat(sky.sun().color).isEqualTo(Color.valueOf("8090c0"));

        sky = at(0, 23, 0);   // 2/3 of the way from 21:00 to midnight
        assertThat(sky.ambientIntensity()).isCloseTo(0.3f - 0.1f * (2f / 3f), within(1e-5f));
        assertThat(sky.temperature()).isCloseTo(0.4f - 0.8f * (2f / 3f), within(1e-5f));
    }

    @Test
    void theHandoverNeverShowsTheMoonAndSunAtOnce() {
        climate.clock().set(1, 0, 1, 290f);
        climate.clock().setSpeed(60f);
        boolean sawMoon = false;
        boolean sawSun = false;
        float lowest = Float.MAX_VALUE;
        for (int i = 0; i < 600; i++) {   // 04:50 to 05:50 in 0.1-minute steps
            climate.update(0.1f / 60f);
            Sky sky = climate.sky();
            sawMoon |= sky.sun().moon;
            sawSun |= !sky.sun().moon;
            lowest = Math.min(lowest, sky.sun().intensity);
        }
        assertThat(sawMoon).isTrue();
        assertThat(sawSun).isTrue();
        assertThat(lowest).as("faded out where the light switches").isLessThan(0.01f);
    }

    @Test
    void seasonsHaveTheirOwnSunriseAndKeyframes() {
        Sky winterNoon = at(3, 12, 15);   // winter: 07:30 to 17:00, noon 12:15
        assertThat(winterNoon.ambientIntensity()).isCloseTo(0.6f, within(1e-6f));
        assertThat(winterNoon.sun().intensity).isCloseTo(0.5f, within(1e-6f));
        assertThat(winterNoon.sun().angle).isCloseTo(270f, within(1e-4f));
        assertThat(winterNoon.daylight()).isCloseTo(1f, within(1e-6f));
        assertThat(at(3, 6, 0).daylight()).as("still night in winter at 06:00").isZero();
        assertThat(at(0, 6, 0).daylight()).as("dawn in spring at 06:00").isPositive();
    }

    @Test
    void skyGradeDarkensUnlitGamesAndRestoresTheGrade() {
        at(0, 0, 0);
        ColorGrade grade = new ColorGrade();
        grade.contrast = 1.2f;
        SkyGrade skyGrade = new SkyGrade(climate, grade);
        Sky sky = climate.sky();
        float level = 0.2f * luminance(Color.valueOf("202040")) + 0.2f * luminance(Color.valueOf("8090c0"));
        assertThat(grade.exposure).isCloseTo(level, within(1e-5f));
        assertThat(grade.temperature).isCloseTo(-0.4f, within(1e-6f));
        assertThat(grade.saturation).isCloseTo(0.7f, within(1e-6f));

        skyGrade.darkening = 0f;
        climate.update(0f);
        assertThat(grade.exposure).isCloseTo(sky.exposure(), within(1e-6f));

        skyGrade.darkening = 1f;
        climate.setIndoors(true, 0.5f);
        climate.update(0f);
        assertThat(grade.exposure).isCloseTo(MathUtils.lerp(1f, level, 0.5f), within(1e-5f));

        skyGrade.dispose();
        assertThat(grade.exposure).isEqualTo(1f);
        assertThat(grade.temperature).isZero();
        assertThat(grade.contrast).isEqualTo(1.2f);
        climate.clock().setSpeed(600f);
        climate.update(1f);
        assertThat(grade.temperature).as("detached").isZero();
    }

    @Test
    void indoorsIsAFlagTheBridgesRead() {
        climate.setIndoors(true, 0.25f);
        assertThat(climate.isIndoors()).isTrue();
        assertThat(climate.sky().indoors()).isTrue();
        assertThat(climate.sky().windowLight()).isEqualTo(0.25f);
        assertThatThrownBy(() -> climate.setIndoors(true, 1.5f)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void everySkyProblemIsListedWithItsPath() {
        ClimateDataException e = catchThrowableOfType(ClimateDataException.class, () -> SkyData.parse(
                new JsonReader().parse("""
                        {"version": 1,
                         "keyframes": [{"at": "noon", "ambient": "#ffffff", "ambientIntensity": 1},
                                       {"at": "sunrise", "ambient": "white", "ambientIntensity": 1},
                                       {"at": "teatime", "ambientIntensity": 1},
                                       {"at": "sunset+300", "ambient": "#000000", "ambientIntensity": 1}],
                         "moon": {"intensity": -1},
                         "seasons": {"monsoon": {"keyframes": []}, "winter": {"keyframes": []}}}
                        """), "climate/sky.json", ClimateFixtures.calendar()));
        assertThat(e.getMessage()).startsWith("Bad climate data climate/sky.json:");
        assertThat(e.problems()).contains(
                "keyframes[1].ambient: must be a colour \"#rrggbb\" or \"#rrggbbaa\"",
                "keyframes[2].at: must be sunrise, sunset, noon, midnight or HH:MM, optionally +N or -N minutes",
                "keyframes[2].ambient: is missing",
                "moon.intensity: must be >= 0",
                "seasons.monsoon: unknown season (the calendar has spring, summer, autumn, winter)",
                "seasons.winter.keyframes: must be a non-empty array",
                "keyframes[1].at: \"sunrise\" is 06:00 in spring, not after the keyframe before it (13:00); "
                        + "keyframes must be in time order",
                "keyframes[3].at: \"sunset+300\" falls outside the day in summer (+1 day 02:00)");
    }

    @Test
    void timesResolvePerSeason() {
        Calendar c = ClimateFixtures.calendar();
        assertThat(SkyData.resolveTime("sunrise-60", c, 0)).isEqualTo(300);
        assertThat(SkyData.resolveTime("sunset+30", c, 3)).isEqualTo(1050);
        assertThat(SkyData.resolveTime("noon", c, 1)).isEqualTo((330 + 1260) / 2);
        assertThat(SkyData.resolveTime("midnight", c, 2)).isZero();
        assertThat(SkyData.resolveTime("08:15+5", c, 0)).isEqualTo(500);
        assertThat(SkyData.resolveTime("sunrise-", c, 0)).isEqualTo(Integer.MIN_VALUE);
        assertThat(SkyData.resolveTime("dawn", c, 0)).isEqualTo(Integer.MIN_VALUE);
    }

    @Test
    void hotReloadAppliesANewSkyAndKeepsTheOldOnErrors() {
        assertThat(at(0, 13, 0).ambientIntensity()).isCloseTo(0.8f, within(1e-6f));
        assets.put("climate.sky", ClimateFixtures.SKY.replace("\"ambientIntensity\": 0.8", "\"ambientIntensity\": 0.9"));
        assets.generation++;
        climate.update(0f);
        assertThat(climate.sky().ambientIntensity()).isCloseTo(0.9f, within(1e-6f));
        assets.put("climate.sky", "{\"version\": 1, \"keyframes\": []}");
        assets.generation++;
        climate.update(0f);
        assertThat(climate.sky().ambientIntensity()).as("bad data: the previous sky stays").isCloseTo(0.9f,
                within(1e-6f));
    }

    @Test
    void theClockWorksWithoutSkyData() {
        assets.files.remove("climate.sky");
        climate.update(1f);
        assertThat(climate.clock().hour()).isEqualTo(6);
        assertThatThrownBy(climate::sky).isInstanceOf(ClimateDataException.class)
                .hasMessageContaining("no JSON asset \"climate.sky\"");
    }

    @Test
    void updatingTheSkyAndItsBridgesAllocatesNothing() {
        ColorGrade grade = new ColorGrade();
        new SkyGrade(climate, grade);
        climate.clock().setSpeed(30f);
        for (int i = 0; i < 1000; i++) {
            climate.update(1f / 60f);
        }
        events.queued.clear();
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long tid = Thread.currentThread().getId();
        long before = mx.getThreadAllocatedBytes(tid);
        for (int i = 0; i < 20_000; i++) {   // about 7 game days: ~170 hour events and their list growth
            climate.update(1f / 60f);
        }
        long allocated = mx.getThreadAllocatedBytes(tid) - before;
        assertThat(allocated).as("bytes allocated over 20,000 frames").isLessThan(32 * 1024);
    }

    private static float luminance(Color c) {
        return 0.2126f * c.r + 0.7152f * c.g + 0.0722f * c.b;
    }
}
