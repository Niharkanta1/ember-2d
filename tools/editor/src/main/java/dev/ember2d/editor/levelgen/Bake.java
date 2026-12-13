package dev.ember2d.editor.levelgen;

import com.badlogic.gdx.maps.tiled.TiledMap;
import dev.ember2d.editor.map.MapFiles;
import dev.ember2d.editor.project.GameManifest;
import dev.ember2d.kit.procgen.GenParams;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.build.MapBuilder;
import dev.ember2d.kit.procgen.rooms.Room;
import dev.ember2d.kit.procgen.state.LevelExport;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.LongFunction;
import java.util.regex.Pattern;

/**
 * Bake (F-076): writes a generated level into the game's assets as an ordinary Tiled map, through kit-procgen's
 * {@link LevelExport} (the project's own TSX tilesets, map properties naming the graph, seed, attempt seed, checksum
 * and parameters). A bake is planned first ({@link #planMap}): the text and whether an existing file would be replaced
 * with different content (edited since, or another level), which the editor asks about. {@link #write} checks the
 * text with the Map tab's round-trip gate before replacing anything.
 */
public final class Bake {

    /** File names a bake accepts (no folders, no extension). */
    static final Pattern NAME = Pattern.compile("[A-Za-z0-9_\\-]+");
    /** The most variants one Bake to Room writes. */
    public static final int MAX_VARIANTS = 64;

    /** What a bake would write. {@code replacesOther}: the file exists with other content. */
    public record Plan(Path file, String text, boolean exists, boolean replacesOther) {
    }

    private Bake() {
    }

    /** The default name: the graph's file name and the seed in hex, for example {@code dungeon_graph_2A}. */
    public static String defaultName(Path graphFile, long seed) {
        String name = graphFile.getFileName().toString();
        name = name.endsWith(".graph.json") ? name.substring(0, name.length() - ".graph.json".length())
                : name.replaceFirst("\\.json$", "");
        return name + "_" + Long.toHexString(seed).toUpperCase(Locale.ROOT);
    }

    /** Why a name cannot be used, or null. */
    public static String nameProblem(String name) {
        if (name == null || name.isBlank()) {
            return "Enter a file name.";
        }
        return NAME.matcher(name).matches() ? null : "Use letters, digits, _ and - only (no folders or extension).";
    }

    /**
     * Plans {@code maps/<name>.tmx}.
     *
     * @throws IOException when the tile source map cannot be read
     * @throws IllegalArgumentException for a bad name or an embedded tileset in the tile source map
     */
    public static Plan planMap(GameManifest manifest, GeneratedLevel level, GenParams params, String name)
            throws IOException {
        return plan(manifest, level, params, "maps", name);
    }

    /**
     * Plans {@code count} room maps (F-076, Bake to Room): seeds {@code firstSeed} to {@code firstSeed + count - 1}
     * as {@code rooms/<base>_<k>.tmx}, k from 1 ({@code rooms/<base>.tmx} for one), each with the graph's room header
     * as map properties. Every room is read with kit-procgen's {@link Room#fromMap} first.
     *
     * @param levels the level for a seed (the preview's generator)
     * @param tiles the tile source map by ID (its tilesets give the tiles' wall and floor properties)
     * @throws IllegalArgumentException for a bad name or count, or a room {@code Room.fromMap} finds problems in
     * @throws IOException when the tile source map cannot be read
     */
    public static List<Plan> planRooms(GameManifest manifest, LongFunction<GeneratedLevel> levels, GenParams params,
            Map<String, String> room, String base, long firstSeed, int count, Function<String, TiledMap> tiles)
            throws IOException {
        if (count < 1 || count > MAX_VARIANTS) {
            throw new IllegalArgumentException("Variants: 1 to " + MAX_VARIANTS);
        }
        List<Plan> plans = new ArrayList<>();
        for (int k = 0; k < count; k++) {
            long seed = firstSeed + k;
            GeneratedLevel level = levels.apply(seed);
            List<String> problems = roomProblems(level, tiles.apply(level.tilesId()));
            if (!problems.isEmpty()) {
                throw new IllegalArgumentException("seed " + seed + ": " + String.join("; ", problems));
            }
            plans.add(plan(manifest, level, params, "rooms", count == 1 ? base : base + "_" + (k + 1), room));
        }
        return plans;
    }

    /** What {@link Room#fromMap} reports for a generated level built as a map with the tile source's tilesets. */
    static List<String> roomProblems(GeneratedLevel level, TiledMap source) {
        TiledMap built = MapBuilder.build(level.grid().width(), level.grid().height(), level.tileSize(), level.layers(),
                level.objects(), source);   // shares the source's tilesets: not disposed
        List<String> problems = new ArrayList<>();
        Room.fromMap(built, "baked room", problems);
        return problems;
    }

    static Plan plan(GameManifest manifest, GeneratedLevel level, GenParams params, String folder, String name)
            throws IOException {
        return plan(manifest, level, params, folder, name, Map.of());
    }

    static Plan plan(GameManifest manifest, GeneratedLevel level, GenParams params, String folder, String name,
            Map<String, String> extra) throws IOException {
        String problem = nameProblem(name);
        if (problem != null) {
            throw new IllegalArgumentException(problem);
        }
        Path assets = manifest.assetsDir().toAbsolutePath().normalize();
        Path file = assets.resolve(folder).resolve(name + ".tmx");
        String text = LevelExport.tmx(level, tilesets(manifest, level, folder), params, extra);
        boolean exists = Files.isRegularFile(file);
        boolean other = exists && !Files.readString(file, StandardCharsets.UTF_8).equals(text);
        return new Plan(file, text, exists, other);
    }

    /** The tile source map's TSX tilesets, relative to {@code folder} (none when the level paints no tiles). */
    static List<LevelExport.Tileset> tilesets(GameManifest manifest, GeneratedLevel level, String folder)
            throws IOException {
        String tiles = level.tilesId();
        if (tiles == null) {
            return List.of();
        }
        GameManifest.Entry e = manifest.entry(tiles);
        if (e == null) {
            throw new IOException("the manifest has no tile source map \"" + tiles + "\"");
        }
        Path tmx = manifest.assetsDir().resolve(e.path());
        String parent = e.path().contains("/") ? e.path().substring(0, e.path().lastIndexOf('/')) : "";
        return LevelExport.tilesetsOf(Files.readString(tmx, StandardCharsets.UTF_8), parent, folder);
    }

    /**
     * The manifest IDs of baked files: their entry when the manifest has one, else the ID Update Manifest will give
     * them ({@code ManifestTool.idFor}, unique against the manifest and each other).
     */
    public static List<String> manifestIds(GameManifest manifest, List<Path> files) {
        Path assets = manifest.assetsDir().toAbsolutePath().normalize();
        java.util.Set<String> taken = new java.util.HashSet<>();
        Map<String, String> byPath = new java.util.HashMap<>();
        for (GameManifest.Entry e : manifest.entries()) {
            taken.add(e.id());
            byPath.put(e.path(), e.id());
        }
        List<String> ids = new ArrayList<>();
        for (Path f : files) {
            String rel = assets.relativize(f.toAbsolutePath().normalize()).toString().replace('\\', '/');
            String id = byPath.get(rel);
            if (id == null) {
                id = dev.ember2d.tools.assets.ManifestTool.idFor(assets, rel, taken);
                taken.add(id);
            }
            ids.add(id);
        }
        return ids;
    }

    /** Adds the IDs a room set does not list yet, at the end; returns how many were added (saving is the caller's). */
    public static int addToRoomSet(RoomSetDocument set, List<String> ids) {
        int added = 0;
        for (String id : ids) {
            if (!set.maps().contains(id)) {
                set.add(id);
                added++;
            }
        }
        return added;
    }

    /**
     * Writes a plan: the text is checked with the Map tab's round-trip gate first (in a temporary file beside the
     * target), then written atomically.
     *
     * @throws IOException when the gate refuses the text (its reasons) or the file cannot be written
     */
    public static void write(Plan plan) throws IOException {
        Path dir = plan.file().getParent();
        Files.createDirectories(dir);
        Path check = dir.resolve("." + plan.file().getFileName().toString().replaceFirst("\\.tmx$", "")
                + ".bake-check.tmx");
        List<String> reasons;
        try {
            Files.writeString(check, plan.text(), StandardCharsets.UTF_8);
            reasons = MapFiles.roundTripProblems(check);
        } finally {
            Files.deleteIfExists(check);
        }
        if (!reasons.isEmpty()) {
            throw new IOException("the map would not open safely in the Map tab: " + String.join("; ", reasons));
        }
        MapFiles.writeAll(Map.of(plan.file(), plan.text().getBytes(StandardCharsets.UTF_8)));
    }
}
