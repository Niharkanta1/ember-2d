package dev.ember2d.editor.levelgen;

import dev.ember2d.kit.procgen.ProcgenDataException;
import dev.ember2d.kit.procgen.grid.CellKinds;
import dev.ember2d.kit.procgen.grid.IntGrid;
import dev.ember2d.kit.procgen.world.AbilityProfiles;
import dev.ember2d.kit.procgen.world.ProgressionCheck;
import dev.ember2d.kit.procgen.world.RoomGrids;
import dev.ember2d.kit.procgen.world.RoomObject;
import dev.ember2d.tilemap.MapWorld;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.WorldRoom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The World tab's checks (F-082): kit-procgen's {@link ProgressionCheck} on the rooms' maps (grids and objects read
 * the way {@link RoomGrids#fromMaps} reads them) with the game's ability profiles, from a start room; its problems
 * and the world's load problems, each with the room (and object) it is about for a click-through.
 */
final class WorldChecks {

    /** The object names the check starts at in the start room, in order of preference. */
    static final List<String> START_OBJECTS = List.of("start", "spawn", "player", MapWorld.ARRIVE);

    private static final Pattern QUOTED = Pattern.compile("\"([^\"]+)\"");

    /** A problem; {@code room} and {@code object} (an object's label, as the message has it) may be null. */
    record Problem(String text, String room, String object) {
    }

    /**
     * What the checks found.
     *
     * @param failure why the check could not run (bad gating names, no profiles), or null
     */
    record Result(List<Problem> problems, Set<String> unreachable, List<String> order, boolean finishable,
            String failure) {
    }

    private WorldChecks() {
    }

    /**
     * The grids and objects of every room, read now (on the caller's thread, which loads the maps); a room without a
     * map is a solid block of its size in 16-pixel cells, so the check reports it unreachable.
     */
    static RoomGrids snapshot(MapWorld world, Function<WorldRoom, TileMap> maps) {
        Map<String, IntGrid> grids = new HashMap<>();
        Map<String, List<RoomObject>> objects = new HashMap<>();
        for (WorldRoom r : world.rooms()) {
            TileMap map = maps.apply(r);
            if (map != null) {
                grids.put(r.name(), RoomGrids.gridOf(map));
                objects.put(r.name(), List.copyOf(RoomGrids.objectsOf(map)));
            } else {
                IntGrid g = new IntGrid(Math.max(1, r.pixelWidth() / 16), Math.max(1, r.pixelHeight() / 16));
                for (int y = 0; y < g.height(); y++) {
                    for (int x = 0; x < g.width(); x++) {
                        g.set(x, y, 1);
                    }
                }
                grids.put(r.name(), g);
                objects.put(r.name(), List.of());
            }
        }
        return new RoomGrids() {
            @Override
            public IntGrid grid(WorldRoom room) {
                return grids.get(room.name());
            }

            @Override
            public CellKinds kinds(WorldRoom room) {
                return MAP_KINDS;
            }

            @Override
            public List<RoomObject> objects(WorldRoom room) {
                return objects.get(room.name());
            }
        };
    }

    /**
     * Where the check starts in a room (cells, y up): the middle of the first object named {@code start},
     * {@code spawn}, {@code player} or {@code arrive}; else the open cell above a solid one nearest the room's
     * middle; else the middle.
     */
    static float[] startCell(IntGrid grid, List<RoomObject> objects) {
        for (String want : START_OBJECTS) {
            for (RoomObject o : objects) {
                if (want.equals(o.name())) {
                    return new float[] {o.x() + o.width() / 2f, o.y() + o.height() / 2f};
                }
            }
        }
        int w = grid.width();
        int h = grid.height();
        float best = Float.MAX_VALUE;
        float[] out = {w / 2f, h / 2f};
        for (int y = 1; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (grid.get(x, y) != 1 && grid.get(x, y - 1) == 1) {
                    float d = (x + 0.5f - w / 2f) * (x + 0.5f - w / 2f) + (y + 0.5f - h / 2f) * (y + 0.5f - h / 2f);
                    if (d < best) {
                        best = d;
                        out = new float[] {x + 0.5f, y + 0.5f};
                    }
                }
            }
        }
        return out;
    }

    /** Runs the progression check from {@code startRoom} (null: the first room) and adds the load problems. */
    static Result run(MapWorld world, RoomGrids grids, AbilityProfiles profiles, String startRoom,
            List<String> loadProblems) {
        List<Problem> problems = new ArrayList<>();
        for (String p : loadProblems) {
            problems.add(problem(world, grids, p));
        }
        if (world == null) {
            return new Result(problems, Set.of(), List.of(), false, "no rooms");
        }
        WorldRoom start = startRoom == null ? null : world.room(startRoom);
        if (start == null) {
            start = world.rooms().get(0);
        }
        if (profiles == null) {
            return new Result(problems, Set.of(), List.of(), false, "no ability profiles");
        }
        float[] at = startCell(grids.grid(start), grids.objects(start));
        ProgressionCheck.Result r;
        try {
            r = ProgressionCheck.run(world, grids, profiles, start.name(), at[0], at[1]);
        } catch (ProcgenDataException | IllegalStateException e) {
            problems.add(new Problem("progression check: " + e.getMessage(), null, null));
            return new Result(problems, Set.of(), List.of(), false, e.getMessage());
        }
        for (String p : r.problems()) {
            problems.add(problem(world, grids, p));
        }
        return new Result(problems, new LinkedHashSet<>(r.unreachableRooms()), r.order(), r.finishable(), null);
    }

    /** A message with the first room it names and an object label of that room it contains. */
    static Problem problem(MapWorld world, RoomGrids grids, String text) {
        String room = null;
        if (world != null) {
            Matcher m = QUOTED.matcher(text);
            while (m.find()) {
                if (world.room(m.group(1)) != null) {
                    room = m.group(1);
                    break;
                }
            }
        }
        String object = null;
        if (room != null && grids != null) {
            List<RoomObject> objects = grids.objects(world.room(room));
            for (RoomObject o : objects == null ? List.<RoomObject>of() : objects) {
                String label = o.label();
                if (o.name() != null && !o.name().isBlank() && text.contains(label)
                        || (o.name() == null || o.name().isBlank()) && text.contains(" " + label)) {
                    object = label;
                    break;
                }
            }
        }
        return new Problem(text, room, object);
    }

    /** The rooms entered up to step {@code step} of the discovery order ({@code room <name>} entries). */
    static Set<String> entered(List<String> order, int step) {
        Set<String> out = new LinkedHashSet<>();
        for (int i = 0; i < Math.min(step, order.size()); i++) {
            if (order.get(i).startsWith("room ")) {
                out.add(order.get(i).substring("room ".length()));
            }
        }
        return out;
    }
}
