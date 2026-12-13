package dev.ember2d.kit.procgen.rooms;

import com.badlogic.gdx.math.GridPoint2;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.kit.procgen.GenContext;
import dev.ember2d.kit.procgen.Step;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import dev.ember2d.kit.procgen.grid.CellKinds;
import dev.ember2d.kit.procgen.grid.IntGrid;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The {@code connectors} step (F-076): makes a generated level a room for room sets. It finds the openings on the
 * grid's edges, runs of {@code floor} cells on the outermost row or column, and adds one connector object per
 * opening on the layer {@code connectors}. Each connector is a rectangle along its edge with the property
 * {@code side} ({@code left}, {@code right}, {@code up}, {@code down}), as {@link Room#fromMap} reads them.
 * <pre>{"type": "connectors", "floor": "floor", "width": [2, 4], "sides": ["left", "right"]}</pre>
 * An opening shorter than {@code width}'s minimum is left out; a longer one is cut to the maximum, centred. Marks
 * named {@code door_<side>} (or {@code door_<side>_<anything>}) place that side's connectors instead: one per mark,
 * the minimum width long from the mark, on the edge. Fails when no side has a connector.
 */
public final class ConnectorsStep implements Step {

    /** The object layer and type the step writes. */
    public static final String LAYER = "connectors";
    public static final String TYPE = "connector";
    static final List<String> SIDES = List.of("left", "right", "up", "down");

    @Override
    public void run(GenContext c) {
        JsonValue p = c.params();
        IntGrid g = c.grid();
        int floor = c.kind("floor", "floor");
        int[] width = width(p.get("width"));
        List<String> sides = sides(p.get("sides"));
        int made = 0;
        for (String side : sides) {
            List<GridPoint2> doors = doors(g, side);
            if (!doors.isEmpty()) {
                for (GridPoint2 d : doors) {
                    made += add(c, g, side, along(side, d), width[0]);
                }
                continue;
            }
            int length = horizontal(side) ? g.width() : g.height();
            int start = -1;
            for (int i = 0; i <= length; i++) {
                boolean open = i < length && cell(g, side, i) == floor;
                if (open && start < 0) {
                    start = i;
                } else if (!open && start >= 0) {
                    int run = i - start;
                    if (run >= width[0]) {
                        int w = Math.min(run, width[1]);
                        made += add(c, g, side, start + (run - w) / 2, w);
                    }
                    start = -1;
                }
            }
        }
        if (made == 0) {
            throw c.fail("no opening on the edges " + sides + " (floor cells on the outermost row or column, or "
                    + "door_<side> marks)");
        }
    }

    private static boolean horizontal(String side) {
        return side.equals("up") || side.equals("down");
    }

    /** The kind of the i-th edge cell of a side (left and right count upwards, up and down rightwards). */
    private static int cell(IntGrid g, String side, int i) {
        return switch (side) {
            case "left" -> g.get(0, i);
            case "right" -> g.get(g.width() - 1, i);
            case "down" -> g.get(i, 0);
            default -> g.get(i, g.height() - 1);
        };
    }

    private static int along(String side, GridPoint2 p) {
        return horizontal(side) ? p.x : p.y;
    }

    /** Adds a connector {@code w} cells long from edge position {@code at} (clipped to the edge); returns 1. */
    private static int add(GenContext c, IntGrid g, String side, int at, int w) {
        int length = horizontal(side) ? g.width() : g.height();
        int start = Math.max(0, Math.min(at, length - w));
        int len = Math.min(w, length - start);
        float x = switch (side) {
            case "left" -> 0;
            case "right" -> g.width() - 1;
            default -> start;
        };
        float y = switch (side) {
            case "down" -> 0;
            case "up" -> g.height() - 1;
            default -> start;
        };
        PlacedObjects.PlacedObject o = c.objects().add(TYPE, x, y);
        o.layer = LAYER;
        o.width = horizontal(side) ? len : 1;
        o.height = horizontal(side) ? 1 : len;
        o.properties.put("side", side);
        return 1;
    }

    private static List<GridPoint2> doors(IntGrid g, String side) {
        List<String> names = new ArrayList<>();
        for (String m : g.markNames()) {
            if (m.equals("door_" + side) || m.startsWith("door_" + side + "_")) {
                names.add(m);
            }
        }
        names.sort(null);   // a stable order, whatever the mark map's order
        List<GridPoint2> out = new ArrayList<>();
        for (String m : names) {
            out.add(g.mark(m));
        }
        return out;
    }

    static int[] width(JsonValue v) {
        if (v == null) {
            return new int[] {1, Integer.MAX_VALUE};
        }
        if (v.isArray()) {
            int min = Math.max(1, v.getInt(0));
            int max = v.size > 1 ? v.getInt(1) : Integer.MAX_VALUE;
            return new int[] {min, Math.max(min, max)};
        }
        int w = Math.max(1, v.asInt());
        return new int[] {w, w};
    }

    static List<String> sides(JsonValue v) {
        if (v == null) {
            return SIDES;
        }
        List<String> out = new ArrayList<>();
        for (JsonValue s = v.isArray() ? v.child : v; s != null; s = v.isArray() ? s.next : null) {
            out.add(s.asString().trim().toLowerCase(Locale.ROOT));
        }
        return out;
    }

    @Override
    public void validate(JsonValue params, CellKinds kinds, List<String> problems) {
        String floor = params.getString("floor", "floor");
        if (!kinds.has(floor)) {
            problems.add("floor: unknown kind \"" + floor + "\"");
        }
        JsonValue sides = params.get("sides");
        if (sides != null) {
            for (String s : sides(sides)) {
                if (!SIDES.contains(s)) {
                    problems.add("sides: \"" + s + "\" is not left, right, up or down");
                }
            }
        }
        JsonValue w = params.get("width");
        if (w != null && !(w.isNumber() || w.isArray() && w.size >= 1 && w.size <= 2)) {
            problems.add("width: a number or [min, max]");
        }
    }
}
