package dev.ember2d.kit.common.world;

import dev.ember2d.core.PublicApi;
import dev.ember2d.save.SaveCodec;
import dev.ember2d.save.SaveData;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Where the player is in a map world and which rooms they have seen (F-079), saved with {@link #CODEC}. A
 * {@link RoomRunner} marks rooms visited on entry and keeps the current room and position up to date.
 */
@PublicApi
public final class WorldProgress {

    /** Format: {@code v} 1, {@code visited} (names joined by new lines, in order of first visit), {@code room}, x, y. */
    public static final SaveCodec<WorldProgress> CODEC = new SaveCodec<>() {
        @Override
        public void write(WorldProgress p, SaveData out) {
            out.set("v", 1);
            out.set("visited", String.join("\n", p.visited));
            if (p.room != null) {
                out.set("room", p.room);
            }
            out.set("x", p.x);
            out.set("y", p.y);
        }

        @Override
        public WorldProgress read(SaveData in) {
            int v = in.getInt("v", 1);
            if (v != 1) {
                throw new IllegalArgumentException("WorldProgress format " + v + " is newer than this game (1)");
            }
            WorldProgress p = new WorldProgress();
            String visited = in.getString("visited", "");
            if (!visited.isEmpty()) {
                for (String name : visited.split("\n")) {
                    p.visit(name);
                }
            }
            p.set(in.getString("room", null), in.getFloat("x", 0f), in.getFloat("y", 0f));
            return p;
        }
    };

    private final List<String> visited = new ArrayList<>();
    private final Set<String> seen = new HashSet<>();
    private String room;
    private float x;
    private float y;

    /** Rooms in the order they were first visited. */
    public List<String> visited() {
        return Collections.unmodifiableList(visited);
    }

    public boolean visited(String roomName) {
        return seen.contains(roomName);
    }

    /** Marks a room visited; returns true the first time. */
    public boolean visit(String roomName) {
        if (roomName == null || roomName.isEmpty() || !seen.add(roomName)) {
            return false;
        }
        visited.add(roomName);
        return true;
    }

    /** The current room, or null before any room was entered. */
    public String room() {
        return room;
    }

    /** The player's position in the current room's local coordinates. */
    public float x() {
        return x;
    }

    public float y() {
        return y;
    }

    public void set(String roomName, float localX, float localY) {
        this.room = roomName;
        this.x = localX;
        this.y = localY;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof WorldProgress p && visited.equals(p.visited) && java.util.Objects.equals(room, p.room)
                && Float.compare(x, p.x) == 0 && Float.compare(y, p.y) == 0;
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(visited, room, x, y);
    }

    @Override
    public String toString() {
        return "WorldProgress[" + room + " (" + x + ", " + y + "), visited " + visited + "]";
    }
}
