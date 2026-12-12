package dev.ember2d.kit.procgen;

import dev.ember2d.core.Log;
import dev.ember2d.core.PublicApi;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;

/**
 * The level the editor's "Play this seed" asks for (F-075): a graph or pipeline asset ID, a seed and parameter values,
 * passed to the game's dev run as the system properties {@link #GRAPH}, {@link #SEED} and {@link #PARAMS}
 * ({@code name=value;name=value}). Only the editor's Gradle init script sets them, on the desktop {@code run} task,
 * so release builds and Android never see them.
 *
 * <p>{@link LevelGenerator#generateAsync(String, long, GenParams)} applies it by itself: the game's first generation
 * of that ID uses the seed and values instead of its own, once (later generations, such as "New seed", are the
 * game's). Games that pick a level at start can open it directly with {@link #requested()}.
 */
@PublicApi
public final class DevLevel {

    public static final String GRAPH = "ember.levelgen.graph";
    public static final String SEED = "ember.levelgen.seed";
    public static final String PARAMS = "ember.levelgen.params";

    private static final Log LOG = Log.get("procgen");
    private static boolean used;

    private final String id;
    private final long seed;
    private final Map<String, String> values;

    public DevLevel(String id, long seed, Map<String, String> values) {
        this.id = Objects.requireNonNull(id, "id");
        this.seed = seed;
        this.values = Collections.unmodifiableMap(new LinkedHashMap<>(values));
    }

    /** The asset ID of the graph or pipeline. */
    public String id() {
        return id;
    }

    public long seed() {
        return seed;
    }

    /** Parameter values by name, in the order given. */
    public Map<String, String> values() {
        return values;
    }

    /** The values as generation parameters, over {@code base} (its depth and difficulty kept; null: defaults). */
    public GenParams params(GenParams base) {
        GenParams p = new GenParams();
        if (base != null) {
            p.depth = base.depth;
            p.difficulty = base.difficulty;
            p.values.putAll(base.values);
        }
        for (Map.Entry<String, String> e : values.entrySet()) {
            p.values.put(e.getKey(), e.getValue());
        }
        return p;
    }

    /** The level the system properties ask for, or null when {@link #GRAPH} is not set. */
    public static DevLevel requested() {
        return parse(System::getProperty);
    }

    /**
     * The level some properties ask for, or null when {@link #GRAPH} is not set.
     *
     * @throws IllegalArgumentException for a seed that is not a number or a value without {@code =}
     */
    public static DevLevel parse(UnaryOperator<String> properties) {
        String id = properties.apply(GRAPH);
        if (id == null || id.isBlank()) {
            return null;
        }
        String s = properties.apply(SEED);
        long seed = 0L;
        if (s != null && !s.isBlank()) {
            String t = s.trim();
            try {
                seed = t.startsWith("0x") || t.startsWith("0X") ? Long.parseUnsignedLong(t.substring(2), 16)
                        : Long.parseLong(t);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException(SEED + ": not a number (" + s + ")");
            }
        }
        Map<String, String> values = new LinkedHashMap<>();
        String p = properties.apply(PARAMS);
        if (p != null && !p.isBlank()) {
            for (String pair : p.split(";")) {
                if (pair.isBlank()) {
                    continue;
                }
                int eq = pair.indexOf('=');
                if (eq <= 0) {
                    throw new IllegalArgumentException(PARAMS + ": name=value;name=value (was " + p + ")");
                }
                values.put(pair.substring(0, eq).trim(), pair.substring(eq + 1).trim());
            }
        }
        return new DevLevel(id.trim(), seed, values);
    }

    /** The text of {@link #PARAMS} for values. */
    public static String format(Map<String, String> values) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : values.entrySet()) {
            if (sb.length() > 0) {
                sb.append(';');
            }
            sb.append(e.getKey()).append('=').append(e.getValue());
        }
        return sb.toString();
    }

    /** The requested level for this ID if it was not used yet (then it is used), else null. */
    static synchronized DevLevel take(String id) {
        if (used) {
            return null;
        }
        DevLevel dev;
        try {
            dev = requested();
        } catch (IllegalArgumentException e) {
            used = true;
            LOG.warn("Ignoring the editor's level: " + e.getMessage());
            return null;
        }
        if (dev == null || !dev.id.equals(id)) {
            return null;
        }
        used = true;
        LOG.info("Level from the editor: " + id + " seed " + dev.seed + (dev.values.isEmpty() ? ""
                : " " + format(dev.values)));
        return dev;
    }

    /** Lets the next generation apply the requested level again (tests). */
    static synchronized void reset() {
        used = false;
    }
}
