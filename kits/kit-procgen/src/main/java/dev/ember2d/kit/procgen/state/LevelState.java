package dev.ember2d.kit.procgen.state;

import com.badlogic.gdx.utils.ObjectMap;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.GenParams;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.save.SaveCodec;
import dev.ember2d.save.SaveData;
import java.util.List;
import java.util.Map;

/**
 * What a save needs to bring a generated level back (F-073, ADR-030 4A): the graph or pipeline ID, the seed and the
 * attempt seed that succeeded, the parameters, a fingerprint (the level's checksum as generated), the changes made in
 * play, and optionally a snapshot. Store it with {@link #CODEC}; {@code LevelGenerator.restore} rebuilds the level.
 */
@PublicApi
public final class LevelState {

    /** The save format version this code writes and reads. */
    public static final int VERSION = 1;

    /** Writes and reads a level state in {@link SaveData} (F-013). */
    public static final SaveCodec<LevelState> CODEC = new SaveCodec<>() {
        @Override
        public void write(LevelState s, SaveData out) {
            s.write(out);
        }

        @Override
        public LevelState read(SaveData in) {
            return LevelState.read(in);
        }
    };

    private final String source;
    private final long seed;
    private final long attemptSeed;
    private final long fingerprint;
    private final GenParams params;
    private final LevelChanges changes;
    private LevelSnapshot snapshot;

    private LevelState(String source, long seed, long attemptSeed, long fingerprint, GenParams params,
            LevelChanges changes) {
        this.source = source;
        this.seed = seed;
        this.attemptSeed = attemptSeed;
        this.fingerprint = fingerprint;
        this.params = params;
        this.changes = changes;
    }

    /**
     * A state for a level just generated (before any change).
     *
     * @param params the parameters it was generated with, or null for none
     */
    public static LevelState of(GeneratedLevel level, GenParams params) {
        return new LevelState(level.sourceId(), level.seed(), level.attemptSeed(), level.checksum(), copy(params),
                new LevelChanges());
    }

    public String source() {
        return source;
    }

    public long seed() {
        return seed;
    }

    /** The seed of the attempt that succeeded; a restore runs only this attempt. */
    public long attemptSeed() {
        return attemptSeed;
    }

    /** The level's checksum as generated; a restore compares it with the regenerated level's. */
    public long fingerprint() {
        return fingerprint;
    }

    /** A copy of the parameters. */
    public GenParams params() {
        return copy(params);
    }

    /** The live record of changes made in play; the game adds to it. */
    public LevelChanges changes() {
        return changes;
    }

    /**
     * Keeps a snapshot of the level as generated, so the save restores even after the game's generator data changed.
     * Call it before changing the level. Returns this.
     *
     * @throws IllegalArgumentException if the level is not the one this state describes (other checksum)
     */
    public LevelState keepSnapshot(GeneratedLevel level) {
        if (level.checksum() != fingerprint) {
            throw new IllegalArgumentException("keepSnapshot: the level's checksum differs from this state's "
                    + "fingerprint (take the snapshot of the level as generated, before changes)");
        }
        snapshot = LevelSnapshot.of(level);
        return this;
    }

    public boolean hasSnapshot() {
        return snapshot != null;
    }

    /** The snapshot, or null. */
    public LevelSnapshot snapshot() {
        return snapshot;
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

    // ---- save format ----------------------------------------------------------------------------------------

    private void write(SaveData out) {
        out.set("v", VERSION);
        out.set("source", source);
        out.set("seed", Hex.of(seed));
        out.set("attempt", Hex.of(attemptSeed));
        out.set("fingerprint", Hex.of(fingerprint));
        out.set("depth", params.depth);
        out.set("difficulty", params.difficulty);
        SaveData values = out.child("params");
        for (ObjectMap.Entry<String, String> e : params.values.entries()) {
            values.set(e.key, e.value);
        }
        StringBuilder tiles = new StringBuilder();
        for (Map.Entry<String, Integer> e : changes.tiles.entrySet()) {
            String key = e.getKey();
            int sep = key.indexOf('\u0000');
            if (tiles.length() > 0) {
                tiles.append(';');
            }
            tiles.append(Text.escape(key.substring(0, sep))).append(':').append(key.substring(sep + 1)).append('=')
                    .append(e.getValue());
        }
        out.set("tiles", tiles.toString());
        out.set("added", changes.nextAdded);
        List<SaveData> objects = out.list("objects");
        for (LevelChanges.ObjectChange c : changes.objects.values()) {
            SaveData d = new SaveData();
            d.set("id", c.genId);
            if (c.removed) {
                d.set("removed", true);
            }
            if (c.moved) {
                d.set("x", c.x).set("y", c.y);
            }
            if (c.added()) {
                d.set("type", c.addedType);
                if (c.addedLayer != null) {
                    d.set("layer", c.addedLayer);
                }
            }
            if (!c.properties.isEmpty()) {
                Text.writeProperties(c.properties, d.list("props"));
            }
            objects.add(d);
        }
        if (snapshot != null) {
            snapshot.write(out.child("snapshot"));
        }
    }

    private static LevelState read(SaveData in) {
        int v = in.getInt("v", -1);
        if (v != VERSION) {
            throw new IllegalArgumentException("level state: format version " + v + " (this game reads " + VERSION
                    + ")");
        }
        String source = in.getString("source", null);
        if (source == null || source.isEmpty()) {
            throw new IllegalArgumentException("level state: source missing");
        }
        GenParams params = new GenParams();
        params.depth = in.getInt("depth", 0);
        params.difficulty = in.getFloat("difficulty", 0f);
        if (in.has("params")) {
            SaveData values = in.child("params");
            for (String key : values.keys()) {
                params.values.put(key, values.getString(key, ""));
            }
        }
        LevelChanges changes = new LevelChanges();
        String tiles = in.getString("tiles", "");
        if (!tiles.isEmpty()) {
            for (String entry : splitUnescaped(tiles, ';')) {
                int colon = lastUnescaped(entry, ':');
                int eq = entry.lastIndexOf('=');
                int comma = entry.lastIndexOf(',');
                if (colon < 0 || comma < colon || eq < comma) {
                    throw new IllegalArgumentException("level state tiles: \"layer:x,y=gid\" expected (was " + entry
                            + ")");
                }
                changes.setTile(Text.unescape(entry.substring(0, colon)),
                        Text.parseInt(entry.substring(colon + 1, comma), "level state tiles"),
                        Text.parseInt(entry.substring(comma + 1, eq), "level state tiles"),
                        Text.parseInt(entry.substring(eq + 1), "level state tiles"));
            }
        }
        changes.nextAdded = Math.max(1, in.getInt("added", 1));
        if (in.has("objects")) {
            for (SaveData d : in.list("objects")) {
                String id = d.getString("id", null);
                if (id == null) {
                    throw new IllegalArgumentException("level state objects: id missing");
                }
                LevelChanges.ObjectChange c = new LevelChanges.ObjectChange(id);
                c.removed = d.getBool("removed", false);
                if (d.has("x")) {
                    c.moved = true;
                    c.x = d.getFloat("x", 0f);
                    c.y = d.getFloat("y", 0f);
                }
                c.addedType = d.getString("type", null);
                c.addedLayer = d.getString("layer", null);
                if (d.has("props")) {
                    Text.readProperties(d.list("props"), c.properties);
                }
                changes.objects.put(id, c);
            }
        }
        LevelState s = new LevelState(source, Hex.parse(in.getString("seed", null), "level state seed"),
                Hex.parse(in.getString("attempt", null), "level state attempt"),
                Hex.parse(in.getString("fingerprint", null), "level state fingerprint"), params, changes);
        if (in.has("snapshot")) {
            s.snapshot = LevelSnapshot.read(in.child("snapshot"));
        }
        return s;
    }

    private static List<String> splitUnescaped(String s, char sep) {
        List<String> out = new java.util.ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                cur.append(c).append(s.charAt(++i));
            } else if (c == sep) {
                out.add(cur.toString());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        out.add(cur.toString());
        return out;
    }

    private static int lastUnescaped(String s, char c) {
        int found = -1;
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == '\\') {
                i++;
            } else if (s.charAt(i) == c) {
                found = i;
            }
        }
        return found;
    }
}
