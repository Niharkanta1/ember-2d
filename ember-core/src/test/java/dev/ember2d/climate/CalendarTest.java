package dev.ember2d.climate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.badlogic.gdx.utils.JsonReader;
import org.junit.jupiter.api.Test;

/** Calendar data and arithmetic (F-039, I-1100). */
class CalendarTest {

    static Calendar parse(String json) {
        return Calendar.parse(new JsonReader().parse(json), "climate/calendar.json");
    }

    @Test
    void dateArithmeticAcrossSeasonsAndYears() {
        Calendar c = ClimateFixtures.calendar();
        assertThat(c.yearLength()).isEqualTo(12);
        assertThat(c.seasonCount()).isEqualTo(4);
        assertThat(c.seasonIndex("autumn")).isEqualTo(2);
        assertThat(c.seasonIndex("monsoon")).isEqualTo(-1);
        // day index 0 is spring 1 of year 1
        assertThat(c.seasonIndexOf(2)).isZero();
        assertThat(c.seasonIndexOf(3)).isEqualTo(1);
        assertThat(c.dayOfSeason(3)).isEqualTo(1);
        assertThat(c.seasonIndexOf(11)).isEqualTo(3);
        assertThat(c.dayOfSeason(11)).isEqualTo(3);
        assertThat(c.year(11)).isEqualTo(1);
        assertThat(c.year(12)).isEqualTo(2);
        assertThat(c.dayOfYear(12)).isZero();
        assertThat(c.weekday(c.weekdayIndexOf(8))).isEqualTo("tue");
        assertThat(c.dayIndexOf(2, 0, 1)).isEqualTo(12);
        assertThat(c.dayIndexOf(1, 3, 3)).isEqualTo(11);
        assertThat(c.minutesPerSecond()).isEqualTo(1.4f);
        assertThat(c.twilightMinutes()).isEqualTo(60);
        assertThat(c.startMinute()).isEqualTo(360f);
    }

    @Test
    void aLaterStartDateShiftsTheYear() {
        Calendar c = parse(ClimateFixtures.CALENDAR.replace(
                "\"start\": {\"year\": 1, \"season\": \"spring\", \"day\": 1, \"time\": \"06:00\"}",
                "\"start\": {\"year\": 5, \"season\": \"winter\", \"day\": 3, \"time\": \"22:15\"}"));
        assertThat(c.startYear()).isEqualTo(5);
        assertThat(c.startMinute()).isEqualTo(22 * 60 + 15f);
        assertThat(c.seasonIndexOf(0)).isEqualTo(3);
        assertThat(c.dayOfSeason(0)).isEqualTo(3);
        assertThat(c.year(1)).isEqualTo(6);
        assertThat(c.seasonIndexOf(1)).isZero();
        assertThat(c.dayIndexOf(6, 0, 1)).isEqualTo(1);
        assertThatThrownBy(() -> c.dayIndexOf(5, 3, 2)).hasMessageContaining("before the calendar's start");
    }

    @Test
    void optionalFieldsHaveDefaults() {
        Calendar c = parse("""
                {"version": 1, "seasons": [{"name": "always", "days": 10, "sunrise": "06:00", "sunset": "18:00"}],
                 "weekdays": ["day"], "start": {"year": 1, "season": "always", "day": 1}}
                """);
        assertThat(c.minutesPerSecond()).isEqualTo(Calendar.DEFAULT_SPEED);
        assertThat(c.twilightMinutes()).isEqualTo(Calendar.DEFAULT_TWILIGHT);
        assertThat(c.startMinute()).isEqualTo(360f);
        assertThat(c.specialCount()).isZero();
    }

    @Test
    void everyProblemIsListedWithFileAndPath() {
        ClimateDataException e = catchThrowableOfType(ClimateDataException.class, () -> parse("""
                {"version": 2, "minutesPerSecond": -1, "twilightMinutes": 60,
                 "seasons": [{"name": "spring", "sunrise": "6am", "sunset": "20:00"},
                             {"name": "spring", "days": 3, "sunrise": "06:00", "sunset": "07:30"},
                             {"name": "late", "days": 3, "sunrise": "00:30", "sunset": "23:30"}],
                 "weekdays": [],
                 "start": {"year": 1, "season": "monsoon", "day": 1, "time": "25:00"},
                 "special": [{"id": "fair", "season": "spring", "day": 40},
                             {"season": "spring", "day": 1, "weather": 3}]}
                """));
        assertThat(e.getMessage()).startsWith("Bad climate data climate/calendar.json:");
        assertThat(e.problems()).contains(
                "version: must be 1",
                "minutesPerSecond: must be a finite number >= 0 (was -1.0)",
                "seasons[0].days: is missing",
                "seasons[0].sunrise: must be a time \"HH:MM\" from 00:00 to 23:59",
                "seasons[1].sunset: must be more than twice the twilight (60 min) after sunrise",
                "seasons[1].name: \"spring\" is used twice",
                "seasons[2].sunrise: dawn would start before midnight (sunrise - twilight < 00:00)",
                "seasons[2].sunset: dusk would end after midnight (sunset + twilight > 24:00)",
                "weekdays: must be a non-empty array of names",
                "start.season: unknown season \"monsoon\"",
                "start.time: must be a time \"HH:MM\" from 00:00 to 23:59",
                "special[0].day: must be 1 to 1 (was 40)",   // seasons[0] has no days: counted as 1
                "special[1].id: must be a non-empty string",
                "special[1].weather: must be a weather type name");
        assertThatThrownBy(() -> parse("[]")).isInstanceOf(ClimateDataException.class)
                .hasMessageContaining("must hold a JSON object");
    }

    @Test
    void timesAreHoursAndMinutes() {
        assertThat(Calendar.parseTime("06:00")).isEqualTo(360);
        assertThat(Calendar.parseTime("23:59")).isEqualTo(1439);
        assertThat(Calendar.parseTime("0:05")).isEqualTo(5);
        assertThat(Calendar.parseTime("24:00")).isEqualTo(-1);
        assertThat(Calendar.parseTime("12:60")).isEqualTo(-1);
        assertThat(Calendar.parseTime("1200")).isEqualTo(-1);
        assertThat(Calendar.parseTime("ab:cd")).isEqualTo(-1);
    }
}
