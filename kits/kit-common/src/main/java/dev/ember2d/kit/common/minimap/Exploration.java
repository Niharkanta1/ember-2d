package dev.ember2d.kit.common.minimap;

import com.badlogic.gdx.math.Rectangle;
import dev.ember2d.core.PublicApi;
import dev.ember2d.save.SaveCodec;
import dev.ember2d.save.SaveData;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * What the player has explored on a {@link MinimapData} (F-081), saved with {@link #codec(MinimapData)}.
 * <ul>
 *   <li>Room cells: {@link #visit} marks every cell of the room the position is in {@link State#VISITED}, and the
 *       rooms behind its open exits {@link State#SEEN} (shown dimmed).</li>
 *   <li>Tiles: {@link #visit} reveals the blocks within {@link #revealRadius()} world units of the position.</li>
 * </ul>
 * {@link #reveal(Rectangle)} shows an area without visiting it (a map item). Players can place up to
 * {@value #MAX_MARKERS} markers.
 */
@PublicApi
public final class Exploration {

    /** A cell's state. */
    public enum State { UNSEEN, SEEN, VISITED }

    /** A marker the player placed (world units). */
    public record Marker(float x, float y, String icon) {
    }

    public static final int MAX_MARKERS = 16;

    private final MinimapData data;
    private final byte[] states;
    private final List<Marker> markers = new ArrayList<>();
    private float revealRadius;
    private int changes;

    /** A fresh exploration; tile maps reveal 6 tiles around the player by default. */
    public Exploration(MinimapData data) {
        this.data = Objects.requireNonNull(data, "data");
        this.states = new byte[data.cellCount()];
        this.revealRadius = 6f * Math.max(data.cellWidth(), data.cellHeight());
    }

    /**
     * The save codec for explorations of this map (the map is needed to read one back). Format: {@code v} 1,
     * {@code kind}, {@code cols}, {@code rows}, {@code seen} and {@code visited} as run-length text ({@code "12*0,3*1"}:
     * counts of alternating 0 and 1 bits, starting with 0), {@code markers} (x, y, icon). Reading a save made for a map
     * of another kind or size throws {@link IllegalArgumentException} naming both.
     */
    public static SaveCodec<Exploration> codec(MinimapData data) {
        Objects.requireNonNull(data, "data");
        return new SaveCodec<>() {
            @Override
            public void write(Exploration e, SaveData out) {
                out.set("v", 1);
                out.set("kind", e.data.kind().name());
                out.set("cols", e.data.columns());
                out.set("rows", e.data.rows());
                out.set("seen", runs(e.states, State.SEEN));
                out.set("visited", runs(e.states, State.VISITED));
                List<SaveData> list = out.list("markers");
                list.clear();
                for (Marker m : e.markers) {
                    SaveData d = new SaveData();
                    d.set("x", m.x()).set("y", m.y()).set("icon", m.icon());
                    list.add(d);
                }
            }

            @Override
            public Exploration read(SaveData save) {
                Exploration e = new Exploration(data);
                int v = save.getInt("v", 1);
                if (v != 1) {
                    throw new IllegalArgumentException("Exploration format " + v + " is newer than this game (1)");
                }
                String kind = save.getString("kind", "");
                int cols = save.getInt("cols", -1);
                int rows = save.getInt("rows", -1);
                if (!kind.equals(data.kind().name()) || cols != data.columns() || rows != data.rows()) {
                    throw new IllegalArgumentException("The saved exploration is for a " + kind + " map of " + cols
                            + " x " + rows + ", this map is " + data.kind() + " " + data.columns() + " x "
                            + data.rows());
                }
                apply(save.getString("seen", ""), e.states, State.SEEN);
                apply(save.getString("visited", ""), e.states, State.VISITED);
                for (SaveData m : save.list("markers")) {
                    e.markers.add(new Marker(m.getFloat("x", 0f), m.getFloat("y", 0f),
                            m.getString("icon", "marker")));
                }
                return e;
            }
        };
    }

    /** The map this exploration belongs to. */
    public MinimapData data() {
        return data;
    }

    /** World units around the player revealed by {@link #visit} on tile maps. */
    public float revealRadius() {
        return revealRadius;
    }

    public Exploration revealRadius(float worldUnits) {
        this.revealRadius = Math.max(0f, worldUnits);
        return this;
    }

    /**
     * The player is at a world position: marks its room visited (room cells) or reveals around it (tiles). Allocates
     * nothing; cheap to call every frame.
     */
    public void visit(float worldX, float worldY) {
        if (data.kind() == MinimapData.Kind.TILES) {
            float r = revealRadius;
            int c0 = clampCol(worldX - r);
            int c1 = clampCol(worldX + r);
            int r0 = clampRow(worldY - r);
            int r1 = clampRow(worldY + r);
            float r2 = r * r;
            for (int y = r0; y <= r1; y++) {
                float cy = data.originY() + (y + 0.5f) * data.cellHeight() - worldY;
                for (int x = c0; x <= c1; x++) {
                    float cx = data.originX() + (x + 0.5f) * data.cellWidth() - worldX;
                    if (cx * cx + cy * cy <= r2) {
                        set(y * data.columns() + x, State.VISITED);
                    }
                }
            }
            return;
        }
        int cell = data.cellAt(worldX, worldY);
        if (cell < 0 || data.roomIndex(cell) < 0 || states[cell] == State.VISITED.ordinal()) {
            return;
        }
        int room = data.roomIndex(cell);
        int cols = data.columns();
        for (int i = 0; i < states.length; i++) {
            if (data.roomIndex(i) != room) {
                continue;
            }
            set(i, State.VISITED);
            int doors = data.doors(i);
            int x = i % cols;
            int y = i / cols;
            if ((doors & MinimapData.LEFT) != 0) {
                seeRoom(x - 1, y);
            }
            if ((doors & MinimapData.RIGHT) != 0) {
                seeRoom(x + 1, y);
            }
            if ((doors & MinimapData.UP) != 0) {
                seeRoom(x, y + 1);
            }
            if ((doors & MinimapData.DOWN) != 0) {
                seeRoom(x, y - 1);
            }
        }
    }

    /** Marks a room's cells seen (not visited) by room name; false if unknown. */
    public boolean seeRoom(String room) {
        int index = data.rooms().indexOf(room);
        if (index < 0) {
            return false;
        }
        for (int i = 0; i < states.length; i++) {
            if (data.roomIndex(i) == index) {
                see(i);
            }
        }
        return true;
    }

    private void seeRoom(int x, int y) {
        if (x < 0 || y < 0 || x >= data.columns() || y >= data.rows()) {
            return;
        }
        int room = data.roomIndex(y * data.columns() + x);
        if (room < 0) {
            return;
        }
        for (int i = 0; i < states.length; i++) {
            if (data.roomIndex(i) == room) {
                see(i);
            }
        }
    }

    /** Shows the cells overlapping a world area as seen (room cells) or revealed (tiles). */
    public void reveal(Rectangle worldArea) {
        int c0 = clampCol(worldArea.x);
        int c1 = clampCol(worldArea.x + worldArea.width);
        int r0 = clampRow(worldArea.y);
        int r1 = clampRow(worldArea.y + worldArea.height);
        for (int y = r0; y <= r1; y++) {
            for (int x = c0; x <= c1; x++) {
                int cell = y * data.columns() + x;
                if (data.kind() == MinimapData.Kind.TILES) {
                    set(cell, State.VISITED);
                } else {
                    see(cell);
                }
            }
        }
    }

    private void see(int cell) {
        if (states[cell] == State.UNSEEN.ordinal()) {
            set(cell, State.SEEN);
        }
    }

    private void set(int cell, State s) {
        if (states[cell] != s.ordinal()) {
            states[cell] = (byte) s.ordinal();
            changes++;
        }
    }

    private int clampCol(float worldX) {
        int c = (int) Math.floor((worldX - data.originX()) / data.cellWidth());
        return Math.max(0, Math.min(data.columns() - 1, c));
    }

    private int clampRow(float worldY) {
        int r = (int) Math.floor((worldY - data.originY()) / data.cellHeight());
        return Math.max(0, Math.min(data.rows() - 1, r));
    }

    public State state(int cell) {
        return switch (states[cell]) {
            case 1 -> State.SEEN;
            case 2 -> State.VISITED;
            default -> State.UNSEEN;
        };
    }

    /** Whether a cell is shown: seen or visited. */
    public boolean shown(int cell) {
        return states[cell] != 0;
    }

    /** How many cells are visited (revealed, on tile maps). */
    public int visitedCount() {
        int n = 0;
        for (byte b : states) {
            if (b == State.VISITED.ordinal()) {
                n++;
            }
        }
        return n;
    }

    /** Increases whenever a cell's state changes (redraw caches, "map updated" hints). */
    public int changes() {
        return changes;
    }

    public List<Marker> markers() {
        return Collections.unmodifiableList(markers);
    }

    /** Places a marker; false when {@value #MAX_MARKERS} are placed already. */
    public boolean addMarker(float worldX, float worldY, String icon) {
        if (markers.size() >= MAX_MARKERS) {
            return false;
        }
        markers.add(new Marker(worldX, worldY, icon == null ? "marker" : icon));
        changes++;
        return true;
    }

    /** Removes the marker nearest to a world position within {@code radius}; false if none. */
    public boolean removeMarker(float worldX, float worldY, float radius) {
        int best = -1;
        float bestD = radius * radius;
        for (int i = 0; i < markers.size(); i++) {
            Marker m = markers.get(i);
            float d = (m.x() - worldX) * (m.x() - worldX) + (m.y() - worldY) * (m.y() - worldY);
            if (d <= bestD) {
                bestD = d;
                best = i;
            }
        }
        if (best < 0) {
            return false;
        }
        markers.remove(best);
        changes++;
        return true;
    }

    /** Run-length text of the cells whose state is {@code s}. */
    static String runs(byte[] states, State s) {
        StringBuilder out = new StringBuilder();
        boolean bit = false;
        int count = 0;
        for (byte b : states) {
            boolean on = b == s.ordinal();
            if (on != bit) {
                out.append(count).append(bit ? "*1," : "*0,");
                bit = on;
                count = 0;
            }
            count++;
        }
        out.append(count).append(bit ? "*1" : "*0");
        return out.toString();
    }

    static void apply(String runs, byte[] states, State s) {
        if (runs == null || runs.isEmpty()) {
            return;
        }
        int i = 0;
        for (String part : runs.split(",")) {
            int star = part.indexOf('*');
            if (star < 0) {
                throw new IllegalArgumentException("Bad run \"" + part + "\" in an exploration save");
            }
            int count = Integer.parseInt(part.substring(0, star));
            boolean on = part.charAt(star + 1) == '1';
            if (i + count > states.length) {
                throw new IllegalArgumentException("The exploration save has more cells than the map ("
                        + states.length + ")");
            }
            if (on) {
                for (int k = i; k < i + count; k++) {
                    states[k] = (byte) s.ordinal();
                }
            }
            i += count;
        }
    }
}
