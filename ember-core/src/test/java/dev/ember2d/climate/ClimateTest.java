package dev.ember2d.climate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.ember2d.climate.ClimateFixtures.FakeAssets;
import dev.ember2d.climate.ClimateFixtures.FakeDevice;
import dev.ember2d.climate.ClimateFixtures.RecordingEvents;
import dev.ember2d.core.internal.TimeState;
import dev.ember2d.save.SaveData;
import org.junit.jupiter.api.Test;

/** The climate service: data loading, hot reload, saves and the F3 line (F-039, I-1100). */
class ClimateTest {

    final FakeAssets assets = new FakeAssets();
    final RecordingEvents events = new RecordingEvents();
    final FakeDevice device = new FakeDevice(20_000, 9, 0);

    ClimateTest() {
        assets.put("climate.calendar", ClimateFixtures.CALENDAR);
    }

    Climate climate() {
        return new Climate(ClimateSettings.fromPrefix("climate"), assets, events, new TimeState(1f / 60f), device);
    }

    @Test
    void readsTheCalendarOnFirstUseAndDescribesTheDay() {
        Climate climate = climate();
        StringBuilder line = new StringBuilder();
        climate.describe(line);
        assertThat(line).hasToString("Spring 1 (Mon) 06:00, dawn");
        climate.clock().setSpeed(60f);
        climate.update(1f);
        assertThat(climate.clock().hour()).isEqualTo(7);
    }

    @Test
    void saveAndLoadRestoreTheClockAndAnnounceTheNewDateOnce() {
        Climate climate = climate();
        climate.clock().set(1, 1, 2, 600f);
        climate.clock().setSpeed(3f);
        SaveData save = new SaveData();
        climate.write(save);
        SaveData loaded = SaveData.parse(save.toJson());

        Climate fresh = climate();
        fresh.clock();
        events.take();
        fresh.read(loaded);
        assertThat(fresh.clock().dayIndex()).isEqualTo(4);
        assertThat(fresh.clock().minuteOfDay()).isEqualTo(600f);
        assertThat(fresh.clock().speed()).isEqualTo(3f);
        assertThat(fresh.clock().isRealTime()).isFalse();
        assertThat(events.take()).containsExactly("DayStarted[4, passed 0]", "SeasonChanged[spring -> summer]",
                "HourChanged[10]", "DayPhaseChanged[DAWN -> DAY]");

        fresh.read(new SaveData());   // an older save without a climate: unchanged
        assertThat(fresh.clock().dayIndex()).isEqualTo(4);

        loaded.child("climate").set("version", 7);
        assertThatThrownBy(() -> fresh.read(loaded)).hasMessageStartingWith("climate.version: 7");
        loaded.child("climate").set("version", 1);
        loaded.child("climate").child("clock").set("minute", 2000f);
        assertThatThrownBy(() -> fresh.read(loaded)).hasMessageContaining("climate.clock")
                .hasMessageContaining("out of range");
    }

    @Test
    void realTimeModeSurvivesASave() {
        Climate climate = climate();
        climate.clock().setRealTime(true);
        SaveData save = new SaveData();
        climate.write(save);
        device.add(5 * 60_000);
        Climate fresh = climate();
        fresh.read(save);
        assertThat(fresh.clock().isRealTime()).isTrue();
        assertThat(fresh.clock().hour()).isEqualTo(9);
        assertThat(fresh.clock().minute()).isEqualTo(5);
    }

    @Test
    void hotReloadAppliesNewDataAndKeepsTheOldOnErrors() {
        Climate climate = climate();
        assertThat(climate.clock().weekday()).isEqualTo("mon");
        assets.put("climate.calendar", ClimateFixtures.CALENDAR.replace("\"mon\"", "\"lun\""));
        assets.generation++;
        climate.update(0f);
        assertThat(climate.clock().weekday()).isEqualTo("lun");
        assertThat(climate.clock().minuteOfDay()).as("time kept").isEqualTo(360f);

        assets.put("climate.calendar", "{\"version\": 1}");
        assets.generation++;
        climate.update(0f);
        assertThat(climate.clock().weekday()).as("bad data: the previous calendar stays").isEqualTo("lun");
    }

    @Test
    void missingOrBadDataNamesTheAsset() {
        assets.files.clear();
        assertThatThrownBy(() -> climate().clock()).isInstanceOf(ClimateDataException.class)
                .hasMessageContaining("climate/calendar.json")
                .hasMessageContaining("no JSON asset \"climate.calendar\"");
        assets.put("climate.calendar", "{\"version\": 1}");
        assertThatThrownBy(() -> climate().clock()).isInstanceOf(ClimateDataException.class)
                .hasMessageContaining("seasons: must be a non-empty array");
        assertThatThrownBy(() -> ClimateSettings.fromPrefix(" ")).isInstanceOf(IllegalArgumentException.class);
    }
}
