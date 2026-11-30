package dev.ember2d.climate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import dev.ember2d.climate.ClimateFixtures.FakeDevice;
import dev.ember2d.climate.ClimateFixtures.RecordingEvents;
import dev.ember2d.core.Phase;
import dev.ember2d.core.internal.GameLoop;
import dev.ember2d.core.internal.TimeState;
import dev.ember2d.event.EventBus;
import dev.ember2d.event.Subscription;
import java.lang.management.ManagementFactory;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/** The clock and calendar (F-039, I-1100). The fixture calendar has 3-day seasons; spring dawn is 05:00-07:00. */
class GameClockTest {

    final RecordingEvents events = new RecordingEvents();
    final FakeDevice device = new FakeDevice(20_000, 14, 30);
    final GameClock clock = new GameClock(ClimateFixtures.calendar(), events, device);

    @Test
    void startsOnTheStartDateWithoutEvents() {
        assertThat(clock.year()).isEqualTo(1);
        assertThat(clock.season()).isEqualTo("spring");
        assertThat(clock.seasonIndex()).isZero();
        assertThat(clock.day()).isEqualTo(1);
        assertThat(clock.dayIndex()).isZero();
        assertThat(clock.weekday()).isEqualTo("mon");
        assertThat(clock.hour()).isEqualTo(6);
        assertThat(clock.minute()).isZero();
        assertThat(clock.phase()).isEqualTo(DayPhase.DAWN);
        assertThat(clock.speed()).isEqualTo(1.4f);
        assertThat(clock.toString()).isEqualTo("GameClock[Spring 1 (Mon) 06:00, dawn, year 1]");
        assertThat(events.take()).isEmpty();
    }

    @Test
    void runsAtItsSpeedOnTheDeltaItIsGiven() {
        clock.update(1f);
        assertThat(clock.minuteOfDay()).isCloseTo(361.4f, within(1e-4f));
        clock.update(0f);
        assertThat(clock.minuteOfDay()).isCloseTo(361.4f, within(1e-4f));
        clock.setSpeed(0f);
        clock.update(1f);
        assertThat(clock.minuteOfDay()).isCloseTo(361.4f, within(1e-4f));
        assertThatThrownBy(() -> clock.setSpeed(-1f)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> clock.setSpeed(Float.NaN)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void stopsWithTheGamesPauseAndFollowsItsTimeScale() {
        TimeState time = new TimeState(1f / 60f);
        GameLoop loop = new GameLoop(() -> Math.round(1_000_000_000d / 60d), time, phase -> {
            if (phase == Phase.UPDATE) {
                clock.update(time.delta());
            }
        }, 5);
        for (int i = 0; i < 60; i++) {
            loop.frame();
        }
        assertThat(clock.minuteOfDay()).isCloseTo(361.4f, within(1e-3f));
        time.setPaused(true);
        for (int i = 0; i < 60; i++) {
            loop.frame();
        }
        assertThat(clock.minuteOfDay()).as("paused").isCloseTo(361.4f, within(1e-3f));
        time.setPaused(false);
        time.setTimeScale(2f);
        for (int i = 0; i < 60; i++) {
            loop.frame();
        }
        assertThat(clock.minuteOfDay()).as("double speed").isCloseTo(364.2f, within(1e-3f));
    }

    @Test
    void eachCrossingFiresOnceInOrderEvenTwoInOneFrame() {
        clock.setSpeed(60f);
        clock.update(0.5f);
        assertThat(events.take()).isEmpty();
        clock.update(0.5f);   // 07:00: a new hour and day begins
        assertThat(events.take()).containsExactly("HourChanged[7]", "DayPhaseChanged[DAWN -> DAY]");
        clock.update(0.001f);
        assertThat(events.take()).isEmpty();

        clock.setSpeed(120f);
        clock.update(1f);     // 07:00:03.6 to 09:00:03.6 in one frame
        assertThat(events.take()).containsExactly("HourChanged[8]", "HourChanged[9]");
    }

    @Test
    void midnightStartsADayAndTheNextSeason() {
        clock.set(1, 0, 3, 23 * 60 + 30);
        assertThat(events.take()).containsExactly("DayStarted[2, passed 0]", "HourChanged[23]",
                "DayPhaseChanged[DAWN -> NIGHT]");
        clock.setSpeed(60f);
        clock.update(1f);
        assertThat(events.take()).containsExactly("DayStarted[3, passed 1]", "SeasonChanged[spring -> summer]",
                "HourChanged[0]");
        assertThat(clock.season()).isEqualTo("summer");
        assertThat(clock.day()).isEqualTo(1);
        assertThat(clock.minuteOfDay()).isCloseTo(30f, within(1e-4f));
    }

    @Test
    void theYearRollsOverAfterWinter() {
        clock.set(1, 3, 3, 1439f);
        events.take();
        clock.setSpeed(60f);
        clock.update(0.1f);
        assertThat(events.take()).containsExactly("DayStarted[12, passed 1]", "SeasonChanged[winter -> spring]",
                "YearChanged[1 -> 2]", "HourChanged[0]");
        assertThat(clock.year()).isEqualTo(2);
        assertThat(clock.dayIndex()).isEqualTo(12);
    }

    @Test
    void weekdaysCycleAndSpecialDaysAreAnnouncedAfterTheirDay() {
        clock.setSpeed(600f);
        clock.update(2f);   // 06:00 + 20 h: into spring 2, the market
        assertThat(events.take()).containsSubsequence("DayStarted[1, passed 1]", "SpecialDay[market]",
                "HourChanged[0]");
        assertThat(clock.weekday()).isEqualTo("tue");
        assertThat(clock.isSpecialDay("market")).isTrue();
        assertThat(clock.isSpecialDay("other")).isFalse();
        assertThat(clock.calendar().specialWeatherOn(1)).isEqualTo("clear");
        clock.advanceDays(6);
        assertThat(clock.weekday()).as("seven days on").isEqualTo("mon");
        assertThat(clock.isSpecialDay("market")).isFalse();
    }

    @Test
    void skippingFiresEachKindOnceWithTheValuesLandedOn() {
        clock.skipTo(22, 0);
        assertThat(events.take()).containsExactly("HourChanged[22]", "DayPhaseChanged[DAWN -> NIGHT]");
        assertThat(clock.dayIndex()).isZero();
        clock.skipTo(6, 0);   // sleeping: tomorrow morning
        assertThat(events.take()).containsExactly("DayStarted[1, passed 1]", "SpecialDay[market]", "HourChanged[6]",
                "DayPhaseChanged[NIGHT -> DAWN]");
        clock.skipTo(6, 0);   // now is not later today: a whole day
        assertThat(clock.dayIndex()).isEqualTo(2);
        assertThat(events.take()).containsExactly("DayStarted[2, passed 1]");
        assertThatThrownBy(() -> clock.skipTo(24, 0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void longJumpsNeverFireThousandsOfEvents() {
        clock.advanceDays(100);
        assertThat(events.take()).containsExactly("DayStarted[100, passed 100]", "SeasonChanged[spring -> summer]",
                "YearChanged[1 -> 9]");
        assertThat(clock.year()).isEqualTo(9);
        assertThat(clock.season()).isEqualTo("summer");
        assertThat(clock.day()).isEqualTo(2);
        clock.advanceDays(0);
        assertThat(events.take()).isEmpty();
        assertThatThrownBy(() -> clock.advanceDays(-1)).isInstanceOf(IllegalArgumentException.class);

        GameClock fast = new GameClock(ClimateFixtures.calendar(), events, device);
        fast.setSpeed(1000f);
        fast.update(5f);   // 5,000 minutes in one frame: a jump
        assertThat(events.take()).containsExactly("DayStarted[3, passed 3]", "SeasonChanged[spring -> summer]",
                "HourChanged[17]", "DayPhaseChanged[DAWN -> DAY]");
        assertThat(fast.minuteOfDay()).isCloseTo(1040f, within(1e-3f));
    }

    @Test
    void settingADateIsNotLivingIt() {
        clock.set(2, 1, 2, 600f);
        assertThat(events.take()).containsExactly("DayStarted[16, passed 0]", "SeasonChanged[spring -> summer]",
                "YearChanged[1 -> 2]", "HourChanged[10]", "DayPhaseChanged[DAWN -> DAY]");
        assertThat(clock.totalMinutes()).isEqualTo(16 * 1440.0 + 600.0);
        assertThatThrownBy(() -> clock.set(1, 4, 1, 0f)).hasMessageContaining("Season index 4");
        assertThatThrownBy(() -> clock.set(1, 0, 4, 0f)).hasMessageContaining("Day 4 is not 1 to 3 in spring");
        assertThatThrownBy(() -> clock.set(0, 0, 1, 0f)).hasMessageContaining("before the calendar's start");
        assertThatThrownBy(() -> clock.set(1, 0, 1, 1440f)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void realTimeFollowsTheDeviceAndSnapsOnClockChanges() {
        clock.setRealTime(true);   // the device says 14:30: snap, keep today's date
        assertThat(clock.isRealTime()).isTrue();
        assertThat(events.take()).containsExactly("HourChanged[14]", "DayPhaseChanged[DAWN -> DAY]");
        assertThat(clock.dayIndex()).isZero();

        device.add(30_000);
        clock.update(10f);   // game delta and speed do not matter
        assertThat(clock.minuteOfDay()).isCloseTo(870.5f, within(1e-3f));
        for (int i = 0; i < 30; i++) {
            device.add(60_000);
            clock.update(0f);
        }
        assertThat(events.take()).as("ran across 15:00").containsExactly("HourChanged[15]");

        device.add(3_600_000);   // time zone or daylight saving: an hour forward
        clock.update(0f);
        assertThat(events.take()).containsExactly("HourChanged[16]");

        device.set(20_001, 0, 30);   // a jump to tomorrow
        clock.update(0f);
        assertThat(events.take()).containsExactly("DayStarted[1, passed 1]", "SpecialDay[market]", "HourChanged[0]",
                "DayPhaseChanged[DAY -> NIGHT]");

        device.set(20_000, 23, 30);   // back across midnight: the date was not lived
        clock.update(0f);
        assertThat(events.take()).containsExactly("DayStarted[0, passed 0]", "HourChanged[23]");

        device.set(20_003, 9, 0);   // the app slept for three days
        clock.update(0f);
        assertThat(events.take()).containsExactly("DayStarted[3, passed 3]", "SeasonChanged[spring -> summer]",
                "HourChanged[9]", "DayPhaseChanged[NIGHT -> DAY]");

        clock.setRealTime(false);
        clock.setSpeed(60f);
        clock.update(1f);
        assertThat(clock.hour()).as("game time again").isEqualTo(10);
    }

    @Test
    void phasesFollowEachSeasonsSunriseAndSunset() {
        Calendar c = clock.calendar();
        assertThat(c.phase(0, 299f)).isEqualTo(DayPhase.NIGHT);
        assertThat(c.phase(0, 300f)).isEqualTo(DayPhase.DAWN);
        assertThat(c.phase(0, 420f)).isEqualTo(DayPhase.DAY);
        assertThat(c.phase(0, 1140f)).isEqualTo(DayPhase.DUSK);
        assertThat(c.phase(0, 1260f)).isEqualTo(DayPhase.NIGHT);
        assertThat(c.phase(3, 400f)).as("winter dawn is later").isEqualTo(DayPhase.DAWN);
        assertThat(c.phase(3, 1000f)).as("winter dusk is earlier").isEqualTo(DayPhase.DUSK);
        assertThat(c.sunrise(1)).isEqualTo(330);
        assertThat(c.sunset(1)).isEqualTo(1260);
    }

    @Test
    void runningAllocatesNothingAfterWarmUp() {
        EventBus quiet = new EventBus() {
            @Override
            public <E> Subscription on(Class<E> type, Consumer<E> handler) {
                throw new UnsupportedOperationException();
            }

            @Override
            public <E> Subscription onGlobal(Class<E> type, Consumer<E> handler) {
                throw new UnsupportedOperationException();
            }

            @Override
            public void publish(Object event) {
            }

            @Override
            public void queue(Object event) {
            }

            @Override
            public Subscription monitor(Consumer<Object> monitor) {
                throw new UnsupportedOperationException();
            }
        };
        GameClock c = new GameClock(ClimateFixtures.calendar(), quiet, device);
        c.setSpeed(30f);
        for (int i = 0; i < 1000; i++) {
            c.update(1f / 60f);
        }
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long tid = Thread.currentThread().getId();
        long before = mx.getThreadAllocatedBytes(tid);
        for (int i = 0; i < 100_000; i++) {   // 100,000 frames: about 35 game days, 830 hour events
            c.update(1f / 60f);
        }
        long allocated = mx.getThreadAllocatedBytes(tid) - before;
        // only the rare event objects (about 16 to 24 bytes each) may be allocated; no per-frame garbage
        assertThat(allocated).as("bytes allocated over 100,000 frames").isLessThan(64 * 1024);
    }
}
