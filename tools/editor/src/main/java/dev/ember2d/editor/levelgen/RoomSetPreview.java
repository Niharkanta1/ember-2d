package dev.ember2d.editor.levelgen;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.assets.Assets;
import dev.ember2d.assets.AsyncLoad;
import dev.ember2d.editor.project.GameManifest;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.LevelGenerationException;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.ProcgenDataException;
import dev.ember2d.kit.procgen.ProcgenKit;
import dev.ember2d.kit.procgen.StepRegistry;
import dev.ember2d.kit.procgen.rooms.RoomGraph;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/**
 * The Room Set tab's preview (F-074): the set as it is in the tab (saved or not) stitched by kit-procgen's own steps
 * ({@code rooms_graph}, {@code rooms_grid} or {@code rooms_chain}) in a small pipeline (fill with wall, then stitch),
 * so the cells, rooms and checksum are the ones the game makes from the same pipeline, set and seed.
 */
public final class RoomSetPreview {

    /** The pipeline asset ID the preview runs as. */
    public static final String PIPELINE_ID = "editor/room_set_preview";

    public enum Stitcher {
        GRAPH("rooms_graph"), GRID("rooms_grid"), CHAIN("rooms_chain");

        public final String step;

        Stitcher(String step) {
            this.step = step;
        }
    }

    /**
     * What to stitch. {@code width} and {@code height} 0 pick a size from the rooms; {@code count} is the main path
     * length (graph, chain), {@code cols} x {@code rows} the slots (grid).
     */
    public record Settings(Stitcher stitcher, int count, int cols, int rows, int width, int height, long seed) {
        public Settings {
            Objects.requireNonNull(stitcher, "stitcher");
        }

        public static Settings defaults(Stitcher stitcher) {
            return new Settings(stitcher, stitcher == Stitcher.CHAIN ? 6 : 8, 4, 4, 0, 0, 1L);
        }

        public Settings withSeed(long s) {
            return new Settings(stitcher, count, cols, rows, width, height, s);
        }
    }

    /** A placed room: its map, lower-left cell (y up, as the grid) and size; {@code main} for the main path. */
    public record PlacedRoom(String map, int x, int y, int width, int height, boolean main) {
    }

    /**
     * A preview: the grid (cells row by row from the bottom, kinds 0 empty, 1 floor, 2 wall), the rooms, the start and
     * exit marks ({x, y} or null), the checksum and attempts; or the problem.
     */
    public record Result(int width, int height, int[] cells, List<PlacedRoom> rooms, int[] start, int[] exit,
                         long checksum, int attempts, String problem) {
        public boolean ok() {
            return problem == null;
        }

        static Result failed(String problem) {
            return new Result(0, 0, new int[0], List.of(), null, null, 0L, 0, problem);
        }
    }

    private RoomSetPreview() {
    }

    /** The pipeline the preview runs, as JSON text (the game makes the same level from this file). */
    public static String pipeline(String setId, Settings s, int width, int height) {
        StringBuilder step = new StringBuilder("{\"step\": \"").append(s.stitcher().step).append("\", \"rooms\": \"")
                .append(setId).append("\", \"floor\": \"floor\", \"wall\": \"wall\"");
        if (s.stitcher() == Stitcher.GRID) {
            step.append(", \"slots\": [").append(s.cols()).append(", ").append(s.rows()).append(']');
        } else {
            step.append(", \"count\": ").append(s.count());
        }
        step.append('}');
        return "{\"version\": 1, \"size\": [" + width + ", " + height + "], \"kinds\": [\"empty\", \"floor\", "
                + "\"wall\"],\n \"steps\": [{\"step\": \"fill\", \"kind\": \"wall\"}, " + step + "]}\n";
    }

    /**
     * Stitches the set.
     *
     * @param manifest the game's manifest (room map IDs to files)
     * @param setId the set's asset ID
     * @param setJson the set's text as it is in the tab
     * @param maps loads a room map by asset ID (the editor caches them), or throws
     */
    public static Result run(GameManifest manifest, String setId, String setJson, Settings s,
            Function<String, TiledMap> maps) {
        int[] size;
        try {
            size = size(manifest, setJson, s, maps);
        } catch (RuntimeException e) {
            return Result.failed(message(e));
        }
        String pipeline = pipeline(setId, s, size[0], size[1]);
        PreviewAssets assets = new PreviewAssets(manifest, setId, setJson, pipeline, maps);
        StepRegistry steps = new StepRegistry();
        ProcgenKit.register(steps);
        LevelGenerator generator = new LevelGenerator(assets, steps);
        GeneratedLevel level;
        try {
            level = generator.generate(PIPELINE_ID, s.seed(), null);
        } catch (LevelGenerationException e) {
            return Result.failed("No level after " + e.seeds().size() + " attempts: " + e.reason());
        } catch (ProcgenDataException e) {
            return Result.failed(String.join("; ", e.problems()));
        } catch (RuntimeException e) {
            return Result.failed(message(e));
        }
        int w = level.grid().width();
        int h = level.grid().height();
        int[] cells = level.grid().cells().clone();
        List<PlacedRoom> rooms = new ArrayList<>();
        RoomGraph graph = level.shared("rooms");
        if (graph != null) {
            for (RoomGraph.Node n : graph.nodes()) {
                rooms.add(new PlacedRoom(n.room.id(), n.x, n.y, n.room.width(), n.room.height(), n.main));
            }
        }
        return new Result(w, h, cells, List.copyOf(rooms), mark(level, "start"), mark(level, "exit"),
                level.checksum(), level.attempts(), null);
    }

    /**
     * The set's rooms that no level of {@code seeds} seeds (from {@code s.seed()}) uses, and the problems of the runs
     * that failed (each once).
     */
    public static List<String> problems(GameManifest manifest, String setId, String setJson, Settings s, int seeds,
            Function<String, TiledMap> maps, List<String> roomMaps) {
        Set<String> used = new LinkedHashSet<>();
        Set<String> failures = new LinkedHashSet<>();
        int ok = 0;
        for (int i = 0; i < seeds; i++) {
            Result r = run(manifest, setId, setJson, s.withSeed(s.seed() + i), maps);
            if (!r.ok()) {
                failures.add(r.problem());
                continue;
            }
            ok++;
            for (PlacedRoom p : r.rooms()) {
                used.add(p.map());
            }
        }
        List<String> out = new ArrayList<>();
        for (String f : failures) {
            out.add(f);
        }
        if (ok > 0) {
            for (String m : new LinkedHashSet<>(roomMaps)) {
                if (!used.contains(m)) {
                    out.add(m + " was never picked in " + ok + (ok == 1 ? " level" : " levels") + " (seeds "
                            + s.seed() + " to " + (s.seed() + seeds - 1) + ")");
                }
            }
        }
        return out;
    }

    private static int[] mark(GeneratedLevel level, String name) {
        var p = level.grid().mark(name);
        return p == null ? null : new int[] {p.x, p.y};
    }

    /** The level size: as set, or room sized (grid: the slots; graph: room for the path; chain: a row of rooms). */
    static int[] size(GameManifest manifest, String setJson, Settings s, Function<String, TiledMap> maps) {
        if (s.width() > 0 && s.height() > 0) {
            return new int[] {s.width(), s.height()};
        }
        JsonValue set = new JsonReader().parse(setJson);
        JsonValue rooms = set.get("rooms");
        int maxW = 1;
        int maxH = 1;
        int firstW = 0;
        int firstH = 0;
        if (rooms != null) {
            for (JsonValue e = rooms.child; e != null; e = e.next) {
                String id = e.getString("map", null);
                if (id == null || manifest.entry(id) == null) {
                    continue;
                }
                TiledMap m = maps.apply(id);
                int w = m.getProperties().get("width", 1, Integer.class);
                int h = m.getProperties().get("height", 1, Integer.class);
                if (firstW == 0) {
                    firstW = w;
                    firstH = h;
                }
                maxW = Math.max(maxW, w);
                maxH = Math.max(maxH, h);
            }
        }
        return switch (s.stitcher()) {
            case GRID -> new int[] {Math.max(1, s.cols() * Math.max(1, firstW)),
                Math.max(1, s.rows() * Math.max(1, firstH))};
            case CHAIN -> new int[] {s.count() * maxW + 2, maxH * 3};
            case GRAPH -> {
                int side = (int) Math.ceil(Math.sqrt(s.count() + 3.0)) * (Math.max(maxW, maxH) + 5) * 2;
                yield new int[] {side, side};
            }
        };
    }

    private static String message(Throwable e) {
        return e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage());
    }

    /** The game's assets as the preview needs them: the tab's set, the preview pipeline and the room maps. */
    private static final class PreviewAssets implements Assets {
        private final GameManifest manifest;
        private final Map<String, JsonValue> json = new LinkedHashMap<>();
        private final Function<String, TiledMap> maps;

        PreviewAssets(GameManifest manifest, String setId, String setJson, String pipeline,
                Function<String, TiledMap> maps) {
            this.manifest = manifest;
            this.maps = maps;
            json.put(setId, new JsonReader().parse(setJson));
            json.put(PIPELINE_ID, new JsonReader().parse(pipeline));
        }

        @Override
        public <T> T get(String id, Class<T> type) {
            JsonValue j = json.get(id);
            if (j != null) {
                return type.cast(j);
            }
            GameManifest.Entry e = manifest.entry(id);
            if (e == null) {
                throw new IllegalArgumentException("Unknown asset \"" + id + "\"");
            }
            if (type == TiledMap.class && "map".equals(e.type())) {
                return type.cast(maps.apply(id));
            }
            throw new IllegalArgumentException("The preview does not load " + e.type() + " \"" + id + "\"");
        }

        @Override
        public TextureRegion region(String id) {
            return null;
        }

        @Override
        public AsyncLoad loadGroup(String group) {
            return null;
        }

        @Override
        public void unloadGroup(String group) {
        }

        @Override
        public boolean isLoaded(String id) {
            return contains(id);
        }

        @Override
        public boolean contains(String id) {
            return json.containsKey(id) || manifest.entry(id) != null;
        }

        @Override
        public String path(String id) {
            GameManifest.Entry e = manifest.entry(id);
            return e != null ? e.path() : id;
        }
    }
}
