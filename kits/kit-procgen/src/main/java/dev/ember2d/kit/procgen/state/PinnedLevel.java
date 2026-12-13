package dev.ember2d.kit.procgen.state;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember2d.assets.Assets;
import dev.ember2d.core.Log;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.GenParams;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.ProcgenDataException;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import dev.ember2d.kit.procgen.build.TileLayers;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * A pinned level (F-076, ADR-030 5A): a graph or pipeline ID, a seed, parameters and a designer's changes in F-073's
 * format (tiles per layer, objects removed, moved, changed or added), kept in a {@code *.level.json} asset. The level is
 * generated and the changes applied on top, so the graph can still change: a change whose target is gone (an orphan)
 * is skipped with a warning and listed by {@link #orphans}.
 * <pre>
 * {"version": 1, "source": "levelgen/dungeon_graph", "seed": "000000000000002a", "params": {"rooms": "6"},
 *  "changes": {"tiles": [{"layer": "walls", "x": 3, "y": 4, "gid": 0}], "added": 2,
 *   "objects": [{"id": "o12", "removed": true}, {"id": "o3", "x": 4, "y": 7}, {"id": "+1", "type": "chest",
 *   "x": 9, "y": 2, "props": {"gold": 5}}]}}
 * </pre>
 * Change keys ({@link #changeKeys}) name one change each: {@code tile:<layer>:<x>,<y>} or {@code object:<id>}.
 */
@PublicApi
public final class PinnedLevel {

    /** The file format version this code writes and reads. */
    public static final int VERSION = 1;
    private static final Log LOG = Log.get("procgen");

    private final String source;
    private final long seed;
    private final GenParams params;
    private final LevelChanges changes;

    private PinnedLevel(String source, long seed, GenParams params, LevelChanges changes) {
        this.source = source;
        this.seed = seed;
        this.params = params;
        this.changes = changes;
    }

    /** A pinned level without changes. */
    public static PinnedLevel of(String source, long seed, GenParams params) {
        if (source == null || source.isEmpty()) {
            throw new IllegalArgumentException("source: a graph or pipeline ID is required");
        }
        return new PinnedLevel(source, seed, copy(params), new LevelChanges());
    }

    /** Parses {@code *.level.json} text; {@code file} names it in messages. */
    public static PinnedLevel parse(String text, String file) {
        JsonValue json;
        try {
            json = new JsonReader().parse(text);
        } catch (RuntimeException e) {
            throw new ProcgenDataException(file, List.of("not JSON: " + e.getMessage()));
        }
        return parse(json, file);
    }

    /**
     * Reads a pinned level.
     *
     * @throws ProcgenDataException listing every problem
     */
    public static PinnedLevel parse(JsonValue json, String file) {
        List<String> problems = new ArrayList<>();
        if (json == null || !json.isObject()) {
            throw new ProcgenDataException(file, List.of("must be a JSON object"));
        }
        int version = json.getInt("version", -1);
        if (version != VERSION) {
            problems.add("version: " + version + " (this game reads " + VERSION + ")");
        }
        String source = json.getString("source", null);
        if (source == null || source.isEmpty()) {
            problems.add("source: the graph or pipeline ID is required");
        }
        long seed = 0L;
        try {
            seed = Hex.parse(json.getString("seed", null), "seed");
        } catch (IllegalArgumentException e) {
            problems.add(e.getMessage());
        }
        GenParams params = new GenParams();
        JsonValue p = json.get("params");
        if (p != null) {
            for (JsonValue v = p.child; v != null; v = v.next) {
                if (v.name.equals("depth")) {
                    params.depth = v.asInt();
                } else if (v.name.equals("difficulty")) {
                    params.difficulty = v.asFloat();
                } else {
                    params.values.put(v.name, v.asString());
                }
            }
        }
        LevelChanges changes = new LevelChanges();
        JsonValue c = json.get("changes");
        if (c != null) {
            readChanges(c, changes, problems);
        }
        if (!problems.isEmpty()) {
            throw new ProcgenDataException(file, problems);
        }
        return new PinnedLevel(source, seed, params, changes);
    }

    private static void readChanges(JsonValue c, LevelChanges changes, List<String> problems) {
        JsonValue tiles = c.get("tiles");
        if (tiles != null) {
            int i = 0;
            for (JsonValue t = tiles.child; t != null; t = t.next, i++) {
                String layer = t.getString("layer", null);
                if (layer == null || !t.has("x") || !t.has("y") || !t.has("gid")) {
                    problems.add("changes.tiles[" + i + "]: layer, x, y and gid are required");
                    continue;
                }
                changes.setTile(layer, t.getInt("x"), t.getInt("y"), t.getInt("gid"));
            }
        }
        changes.nextAdded = Math.max(1, c.getInt("added", 1));
        JsonValue objects = c.get("objects");
        if (objects != null) {
            int i = 0;
            for (JsonValue o = objects.child; o != null; o = o.next, i++) {
                String id = o.getString("id", null);
                if (id == null || id.isEmpty()) {
                    problems.add("changes.objects[" + i + "]: id is required");
                    continue;
                }
                LevelChanges.ObjectChange ch = new LevelChanges.ObjectChange(id);
                ch.removed = o.getBoolean("removed", false);
                if (o.has("x") || o.has("y")) {
                    ch.moved = true;
                    ch.x = o.getFloat("x", 0f);
                    ch.y = o.getFloat("y", 0f);
                }
                ch.addedType = o.getString("type", null);
                ch.addedLayer = o.getString("layer", null);
                if (id.startsWith("+") && ch.addedType == null) {
                    problems.add("changes.objects[" + i + "] \"" + id + "\": an added object needs its type");
                }
                JsonValue props = o.get("props");
                if (props != null) {
                    for (JsonValue v = props.child; v != null; v = v.next) {
                        ch.properties.put(v.name, value(v));
                    }
                }
                changes.objects.put(id, ch);
            }
        }
    }

    private static Object value(JsonValue v) {
        if (v.isBoolean()) {
            return v.asBoolean();
        }
        if (v.isLong()) {
            return v.asInt();
        }
        if (v.isDouble()) {
            return v.asFloat();
        }
        return v.asString();
    }

    /**
     * Loads a pinned level asset (JSON) and returns its level: generated from the source, seed and parameters, with
     * the changes applied (orphans skipped with a warning each).
     *
     * @throws ProcgenDataException for a bad file or source
     */
    public static GeneratedLevel load(LevelGenerator generator, Assets assets, String levelAssetId) {
        PinnedLevel pinned = parse(assets.get(levelAssetId, JsonValue.class), assets.path(levelAssetId));
        return pinned.generate(generator);
    }

    /** Generates the level and applies the changes. */
    public GeneratedLevel generate(LevelGenerator generator) {
        GeneratedLevel level = generator.generate(source, seed, params());
        applyTo(level);
        return level;
    }

    /** Applies the changes to a level of this source and seed, logging each orphan (before {@code finish}). */
    public void applyTo(GeneratedLevel level) {
        changes.applyTo(level);
    }

    public String source() {
        return source;
    }

    public long seed() {
        return seed;
    }

    /** A copy of the parameters. */
    public GenParams params() {
        return copy(params);
    }

    /** The live changes; tools add to them. */
    public LevelChanges changes() {
        return changes;
    }

    /** The change keys in order: {@code tile:<layer>:<x>,<y>} then {@code object:<id>}. */
    public List<String> changeKeys() {
        List<String> out = new ArrayList<>();
        for (String key : changes.tiles.keySet()) {
            int sep = key.indexOf('\u0000');
            out.add("tile:" + key.substring(0, sep) + ":" + key.substring(sep + 1));
        }
        for (String id : changes.objects.keySet()) {
            out.add("object:" + id);
        }
        return out;
    }

    /** A short text for a change key, for lists ("walls 3,4: tile 0", "o12: removed", "+1: added chest"). */
    public String describe(String key) {
        if (key.startsWith("tile:")) {
            String rest = key.substring("tile:".length());
            int colon = rest.lastIndexOf(':');
            Integer gid = changes.tiles.get(rest.substring(0, colon) + '\u0000' + rest.substring(colon + 1));
            return rest.substring(0, colon) + " " + rest.substring(colon + 1) + ": "
                    + (gid == null ? "?" : gid == 0 ? "cleared" : "tile " + gid);
        }
        String id = key.substring("object:".length());
        LevelChanges.ObjectChange c = changes.objects.get(id);
        if (c == null) {
            return id + ": ?";
        }
        List<String> parts = new ArrayList<>();
        if (c.added()) {
            parts.add("added " + c.addedType);
        }
        if (c.removed) {
            parts.add("removed");
        }
        if (c.moved && !c.added()) {
            parts.add("moved to " + num(c.x) + "," + num(c.y));
        }
        if (!c.properties.isEmpty()) {
            parts.add("properties " + c.properties.keySet());
        }
        return id + ": " + String.join(", ", parts);
    }

    /**
     * This pinned level with other changes (a tool's edits, rebuilt from scratch), keeping this level's changes named
     * by {@code keep} (the orphans, which a tool cannot show) where the new changes have none for the same target.
     */
    public PinnedLevel withChanges(LevelChanges fresh, List<String> keep) {
        LevelChanges merged = new LevelChanges();
        merged.tiles.putAll(fresh.tiles);
        merged.objects.putAll(fresh.objects);
        merged.nextAdded = fresh.nextAdded;
        for (String key : keep) {
            if (key.startsWith("tile:")) {
                String rest = key.substring("tile:".length());
                int colon = rest.lastIndexOf(':');
                String k = rest.substring(0, colon) + '\u0000' + rest.substring(colon + 1);
                Integer gid = changes.tiles.get(k);
                if (gid != null && !merged.tiles.containsKey(k)) {
                    merged.tiles.put(k, gid);
                }
            } else if (key.startsWith("object:")) {
                String id = key.substring("object:".length());
                LevelChanges.ObjectChange c = changes.objects.get(id);
                if (c != null && !merged.objects.containsKey(id)) {
                    merged.objects.put(id, c);
                }
            }
        }
        return new PinnedLevel(source, seed, copy(params), merged);
    }

    /** Forgets one change (an orphan's Remove button); returns whether there was one. */
    public boolean removeChange(String key) {
        if (key.startsWith("tile:")) {
            String rest = key.substring("tile:".length());
            int colon = rest.lastIndexOf(':');
            return colon > 0 && changes.tiles.remove(rest.substring(0, colon) + '\u0000' + rest.substring(colon + 1))
                    != null;
        }
        return key.startsWith("object:") && changes.objects.remove(key.substring("object:".length())) != null;
    }

    /**
     * The change keys whose targets a level (as generated, before changes) does not have: a tile change on a missing
     * layer or outside the grid, a change of an object ID the level did not place. Added objects are never orphans.
     */
    public List<String> orphans(GeneratedLevel generated) {
        Objects.requireNonNull(generated, "generated");
        List<String> out = new ArrayList<>();
        TileLayers layers = generated.layers();
        int w = generated.grid().width();
        int h = generated.grid().height();
        for (String key : changes.tiles.keySet()) {
            int sep = key.indexOf('\u0000');
            int comma = key.indexOf(',', sep);
            int x = Integer.parseInt(key.substring(sep + 1, comma));
            int y = Integer.parseInt(key.substring(comma + 1));
            if (layers.find(key.substring(0, sep)) == null || x < 0 || y < 0 || x >= w || y >= h) {
                out.add("tile:" + key.substring(0, sep) + ":" + key.substring(sep + 1));
            }
        }
        Set<String> ids = new HashSet<>();
        for (PlacedObjects.PlacedObject o : generated.objects().all()) {
            if (o.genId != null) {
                ids.add(o.genId);
            }
        }
        for (LevelChanges.ObjectChange c : changes.objects.values()) {
            if (!c.added() && !ids.contains(c.genId)) {
                out.add("object:" + c.genId);
            }
        }
        return out;
    }

    /** The {@code *.level.json} text: one line per change, so diffs stay readable. */
    public String toJson() {
        StringBuilder out = new StringBuilder(256);
        out.append("{\n \"version\": ").append(VERSION).append(",\n \"source\": ").append(quote(source))
                .append(",\n \"seed\": ").append(quote(Hex.of(seed))).append(",\n \"params\": {");
        List<String> ps = new ArrayList<>();
        if (params.depth != 0) {
            ps.add("\"depth\": " + params.depth);
        }
        if (params.difficulty != 0f) {
            ps.add("\"difficulty\": " + num(params.difficulty));
        }
        List<String> names = new ArrayList<>();
        for (ObjectMap.Entry<String, String> e : params.values.entries()) {
            names.add(e.key);
        }
        names.sort(null);
        for (String n : names) {
            ps.add(quote(n) + ": " + quote(params.values.get(n)));
        }
        out.append(String.join(", ", ps)).append("},\n \"changes\": {\n  \"tiles\": [");
        boolean first = true;
        for (Map.Entry<String, Integer> e : changes.tiles.entrySet()) {
            String key = e.getKey();
            int sep = key.indexOf('\u0000');
            int comma = key.indexOf(',', sep);
            out.append(first ? "\n   " : ",\n   ").append("{\"layer\": ").append(quote(key.substring(0, sep)))
                    .append(", \"x\": ").append(key, sep + 1, comma).append(", \"y\": ").append(key.substring(comma + 1))
                    .append(", \"gid\": ").append(e.getValue()).append('}');
            first = false;
        }
        out.append(first ? "" : "\n  ").append("],\n  \"added\": ").append(changes.nextAdded)
                .append(",\n  \"objects\": [");
        first = true;
        for (LevelChanges.ObjectChange c : changes.objects.values()) {
            out.append(first ? "\n   " : ",\n   ").append("{\"id\": ").append(quote(c.genId));
            if (c.added()) {
                out.append(", \"type\": ").append(quote(c.addedType));
                if (c.addedLayer != null) {
                    out.append(", \"layer\": ").append(quote(c.addedLayer));
                }
            }
            if (c.removed) {
                out.append(", \"removed\": true");
            }
            if (c.moved) {
                out.append(", \"x\": ").append(num(c.x)).append(", \"y\": ").append(num(c.y));
            }
            if (!c.properties.isEmpty()) {
                out.append(", \"props\": {");
                boolean firstProp = true;
                for (Map.Entry<String, Object> p : c.properties.entrySet()) {
                    out.append(firstProp ? "" : ", ").append(quote(p.getKey())).append(": ");
                    Object v = p.getValue();
                    if (v instanceof Float f) {
                        out.append(Float.toString(f));   // keeps ".0": read back as a float
                    } else if (v instanceof Integer || v instanceof Boolean) {
                        out.append(v);
                    } else {
                        out.append(quote(String.valueOf(v)));
                    }
                    firstProp = false;
                }
                out.append('}');
            }
            out.append('}');
            first = false;
        }
        out.append(first ? "" : "\n  ").append("]\n }\n}\n");
        return out.toString();
    }

    /** Logs the orphans of a level once each (games call it after {@link #generate} when they want the list). */
    public void logOrphans(GeneratedLevel generated) {
        for (String key : orphans(generated)) {
            LOG.warn(source + ": pinned change " + key + " has no target now (the graph changed)");
        }
    }

    private static String num(float v) {
        return v == Math.rint(v) && Math.abs(v) < 1e9f ? Long.toString((long) v) : Float.toString(v);
    }

    private static String quote(String s) {
        StringBuilder b = new StringBuilder(s.length() + 2).append('"');
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            switch (ch) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                case '\n' -> b.append("\\n");
                case '\r' -> b.append("\\r");
                case '\t' -> b.append("\\t");
                default -> {
                    if (ch < 0x20) {
                        b.append(String.format("\\u%04x", (int) ch));
                    } else {
                        b.append(ch);
                    }
                }
            }
        }
        return b.append('"').toString();
    }

    private static GenParams copy(GenParams p) {
        GenParams out = new GenParams();
        if (p != null) {
            out.depth = p.depth;
            out.difficulty = p.difficulty;
            out.values.putAll(p.values);
        }
        return out;
    }
}
