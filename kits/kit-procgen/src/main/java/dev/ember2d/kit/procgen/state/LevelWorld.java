package dev.ember2d.kit.procgen.state;

import dev.ember2d.core.PublicApi;
import dev.ember2d.save.SaveCodec;
import dev.ember2d.save.SaveData;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * A run through a world of generated rooms (F-080, ADR-030 7A): the world's source and seed, a derived seed per room
 * key ({@link #seed(String)}: depends only on the world seed and the key, so it stays the same when rooms are added),
 * a {@link LevelState} per room generated as its own level, and the game's progress data, all saved with one
 * {@link #CODEC}. kit-procgen does not know kit-common's {@code WorldProgress} or the game's flags: write them into
 * {@link #progress()} with their own codecs.
 */
@PublicApi
public final class LevelWorld {

    public static final int VERSION = 1;

    /** Format: {@code v}, {@code source}, {@code seed} (hex), {@code rooms} (key → level state), {@code progress}. */
    public static final SaveCodec<LevelWorld> CODEC = new SaveCodec<>() {
        @Override
        public void write(LevelWorld w, SaveData out) {
            out.set("v", VERSION);
            out.set("source", w.source);
            out.set("seed", Hex.of(w.seed));
            SaveData rooms = new SaveData();
            for (Map.Entry<String, LevelState> e : w.states.entrySet()) {
                rooms.put(e.getKey(), e.getValue(), LevelState.CODEC);
            }
            out.set("rooms", rooms);
            out.set("progress", w.progress.copy());
        }

        @Override
        public LevelWorld read(SaveData in) {
            int v = in.getInt("v", VERSION);
            if (v > VERSION) {
                throw new IllegalArgumentException("LevelWorld format " + v + " is newer than this game (" + VERSION
                        + ")");
            }
            LevelWorld w = new LevelWorld(in.getString("source", ""), Hex.parse(in.getString("seed", "0"), "seed"));
            if (in.has("rooms")) {
                SaveData rooms = in.child("rooms");
                for (String key : rooms.keys()) {
                    w.states.put(key, rooms.get(key, LevelState.CODEC, null));
                }
            }
            if (in.has("progress")) {
                w.progress = in.child("progress").copy();
            }
            return w;
        }
    };

    private final String source;
    private final long seed;
    private final Map<String, LevelState> states = new LinkedHashMap<>();
    private SaveData progress = new SaveData();

    /**
     * @param source what made the world (a generator or graph ID, for messages and checks)
     */
    public LevelWorld(String source, long seed) {
        this.source = Objects.requireNonNull(source, "source");
        this.seed = seed;
    }

    public String source() {
        return source;
    }

    public long seed() {
        return seed;
    }

    /** A room's own seed: the world seed mixed with the key's hash (SplitMix64), the same on every platform. */
    public long seed(String roomKey) {
        long h = 0xCBF29CE484222325L;
        for (int i = 0; i < roomKey.length(); i++) {
            h = (h ^ roomKey.charAt(i)) * 0x100000001B3L;
        }
        long z = seed + h + 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /** The state of a room generated as its own level, or null until it was visited. */
    public LevelState state(String roomKey) {
        return states.get(roomKey);
    }

    public void put(String roomKey, LevelState state) {
        states.put(Objects.requireNonNull(roomKey, "roomKey"), Objects.requireNonNull(state, "state"));
    }

    /** The room keys with a state, in the order they were first put. */
    public Set<String> rooms() {
        return Collections.unmodifiableSet(states.keySet());
    }

    /** The game's own data saved with the world (where the player is, flags, ...); live, write into it. */
    public SaveData progress() {
        return progress;
    }
}
