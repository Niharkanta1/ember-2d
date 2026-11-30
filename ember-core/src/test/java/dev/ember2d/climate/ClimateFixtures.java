package dev.ember2d.climate;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.assets.Assets;
import dev.ember2d.assets.AsyncLoad;
import dev.ember2d.event.EventBus;
import dev.ember2d.event.Subscription;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Test data and fakes for the climate tests (public for the SkyLighting test in ember.light). */
public final class ClimateFixtures {

    /**
     * Four seasons of 3 days (a 12-day year), twilight 60: spring is dawn 05:00-07:00, day 07:00-19:00,
     * dusk 19:00-21:00. A market on spring 2.
     */
    public static final String CALENDAR = """
            {"version": 1, "minutesPerSecond": 1.4,
             "seasons": [{"name": "spring", "days": 3, "sunrise": "06:00", "sunset": "20:00"},
                         {"name": "summer", "days": 3, "sunrise": "05:30", "sunset": "21:00"},
                         {"name": "autumn", "days": 3, "sunrise": "06:30", "sunset": "19:00"},
                         {"name": "winter", "days": 3, "sunrise": "07:30", "sunset": "17:00"}],
             "weekdays": ["mon", "tue", "wed", "thu", "fri", "sat", "sun"],
             "start": {"year": 1, "season": "spring", "day": 1, "time": "06:00"},
             "special": [{"id": "market", "season": "spring", "day": 2, "weather": "clear"}]}
            """;

    /**
     * Spring keyframes: midnight, sunrise-60 (05:00), noon (13:00, halfway between 06:00 and 20:00), sunset+60
     * (21:00); a moon; winter has its own two keyframes.
     */
    public static final String SKY = """
            {"version": 1,
             "keyframes": [
               {"at": "midnight", "ambient": "#202040", "ambientIntensity": 0.2,
                "grade": {"temperature": -0.4, "saturation": 0.7}},
               {"at": "sunrise-60", "ambient": "#404060", "ambientIntensity": 0.3,
                "sun": {"color": "#ff8040", "intensity": 0, "elevation": 0.1, "shadowLength": 4},
                "grade": {"temperature": 0.2}},
               {"at": "noon", "ambient": "#ffffff", "ambientIntensity": 0.8,
                "sun": {"color": "#ffffff", "intensity": 1.0, "elevation": 0.9, "shadowLength": 0.5},
                "grade": {"exposure": 1.1}},
               {"at": "sunset + 60", "ambient": "#604040", "ambientIntensity": 0.3,
                "sun": {"color": "#ff6020", "intensity": 0, "elevation": 0.1, "shadowLength": 4},
                "grade": {"temperature": 0.4}}],
             "moon": {"color": "#8090c0", "intensity": 0.2, "angle": 250, "elevation": 0.5, "shadowLength": 2},
             "seasons": {"winter": {"keyframes": [
               {"at": "midnight", "ambient": "#101030", "ambientIntensity": 0.1},
               {"at": "noon", "ambient": "#e0e8ff", "ambientIntensity": 0.6, "sun": {"intensity": 0.5}}]}}}
            """;

    /**
     * Rain and storm with sounds, a sandstorm inheriting from windy; spring has an after table, summer is always clear,
     * autumn's chances add up to 4 (a warning), two change hours.
     */
    public static final String WEATHER = """
            {"version": 1,
             "types": {"rain": {"sound": "sfx.rain"}, "storm": {"sound": "sfx.storm"},
                       "sandstorm": {"inherits": "windy", "fog": {"color": "#c8a060", "density": 0.7},
                                     "wind": {"direction": 90}}},
             "seasons": {"spring": {"chances": {"clear": 0.5, "cloudy": 0.2, "rain": 0.25, "storm": 0.05},
                                    "after": {"rain": {"rain": 0.4}}},
                         "summer": {"chances": {"clear": 1}},
                         "autumn": {"chances": {"fog": 2, "rain": 2}},
                         "winter": {"chances": {"clear": 0.4, "cloudy": 0.2, "snow": 0.35, "fog": 0.05}}},
             "transitionMinutes": 20, "changeHours": [6, 13]}
            """;

    private ClimateFixtures() {
    }

    static Calendar calendar() {
        return Calendar.parse(new JsonReader().parse(CALENDAR), "climate/calendar.json");
    }

    /** Records queued events; publish delivers nothing (the clock only queues). */
    public static final class RecordingEvents implements EventBus {
        final List<Object> queued = new ArrayList<>();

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
            queued.add(event);
        }

        @Override
        public void queue(Object event) {
            queued.add(event);
        }

        @Override
        public Subscription monitor(Consumer<Object> monitor) {
            throw new UnsupportedOperationException();
        }

        /** The events as strings, then cleared. */
        public List<String> take() {
            List<String> out = new ArrayList<>();
            for (Object e : queued) {
                out.add(e.toString());
            }
            queued.clear();
            return out;
        }
    }

    /** A device clock the test moves. */
    static final class FakeDevice implements DeviceClock {
        long local;

        FakeDevice(long day, int hour, int minute) {
            set(day, hour, minute);
        }

        void set(long day, int hour, int minute) {
            local = day * 86_400_000L + (hour * 60L + minute) * 60_000L;
        }

        void add(long millis) {
            local += millis;
        }

        @Override
        public long localMillis() {
            return local;
        }
    }

    public static final class FakeAssets implements Assets {
        public final Map<String, JsonValue> files = new LinkedHashMap<>();
        public final Map<String, TextureRegion> regions = new LinkedHashMap<>();
        /** Other loaded assets by ID (textures). */
        public final Map<String, Object> objects = new LinkedHashMap<>();
        public int generation;

        public void put(String id, String json) {
            files.put(id, new JsonReader().parse(json));
        }

        @Override
        public <T> T get(String id, Class<T> type) {
            Object o = objects.get(id);
            return type.cast(o != null ? o : files.get(id));
        }

        @Override
        public TextureRegion region(String id) {
            TextureRegion r = regions.get(id);
            if (r == null) {
                throw new IllegalArgumentException("no region " + id);
            }
            return r;
        }

        @Override
        public AsyncLoad loadGroup(String group) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void unloadGroup(String group) {
        }

        @Override
        public boolean isLoaded(String id) {
            return files.containsKey(id);
        }

        @Override
        public boolean contains(String id) {
            return files.containsKey(id) || objects.containsKey(id);
        }

        @Override
        public int generation() {
            return generation;
        }

        @Override
        public String path(String id) {
            return id.replace('.', '/') + ".json";
        }
    }
}
