package dev.ember2d.demo.climate;

import dev.ember2d.climate.Climate;

/**
 * A scripted look at each feature (dev runs with {@code -Dclimate.tour}; pairs with the dev tools' timed screenshots,
 * {@code ember.screenshotAt}): every {@link #STEP} seconds the next scene is set with the clock stopped, and the demo
 * exits after the last one. Stop {@code n} is shown from {@code n * STEP} to {@code (n + 1) * STEP} seconds after
 * the scene starts; take shots near the end of each step so weather transitions have finished.
 */
final class Tour {

    static final String PROPERTY = "climate.tour";
    static final float STEP = 3f;

    /** Season index, hour, minute, weather (null: the forecast), lit, indoors, label. */
    record Stop(int season, int hour, int minute, String weather, boolean lit, boolean indoors, String label) {
    }

    static final Stop[] STOPS = {
        new Stop(0, 6, 30, "clear", true, false, "spring dawn: low warm sun, long shadows"),
        new Stop(0, 12, 0, "clear", true, false, "spring noon: white light, short shadows"),
        new Stop(0, 19, 45, "clear", true, false, "spring dusk: orange sky, lamps on"),
        new Stop(0, 23, 0, "clear", true, false, "spring night: the moon"),
        new Stop(0, 11, 0, "rain", true, false, "rain"),
        new Stop(0, 11, 0, "storm", true, false, "storm with lightning"),
        new Stop(2, 12, 0, "cloudy", true, false, "autumn, cloud shadows"),
        new Stop(2, 12, 0, "fog", true, false, "autumn fog"),
        new Stop(3, 12, 0, "snow", true, false, "winter snow"),
        new Stop(1, 12, 0, "windy", true, false, "summer wind"),
        new Stop(0, 23, 0, "clear", false, false, "unlit night: the grade alone"),
        new Stop(0, 12, 0, "rain", true, true, "indoors in the rain"),
    };

    private final MeadowScene scene;
    private final Climate climate;
    private float time;
    private int stop = -1;

    Tour(MeadowScene scene, Climate climate) {
        this.scene = scene;
        this.climate = climate;
    }

    /** Returns true when the tour is over. */
    boolean update(float delta) {
        time += delta;
        int due = (int) (time / STEP);
        if (due >= STOPS.length) {
            return true;
        }
        if (due != stop) {
            stop = due;
            Stop s = STOPS[stop];
            climate.clock().setSpeed(0f);
            climate.clock().set(1, s.season(), 1, s.hour() * 60f + s.minute());
            if (s.weather() == null) {
                climate.weather().release();
            } else {
                climate.weather().force(s.weather(), 0f);
            }
            scene.setLit(s.lit());
            climate.setIndoors(s.indoors(), 0.3f);
            scene.show("Tour " + (stop + 1) + "/" + STOPS.length + ": " + s.label());
        }
        return false;
    }
}
