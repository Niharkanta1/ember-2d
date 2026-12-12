package dev.ember2d.editor.levelgen;

import java.util.List;

/**
 * New Level Graph templates (F-075): small graphs that parse and generate with the built-in steps, laid out left to
 * right; most declare a parameter so the form's links are shown from the start.
 */
public final class GraphTemplates {

    /** A template: its menu name and a one-line description. */
    public enum Template {
        DUNGEON("Dungeon", "rooms and corridors (bsp), start and exit marks, a playability check"),
        CAVE("Cave", "cellular caves, start and exit marks, a playability check"),
        PLATFORMER_ROOMS("Platformer rooms", "rooms from a room set in slots (rooms_grid), side on"),
        OVERWORLD("Overworld", "noise bands of water, grass and hills");

        public final String title;
        public final String help;

        Template(String title, String help) {
            this.title = title;
            this.help = help;
        }
    }

    private GraphTemplates() {
    }

    public static List<Template> all() {
        return List.of(Template.values());
    }

    /**
     * A template's graph text.
     *
     * @param roomSet the room set asset ID for {@link Template#PLATFORMER_ROOMS} (null: {@code rooms/set}, to change
     *     in the form)
     */
    public static String text(Template t, String roomSet) {
        return switch (t) {
            case DUNGEON -> """
                    {
                     "version": 1,
                     "size": [64, 48],
                     "tileSize": 16,
                     "kinds": ["empty", "floor", "wall"],
                     "attempts": 20,
                     "params": [
                      {"name": "loops", "type": "float", "default": 0.1, "min": 0, "max": 0.5}
                     ],
                     "nodes": [
                      {"id": "rooms", "type": "bsp", "minLeaf": 9, "roomMin": 4, "loops": {"$": "loops"},
                       "editor": {"x": 0, "y": 0}},
                      {"id": "marks", "type": "marks", "in": "rooms", "start": "random", "exit": "farthest",
                       "editor": {"x": 220, "y": 0}},
                      {"id": "playable", "type": "check", "in": "marks", "minPath": 20, "editor": {"x": 440, "y": 0}},
                      {"id": "out", "type": "output", "in": "playable", "editor": {"x": 660, "y": 0}}
                     ]
                    }
                    """;
            case CAVE -> """
                    {
                     "version": 1,
                     "size": [64, 48],
                     "tileSize": 16,
                     "kinds": ["empty", "floor", "wall"],
                     "attempts": 20,
                     "params": [
                      {"name": "fill", "type": "float", "default": 0.47, "min": 0.4, "max": 0.6}
                     ],
                     "nodes": [
                      {"id": "cave", "type": "cave", "fill": {"$": "fill"}, "smooth": 5, "minRegion": 40,
                       "editor": {"x": 0, "y": 0}},
                      {"id": "marks", "type": "marks", "in": "cave", "start": "leftmost", "exit": "farthest",
                       "editor": {"x": 220, "y": 0}},
                      {"id": "playable", "type": "check", "in": "marks", "minPath": 20, "editor": {"x": 440, "y": 0}},
                      {"id": "out", "type": "output", "in": "playable", "editor": {"x": 660, "y": 0}}
                     ]
                    }
                    """;
            case PLATFORMER_ROOMS -> """
                    {
                     "version": 1,
                     "size": [64, 64],
                     "tileSize": 16,
                     "kinds": ["empty", "floor", "wall"],
                     "attempts": 20,
                     "nodes": [
                      {"id": "border", "type": "fill", "kind": "wall", "editor": {"x": 0, "y": 0}},
                      {"id": "rooms", "type": "rooms_grid", "in": "border", "rooms": "%s", "slots": [4, 4],
                       "editor": {"x": 220, "y": 0}},
                      {"id": "out", "type": "output", "in": "rooms", "editor": {"x": 440, "y": 0}}
                     ]
                    }
                    """.formatted(roomSet == null || roomSet.isBlank() ? "rooms/set" : roomSet);
            case OVERWORLD -> """
                    {
                     "version": 1,
                     "size": [96, 64],
                     "tileSize": 16,
                     "kinds": ["empty", "water", "grass", "hill"],
                     "attempts": 5,
                     "params": [
                      {"name": "scale", "type": "float", "default": 14, "min": 4, "max": 40}
                     ],
                     "nodes": [
                      {"id": "land", "type": "noise", "mode": "map", "scale": {"$": "scale"}, "octaves": 4,
                       "bands": [{"below": 0.35, "kind": "water"}, {"below": 0.7, "kind": "grass"},
                        {"below": 1.01, "kind": "hill"}],
                       "editor": {"x": 0, "y": 0}},
                      {"id": "out", "type": "output", "in": "land", "editor": {"x": 220, "y": 0}}
                     ]
                    }
                    """;
        };
    }
}
