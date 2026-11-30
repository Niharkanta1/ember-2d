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
 */
@PublicApi
public final class RoomSet {

    private final String id;
    private final List<Room> rooms;

    RoomSet(String id, List<Room> rooms) {
        this.id = id;
        this.rooms = rooms;
    }

    public String id() {
        return id;
    }

    public List<Room> rooms() {
        return rooms;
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
        JsonValue list = json == null ? null : json.get("rooms");
        if (list == null || !list.isArray() || list.size == 0) {
            problems.add("rooms: a non-empty list of {\"map\": room map asset ID, ...}");
        } else {
            int i = 0;
            for (JsonValue e = list.child; e != null; e = e.next, i++) {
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
        return new RoomSet(setId, rooms);
    }

    /** A set from rooms already read (tests, rooms made in code). */
    public static RoomSet of(String id, List<Room> rooms) {
        return new RoomSet(id, rooms);
    }
}
