package dev.ember2d.demo.physics;

import java.util.List;

/** The demo's levels (F-036). */
final class Levels {

    /** One level: its map is {@code map.level<N>} in the asset group {@code level<N>}. */
    record Level(int number, String title) {

        String mapId() {
            return "map.level" + number;
        }

        /** The level's look: lighting, post-processing and weather (F-036). */
        String lookId() {
            return "look.level" + number;
        }

        String group() {
            return "level" + number;
        }

        /** Global-data key of the best time in seconds (I-230). */
        String bestTimeKey() {
            return "best.level" + number;
        }
    }

    static final List<Level> ALL = List.of(new Level(1, "Sunset Woods"), new Level(2, "Flooded Mine"),
            new Level(3, "Night Storm"));

    private Levels() {
    }

    static int count() {
        return ALL.size();
    }

    /**
     * @throws IllegalArgumentException for a number outside 1 to {@link #count()}
     */
    static Level get(int number) {
        if (number < 1 || number > ALL.size()) {
            throw new IllegalArgumentException("level must be from 1 to " + ALL.size() + " (was " + number + ")");
        }
        return ALL.get(number - 1);
    }
}
