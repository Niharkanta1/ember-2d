package dev.ember2d.climate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember2d.audio.Audio;
import dev.ember2d.audio.AudioCategory;
import dev.ember2d.climate.ClimateFixtures.FakeAssets;
import dev.ember2d.climate.ClimateFixtures.FakeDevice;
import dev.ember2d.climate.ClimateFixtures.RecordingEvents;
import dev.ember2d.core.internal.TimeState;
import dev.ember2d.save.SaveData;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The weather (F-039, I-1120). Fixture summer (day index 3 to 5) is always clear; slots start at 06:00 and 13:00. */
class WeatherTest {

    /** Records loop calls as "loop sfx.rain 0.30", "volume 1 0.60", "stop 1". */
    static final class FakeAudio implements Audio {
        final List<String> calls = new ArrayList<>();
        final Map<Long, String> playing = new HashMap<>();
        long next = 1;

        @Override
        public long loop(String soundId, float volume) {
            calls.add("loop " + soundId + " " + two(volume));
            playing.put(next, soundId);
            return next++;
        }

        @Override
        public void setLoopVolume(long handle, float volume) {
            calls.add("volume " + handle + " " + two(volume));
        }

        @Override
        public void stopLoop(long handle) {
            calls.add("stop " + handle);
            playing.remove(handle);
        }

        static String two(float v) {
            return String.format(java.util.Locale.ROOT, "%.2f", v);
        }

        List<String> take() {
            List<String> out = new ArrayList<>(calls);
            calls.clear();
            return out;
        }

        // not used by the weather
        @Override
        public long play(String soundId) {
            return -1;
        }

        @Override
        public long play(String soundId, float volume, float pitch, float pan) {
            calls.add("play " + soundId + " " + two(volume));
            return -1;
        }

        @Override
        public long playVaried(String soundId, float variation) {
            return -1;
        }

        @Override
        public long playAt(String soundId, float worldX, float worldY) {
            return -1;
        }

        @Override
        public void stop(String soundId) {
        }

        @Override
        public void setLimit(String soundId, int maxInstances) {
        }

        @Override
        public void playMusic(String musicId, float fadeSeconds) {
        }

        @Override
        public void playMusic(String musicId, float fadeSeconds, boolean loop) {
        }

        @Override
        public void stopMusic(float fadeSeconds) {
        }

        @Override
        public void pauseMusic() {
        }

        @Override
        public void resumeMusic() {
        }

        @Override
        public String currentMusic() {
            return null;
        }

        @Override
        public void setVolume(AudioCategory category, float volume) {
        }

        @Override
        public float volume(AudioCategory category) {
            return 1f;
        }
    }

    final FakeAssets assets = new FakeAssets();
    final RecordingEvents events = new RecordingEvents();
    final FakeAudio audio = new FakeAudio();
    final Climate climate;

    WeatherTest() {
        assets.put("climate.calendar", ClimateFixtures.CALENDAR);
        assets.put("climate.sky", ClimateFixtures.SKY);
        assets.put("climate.weather", ClimateFixtures.WEATHER);
        assets.put("sfx.rain", "{}");
        assets.put("sfx.storm", "{}");
        climate = new Climate(ClimateSettings.fromPrefix("climate"), assets, events, new TimeState(1f / 60f), audio,
                new FakeDevice(20_000, 0, 0));
    }

    /** Summer day 1 at 10:00 (always clear), clock at 60 game minutes per second: update(0.1f) is 6 minutes. */
    Weather summer() {
        climate.clock().set(1, 1, 1, 600f);
        climate.clock().setSpeed(60f);
        Weather w = climate.weather();
        events.take();
        audio.take();
        return w;
    }

    static WeatherData data(String json) {
        return WeatherData.parse(new JsonReader().parse(json), "climate/weather.json", ClimateFixtures.calendar(),
                null);
    }

    @Test
    void theForecastFollowsEachSeasonsChances() {
        Weather w = climate.weather();
        Map<String, Integer> counts = new HashMap<>();
        int n = 0;
        for (int day = 0; n < 20_000; day++) {
            if (climate.clock().calendar().seasonIndexOf(day) == 3) {   // winter: no after table
                for (int slot = 0; slot < 2; slot++) {
                    counts.merge(w.forecast(day, slot), 1, Integer::sum);
                    n++;
                }
            }
        }
        assertThat(counts.get("clear") / (float) n).isCloseTo(0.40f, within(0.015f));
        assertThat(counts.get("cloudy") / (float) n).isCloseTo(0.20f, within(0.015f));
        assertThat(counts.get("snow") / (float) n).isCloseTo(0.35f, within(0.015f));
        assertThat(counts.get("fog") / (float) n).isCloseTo(0.05f, within(0.01f));
        assertThat(counts).containsOnlyKeys("clear", "cloudy", "snow", "fog");
    }

    @Test
    void rainIsLikelierAfterRain() {
        Weather w = climate.weather();
        int afterRain = 0;
        int rainAfterRain = 0;
        int afterOther = 0;
        int rainAfterOther = 0;
        String previous = null;
        for (int day = 0; day < 40_000; day++) {
            boolean spring = climate.clock().calendar().seasonIndexOf(day) == 0;
            for (int slot = 0; slot < 2; slot++) {
                String now = w.forecast(day, slot);
                boolean counted = spring && previous != null
                        && !(slot == 0 && climate.clock().calendar().dayOfSeason(day) == 1)   // not across seasons
                        && !climate.clock().calendar().isSpecialDay(day, "market");          // fixed clear
                if (counted) {
                    if (previous.equals("rain")) {
                        afterRain++;
                        rainAfterRain += now.equals("rain") ? 1 : 0;
                    } else {
                        afterOther++;
                        rainAfterOther += now.equals("rain") ? 1 : 0;
                    }
                }
                previous = now;
            }
        }
        assertThat(rainAfterRain / (float) afterRain).isCloseTo(0.40f, within(0.04f));
        assertThat(rainAfterOther / (float) afterOther).isCloseTo(0.25f, within(0.03f));
    }

    @Test
    void theForecastIsFixedByTheSeedAndTheDate() {
        Weather w = climate.weather();
        List<String> first = new ArrayList<>();
        for (int day = 0; day < 60; day++) {
            first.add(w.forecast(day, 0) + "/" + w.forecast(day, 1));
        }
        for (int day = 59; day >= 0; day--) {   // any order, any time
            assertThat(w.forecast(day, 0) + "/" + w.forecast(day, 1)).isEqualTo(first.get(day));
        }
        w.setSeed(12345L);
        List<String> other = new ArrayList<>();
        for (int day = 0; day < 60; day++) {
            other.add(w.forecast(day, 0) + "/" + w.forecast(day, 1));
        }
        assertThat(other).isNotEqualTo(first);
        assertThat(w.forecast(4)).as("summer").isEqualTo("clear");
        assertThat(w.forecast(1)).as("the market day is fixed clear").isEqualTo("clear");
        assertThat(w.forecast(1, 1)).isEqualTo("clear");
        assertThatThrownBy(() -> w.forecast(1, 2)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void forcedWeatherBlendsInOverGameMinutesAndReleaseGoesBack() {
        Weather w = summer();
        assertThat(w.current()).isEqualTo("clear");
        w.force("rain", 20f);
        climate.update(0.1f);   // 6 of 20 minutes
        assertThat(events.take()).containsExactly("WeatherChanged[clear -> rain]");
        assertThat(w.next()).isEqualTo("rain");
        assertThat(w.blend()).isCloseTo(0.3f, within(1e-4f));
        assertThat(w.precipitation(Precipitation.RAIN)).isCloseTo(0.18f, within(1e-4f));
        assertThat(w.precipitation()).isCloseTo(0.18f, within(1e-4f));
        climate.update(0.1f);
        climate.update(0.1f);
        climate.update(0.1f);
        assertThat(w.current()).isEqualTo("rain");
        assertThat(w.next()).isNull();
        assertThat(w.forced()).isEqualTo("rain");
        assertThat(w.precipitation(Precipitation.RAIN)).isCloseTo(0.6f, within(1e-6f));
        assertThat(w.windStrength()).isPositive();

        w.release();
        climate.update(0.1f);
        assertThat(events.take()).containsExactly("WeatherChanged[rain -> clear]");
        for (int i = 0; i < 4; i++) {
            climate.update(0.1f);
        }
        assertThat(w.current()).isEqualTo("clear");
        assertThat(w.precipitation()).isZero();
        assertThatThrownBy(() -> w.force("sunny", 0f)).hasMessageContaining("Unknown weather type \"sunny\"");
    }

    @Test
    void theGroundGetsWetInRainAndDriesOverHours() {
        Weather w = summer();
        w.force("rain", 0f);
        for (int i = 0; i < 5; i++) {   // 30 minutes at 2 per hour
            climate.update(0.1f);
        }
        assertThat(w.wetness()).isCloseTo(1f, within(1e-4f));
        w.release();
        climate.update(0.1f);
        for (int i = 0; i < 20; i++) {   // two hours of drying at 0.15 per hour
            climate.update(0.1f);
        }
        assertThat(w.wetness()).isCloseTo(0.7f, within(0.03f));
    }

    @Test
    void aClockJumpFinishesAChangeAtOnce() {
        Weather w = summer();
        w.force("snow", 20f);
        climate.update(0.05f);
        assertThat(w.next()).isEqualTo("snow");
        climate.clock().skipTo(18, 0);
        climate.update(0f);
        assertThat(w.current()).isEqualTo("snow");
        assertThat(w.next()).isNull();
    }

    @Test
    void typesInheritAndTheFileChangesOnlyWhatItGives() {
        Weather w = climate.weather();
        WeatherType storm = w.type("storm");
        assertThat(storm.precipitation).isEqualTo(Precipitation.RAIN);
        assertThat(storm.precipitationDensity).isEqualTo(1f);
        assertThat(storm.wetness).as("from rain").isEqualTo(1f);
        assertThat(storm.sound).isEqualTo("sfx.storm");
        assertThat(storm.lightningPerMinute).isEqualTo(4f);
        assertThat(storm.thunderDelayMin).isEqualTo(0.5f);
        assertThat(storm.thunderDelayMax).isEqualTo(3f);
        WeatherType rain = w.type("rain");
        assertThat(rain.sound).isEqualTo("sfx.rain");
        assertThat(rain.precipitationDensity).as("built-in, untouched").isEqualTo(0.6f);
        WeatherType sand = w.type("sandstorm");
        assertThat(sand.windStrength).isEqualTo(0.8f);
        assertThat(sand.skySun).isEqualTo(0.9f);
        assertThat(sand.fogDensity).isEqualTo(0.7f);
        assertThat(sand.windDirection).isEqualTo(90f);
        assertThat(w.type("hurricane")).isNull();
    }

    @Test
    void windHasADirectionAndGusts() {
        Weather w = summer();
        w.force("sandstorm", 0f);
        climate.update(0f);
        climate.update(0.01f);
        GameClock clock = climate.clock();
        float low = Float.MAX_VALUE;
        float high = 0f;
        for (int i = 0; i < 200; i++) {
            w.update(clock, 1f / 60f, i * 0.05, false);
            low = Math.min(low, w.windStrength());
            high = Math.max(high, w.windStrength());
        }
        assertThat(low).isLessThan(0.8f * 0.7f);
        assertThat(high).isGreaterThan(0.8f * 1.3f);
        Vector2 v = w.wind(new Vector2());
        assertThat(w.windAngle()).isEqualTo(90f);
        assertThat(v.x).isCloseTo(0f, within(1e-5f));
        assertThat(v.y).isCloseTo(w.windStrength(), within(1e-5f));

        w.force("windy", 0f);
        climate.update(0.01f);
        assertThat(w.windAngle()).as("east or west by slot").isIn(0f, 180f);
    }

    @Test
    void lightningStrikesAtItsRateAndTheFlashFades() {
        Weather w = summer();
        w.force("storm", 0f);
        climate.update(0f);
        climate.update(0.001f);
        GameClock clock = climate.clock();
        int strikes = 0;
        float highest = 0f;
        for (int i = 0; i < 600 * 60; i++) {   // ten minutes of game time at 60 frames a second
            w.update(clock, 1f / 60f, i / 60.0, false);
            highest = Math.max(highest, w.lightningFlash());
            if (w.struckThisFrame()) {
                strikes++;
                boolean again = false;
                for (int k = 0; k < 16; k++) {   // a quarter second later
                    w.update(clock, 1f / 60f, i / 60.0, false);
                    again |= w.struckThisFrame();
                }
                if (!again) {
                    assertThat(w.lightningFlash()).isLessThan(0.15f);
                }
            }
        }
        assertThat(strikes).as("about 4 a minute").isBetween(20, 70);
        assertThat(highest).isCloseTo(0.9f, within(1e-5f));
    }

    @Test
    void theWeatherChangesTheSkyAndContrast() {
        Weather w = summer();
        climate.clock().set(1, 0, 1, 780f);   // spring noon
        Sky sky = climate.sky();
        w.force("storm", 0f);
        climate.update(0f);
        climate.update(0.0001f);
        assertThat(sky.ambientIntensity()).isCloseTo(0.8f * 0.55f, within(1e-3f));
        assertThat(sky.sun().intensity).isCloseTo(1f * 0.15f, within(1e-3f));
        assertThat(sky.exposure()).isCloseTo(1.1f * 0.9f, within(1e-3f));
        assertThat(sky.saturation()).isCloseTo(0.85f, within(1e-3f));
        assertThat(sky.contrast()).isCloseTo(0.95f, within(1e-3f));
    }

    @Test
    void ambienceLoopsCrossfadeAndMuffleIndoors() {
        Weather w = summer();
        w.force("rain", 20f);
        climate.update(0.1f);
        assertThat(audio.take()).containsExactly("loop sfx.rain 0.30");
        climate.update(0.1f);
        climate.update(0.1f);
        climate.update(0.1f);
        assertThat(audio.take()).containsExactly("volume 1 0.60", "volume 1 0.90", "volume 1 1.00");

        w.force("storm", 20f);
        climate.update(0.1f);
        assertThat(audio.take()).containsExactly("volume 1 0.70", "loop sfx.storm 0.30");
        climate.setIndoors(true, 0f);
        climate.update(0.1f);
        assertThat(audio.take()).containsExactly("volume 1 0.14", "volume 2 0.21");
        climate.update(0.1f);
        climate.update(0.1f);
        assertThat(audio.take()).containsSubsequence("stop 1", "volume 2 0.35");
        assertThat(audio.playing).containsOnlyKeys(2L);

        w.setSoundVolume(0f);
        climate.update(0.01f);
        assertThat(audio.take()).containsExactly("stop 2");
    }

    @Test
    void aSaveRestoresAChangeInProgressAndTheForecast() {
        Weather w = summer();
        w.setSeed(99L);
        climate.update(0f);   // a new seed: the weather snaps to its forecast
        w.force("rain", 20f);
        climate.update(0.1f);
        climate.update(0.1f);
        w.release();
        SaveData save = new SaveData();
        climate.write(save);
        List<String> forecast = new ArrayList<>();
        for (int day = 0; day < 30; day++) {
            forecast.add(w.forecast(day));
        }

        Climate fresh = new Climate(ClimateSettings.fromPrefix("climate"), assets, events, new TimeState(1f / 60f),
                audio, new FakeDevice(20_000, 0, 0));
        fresh.read(SaveData.parse(save.toJson()));
        Weather r = fresh.weather();
        assertThat(r.seed()).isEqualTo(99L);
        assertThat(r.current()).isEqualTo("clear");
        assertThat(r.next()).isEqualTo("rain");
        assertThat(r.blend()).isCloseTo(0.6f, within(1e-4f));
        assertThat(r.wetness()).isCloseTo(w.wetness(), within(1e-6f));
        for (int day = 0; day < 30; day++) {
            assertThat(r.forecast(day)).isEqualTo(forecast.get(day));
        }
        fresh.clock().setSpeed(60f);
        fresh.update(0.1f);   // the release saved with it: back to clear
        assertThat(r.forced()).isNull();

        SaveData bad = SaveData.parse(save.toJson());
        bad.child("climate").child("weather").set("current", "sunny");
        assertThatThrownBy(() -> fresh.read(bad)).hasMessage("climate.weather.current: unknown weather type \"sunny\"");
    }

    @Test
    void theF3LineShowsTheWeather() {
        summer().force("rain", 0f);
        climate.update(0.1f);
        StringBuilder line = new StringBuilder();
        climate.describe(line);
        assertThat(line.toString()).matches("Summer 1 \\(Thu\\) 10:06, day; rain 0\\.60; wind \\d\\.\\d\\d [EW]; "
                + "wet 0\\.20");
    }

    @Test
    void everyWeatherProblemIsListedAndOddChancesAreScaled() {
        ClimateDataException e = catchThrowableOfType(ClimateDataException.class, () -> data("""
                {"version": 1,
                 "types": {"ash": {"inherits": "smoke"}, "a": {"inherits": "b"}, "b": {"inherits": "a"},
                           "hail": {"precipitation": {"kind": "frogs", "density": 2}},
                           "loud": {"sound": "sfx.x", "lightning": {"thunderDelay": [3, 1]}}},
                 "seasons": {"spring": {"chances": {"clear": 1, "sunny": 1}, "after": {"rain": {"rain": 0.7, "storm": 0.5}}},
                             "monsoon": {"chances": {"rain": 1}}},
                 "changeHours": [13, 6]}
                """));
        assertThat(e.getMessage()).startsWith("Bad climate data climate/weather.json:");
        assertThat(e.problems()).contains(
                "types.ash.inherits: unknown type \"smoke\"",
                "types.a.inherits: inherits from itself through a -> b -> a",
                "types.hail.precipitation.kind: must be none, rain, snow or hail (was \"frogs\")",
                "types.hail: densities, wind, flash and wetness must be 0 to 1",
                "types.loud.lightning.thunderDelay: must be [min, max] seconds, 0 <= min <= max",
                "seasons.spring.chances.sunny: unknown weather type",
                "seasons.spring.after.rain: the chances add up to 1.2, more than 1",
                "seasons.monsoon: unknown season",
                "changeHours[1]: must be an hour 0 to 23, after the one before");

        WeatherData ok = data(ClimateFixtures.WEATHER);
        assertThat(ok.warnings).containsExactly(
                "seasons.autumn.chances: the chances add up to 4.0, not 1; scaled to 1");
        WeatherData partial = data("{\"version\": 1}");
        assertThat(partial.warnings).hasSize(4).allMatch(s -> s.endsWith("no forecast table; always clear"));

        assets.files.remove("sfx.rain");
        assertThatThrownBy(climate::weather).isInstanceOf(ClimateDataException.class)
                .hasMessageContaining("types.rain.sound: unknown sound \"sfx.rain\" (not in the asset manifest)");
    }

    @Test
    void hotReloadKeepsTheWeatherRunning() {
        Weather w = summer();
        w.force("rain", 0f);
        climate.update(0.1f);
        assets.put("climate.weather", ClimateFixtures.WEATHER.replace("\"rain\": {\"sound\": \"sfx.rain\"}",
                "\"rain\": {\"sound\": \"sfx.rain\", \"precipitation\": {\"density\": 0.9}}"));
        assets.generation++;
        climate.update(0.1f);
        assertThat(w.current()).isEqualTo("rain");
        assertThat(w.forced()).isEqualTo("rain");
        assertThat(w.precipitation()).isCloseTo(0.9f, within(1e-6f));
    }

    @Test
    void runningTheWeatherAllocatesNothing() {
        Climate quiet = new Climate(ClimateSettings.fromPrefix("climate"), assets, new RecordingEvents(),
                new TimeState(1f / 60f), null, new FakeDevice(20_000, 0, 0));
        quiet.clock().set(1, 1, 1, 600f);
        new SkyGrade(quiet, new dev.ember2d.render.post.ColorGrade());
        quiet.weather().force("storm", 0f);
        for (int i = 0; i < 1000; i++) {
            quiet.update(1f / 60f);
        }
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long tid = Thread.currentThread().getId();
        long before = mx.getThreadAllocatedBytes(tid);
        for (int i = 0; i < 20_000; i++) {
            quiet.update(1f / 60f);
        }
        long allocated = mx.getThreadAllocatedBytes(tid) - before;
        // only the clock's rare events (and their list) may allocate
        assertThat(allocated).as("bytes allocated over 20,000 frames").isLessThan(32 * 1024);
    }
}
