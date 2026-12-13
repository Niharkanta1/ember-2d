package dev.ember2d.kit.procgen.rooms;

import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.assets.Assets;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.ProcgenDataException;
import java.util.ArrayList;
import java.util.List;

/**
 * A set of rooms (F-040), from JSON ({@code rooms/<set>.rooms.json}):
 * <pre>{"version": 1, "rooms": [{"map": "room.start", "tags": ["start"], "max": 1},
 *                              {"map": "room.hall", "weight": 3}, {"map": "room.vault", "tags": ["treasure"]}]}</pre>
 * Each entry names a room map asset; {@code tags}, {@code weight}, {@code min}, {@code max} and {@code difficulty}
 * override the map's own properties.
 *
 * <p>F-077: an entry {@code {"graph": "levelgen/cave_room", "count": 2, "tags": ["cave"], "weight": 2}} adds rooms
 * generated at run time by a room graph (a graph that ends with the {@code connectors} step): the stitcher runs the
 * graph {@code count} times per level, with seeds derived from the level's, and the rooms get the IDs
 * {@code gen:<graph>/<k>}. The entry's fields override the graph's {@code room} header.
 */
@PublicApi
public final class RoomSet {

    /** An entry of rooms generated at run time (F-077); null fields keep the graph's room header. */
    public record Generated(String graph, int count, List<String> tags, Float weight, Integer min, Integer max,
            Float difficulty) {

        /** Applies the entry's overrides to a generated room. */
        void apply(Room room) {
            if (tags != null) {
                room.tags.clear();
                room.tags.addAll(tags);
            }
            if (weight != null) {
                room.weight = weight;
            }
            if (min != null) {
                room.min = min;
            }
            if (max != null) {
                room.max = max;
            }
            if (difficulty != null) {
                room.difficulty = difficulty;
            }
        }
    }

    private final String id;
    private final List<Room> rooms;
    private final List<Generated> generated;

    RoomSet(String id, List<Room> rooms) {
        this(id, rooms, List.of());
    }

    RoomSet(String id, List<Room> rooms, List<Generated> generated) {
        this.id = id;
        this.rooms = rooms;
        this.generated = generated;
    }

    public String id() {
        return id;
    }

    /** The rooms read from maps (generated rooms are made by the stitcher for each level). */
    public List<Room> rooms() {
        return rooms;
    }

    /** The entries of rooms generated at run time (F-077). */
    public List<Generated> generated() {
        return generated;
    }

    /**
     * Reads a set and its room maps (loaded map assets).
     *
     * @throws ProcgenDataException listing every problem with the set's file
     */
    public static RoomSet load(Assets assets, String setId) {
        String file = assets.path(setId);
        if (!assets.contains(setId)) {
            throw new ProcgenDataException(file, List.of("the manifest has no JSON asset \"" + setId + "\""));
        }
        JsonValue json = assets.get(setId, JsonValue.class);
        List<String> problems = new ArrayList<>();
        List<Room> rooms = new ArrayList<>();
        List<Generated> generated = new ArrayList<>();
        JsonValue list = json == null ? null : json.get("rooms");
        if (list == null || !list.isArray() || list.size == 0) {
            problems.add("rooms: a non-empty list of {\"map\": room map asset ID, ...} or {\"graph\": room graph ID, "
                    + "\"count\": n}");
        } else {
            int i = 0;
            for (JsonValue e = list.child; e != null; e = e.next, i++) {
                if (e.has("graph")) {
                    String graph = e.getString("graph", null);
                    if (graph == null || !assets.contains(graph)) {
                        problems.add("rooms[" + i + "].graph: " + (graph == null ? "a room graph asset ID"
                                : "no graph asset \"" + graph + "\""));
                        continue;
                    }
                    int count = e.getInt("count", 1);
                    if (count < 1 || count > 64) {
                        problems.add("rooms[" + i + "].count: 1 to 64 rooms per level");
                        continue;
                    }
                    generated.add(new Generated(graph, count,
                            e.has("tags") ? List.of(e.get("tags").asStringArray()) : null,
                            e.has("weight") ? e.getFloat("weight") : null, e.has("min") ? e.getInt("min") : null,
                            e.has("max") ? e.getInt("max") : null,
                            e.has("difficulty") ? e.getFloat("difficulty") : null));
                    continue;
                }
                String map = e.getString("map", null);
                if (map == null || !assets.contains(map)) {
                    problems.add("rooms[" + i + "].map: " + (map == null ? "required" : "no map asset \"" + map
                            + "\""));
                    continue;
                }
                List<String> found = new ArrayList<>();
                Room room = Room.fromMap(assets.get(map, TiledMap.class), map, found);
                for (String p : found) {
                    problems.add("rooms[" + i + "]: " + p);
                }
                if (e.has("tags")) {
                    room.tags.clear();
                    for (String t : e.get("tags").asStringArray()) {
                        room.tags.add(t);
                    }
                }
                room.weight = e.getFloat("weight", room.weight);
                room.min = e.getInt("min", room.min);
                room.max = e.getInt("max", room.max);
                room.difficulty = e.getFloat("difficulty", room.difficulty);
                rooms.add(room);
            }
        }
        if (!problems.isEmpty()) {
            throw new ProcgenDataException(file, problems);
        }
        return new RoomSet(setId, rooms, generated);
    }

    /** A set from rooms already read (tests, rooms made in code). */
    public static RoomSet of(String id, List<Room> rooms) {
        return new RoomSet(id, rooms);
    }

    /** A set of rooms and generated-room entries (F-077). */
    public static RoomSet of(String id, List<Room> rooms, List<Generated> generated) {
        return new RoomSet(id, rooms, List.copyOf(generated));
    }
}
