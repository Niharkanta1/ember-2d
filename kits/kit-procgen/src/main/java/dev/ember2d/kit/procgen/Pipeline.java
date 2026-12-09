package dev.ember2d.kit.procgen;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.grid.CellKinds;
import java.util.ArrayList;
import java.util.List;

/**
 * A generation pipeline (F-040), from JSON ({@code levelgen/<id>.gen.json}):
 *
 * <pre>
 * {"version": 1, "size": [96, 64], "tileSize": 16, "kinds": ["empty", "floor", "wall"], "tiles": "map.tiles",
 *  "steps": [{"step": "cave", "fill": 0.47, "smooth": 5}, {"step": "paint", ...}], "attempts": 20}
 * </pre>
 * {@code size} in cells, {@code tileSize} in pixels (default 16), {@code kinds} (the first is id 0),
 * {@code tiles} (the map asset whose tilesets painted tiles come from), {@code steps} in order, {@code attempts}
 * (default 10): how often a failed check retries with a derived seed.
 */
@PublicApi
public final class Pipeline {

    private static final List<String> FIELDS = List.of("version", "size", "tileSize", "kinds", "tiles", "steps",
            "attempts");

    final String id;
    final int width;
    final int height;
    final int tileSize;
    final CellKinds kinds;
    final String tiles;
    final Step[] steps;
    final String[] stepNames;
    final JsonValue[] params;
    final int attempts;

    private Pipeline(String id, int width, int height, int tileSize, CellKinds kinds, String tiles, Step[] steps,
            String[] stepNames, JsonValue[] params, int attempts) {
        this.id = id;
        this.width = width;
        this.height = height;
        this.tileSize = tileSize;
        this.kinds = kinds;
        this.tiles = tiles;
        this.steps = steps;
        this.stepNames = stepNames;
        this.params = params;
        this.attempts = attempts;
    }

    public String id() {
        return id;
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    public CellKinds kinds() {
        return kinds;
    }

    public int stepCount() {
        return steps.length;
    }

    public String stepName(int i) {
        return stepNames[i];
    }

    public int attempts() {
        return attempts;
    }

    /**
     * Parses a pipeline.
     *
     * @throws ProcgenDataException listing every problem with its JSON path
     */
    public static Pipeline parse(JsonValue json, String id, String file, StepRegistry registry) {
        List<String> problems = new ArrayList<>();
        if (json == null || !json.isObject()) {
            throw new ProcgenDataException(file, List.of("must hold a JSON object"));
        }
        for (JsonValue f = json.child; f != null; f = f.next) {
            if (!FIELDS.contains(f.name)) {
                problems.add(f.name + ": unknown field (fields: " + FIELDS + ")");
            }
        }
        if (json.getInt("version", 0) != 1) {
            problems.add("version: must be 1");
        }
        JsonValue size = json.get("size");
        int w = 0;
        int h = 0;
        if (size == null || !size.isArray() || size.size != 2) {
            problems.add("size: required, [width, height] in cells");
        } else {
            w = size.getInt(0);
            h = size.getInt(1);
            if (w < 2 || h < 2 || w > 4096 || h > 4096) {
                problems.add("size: 2 to 4096 cells each way (was " + w + " x " + h + ")");
            }
        }
        int tileSize = json.getInt("tileSize", 16);
        if (tileSize <= 0) {
            problems.add("tileSize: must be > 0");
        }
        CellKinds kinds = null;
        JsonValue k = json.get("kinds");
        if (k == null || !k.isArray() || k.size == 0) {
            problems.add("kinds: required, a list of cell kind names (the first is id 0)");
        } else {
            List<String> names = new ArrayList<>();
            for (JsonValue c = k.child; c != null; c = c.next) {
                names.add(c.asString());
            }
            try {
                kinds = new CellKinds(names);
            } catch (IllegalArgumentException e) {
                problems.add("kinds: " + e.getMessage());
            }
        }
        int attempts = json.getInt("attempts", 10);
        if (attempts < 1) {
            problems.add("attempts: must be at least 1");
        }
        List<Step> steps = new ArrayList<>();
        List<String> names = new ArrayList<>();
        List<JsonValue> params = new ArrayList<>();
        JsonValue list = json.get("steps");
        if (list == null || !list.isArray() || list.size == 0) {
            problems.add("steps: must be a non-empty array");
        } else {
            int i = 0;
            for (JsonValue s = list.child; s != null; s = s.next, i++) {
                String path = "steps[" + i + "]";
                String name = s.isObject() ? s.getString("step", null) : null;
                if ("merge".equals(name) || "output".equals(name)) {
                    problems.add(path + ".step: " + name + " is a level graph node (F-072), not a pipeline step");
                    continue;
                }
                Step step = name == null ? null : registry.create(name);
                if (step == null) {
                    problems.add(path + ".step: " + (name == null ? "required" : "unknown step \"" + name + "\"")
                            + "; steps: " + registry.names());
                    continue;
                }
                if (kinds != null) {
                    List<String> found = new ArrayList<>();
                    try {
                        step.validate(s, kinds, found);
                    } catch (IllegalArgumentException e) {
                        found.add(e.getMessage());
                    }
                    for (String p : found) {
                        problems.add(path + " (" + name + "): " + p);
                    }
                }
                steps.add(step);
                names.add(name);
                params.add(s);
            }
        }
        if (!problems.isEmpty()) {
            throw new ProcgenDataException(file, problems);
        }
        return new Pipeline(id, w, h, tileSize, kinds, json.getString("tiles", null), steps.toArray(new Step[0]),
                names.toArray(new String[0]), params.toArray(new JsonValue[0]), attempts);
    }
}
