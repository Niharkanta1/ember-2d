package dev.ember2d.editor.autotile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * File helpers for bitmask tables (F-057): the game's {@code *.autotile.json} and TSX files, the tileset guessed for
 * a table, and writing a new table to {@code tiles/<id>.autotile.json}.
 */
public final class AutotileFiles {

    public static final String SUFFIX = ".autotile.json";
    private static final Pattern ID = Pattern.compile("[a-z0-9][a-z0-9_-]*");

    private AutotileFiles() {
    }

    /** Every bitmask table under the game's assets folder, sorted. */
    public static List<Path> tables(Path assetsDir) {
        return find(assetsDir, SUFFIX);
    }

    /** Every TSX tileset under the game's assets folder, sorted. */
    public static List<Path> tilesets(Path assetsDir) {
        return find(assetsDir, ".tsx");
    }

    private static List<Path> find(Path dir, String suffix) {
        if (dir == null || !Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> files = Files.walk(dir)) {
            return files.filter(Files::isRegularFile)
                    .filter(f -> f.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(suffix))
                    .map(p -> p.toAbsolutePath().normalize()).sorted().toList();
        } catch (IOException | RuntimeException e) {
            return List.of();
        }
    }

    /** The table's id: its file name without {@code .autotile.json}. */
    public static String id(Path table) {
        String name = table.getFileName().toString();
        return name.toLowerCase(Locale.ROOT).endsWith(SUFFIX) ? name.substring(0, name.length() - SUFFIX.length())
                : name;
    }

    /** A TSX of the same name as the table ({@code cave.tsx} for {@code cave.autotile.json}), or null. */
    public static Path guessTileset(Path table, List<Path> tilesets) {
        String id = id(table);
        for (Path t : tilesets) {
            String n = t.getFileName().toString();
            if (n.substring(0, n.length() - 4).equals(id)) {
                return t;
            }
        }
        return null;
    }

    /**
     * Says when a table's tile ids do not fit the chosen tileset (usually the wrong TSX was picked): its highest id
     * against the tileset's tile count, and the TSX named like the table when that is a different file. Null when the
     * ids fit, or when the table or the tile count is empty.
     */
    public static String tilesetMismatch(java.util.Collection<Integer> tiles, int tileCount, Path chosen,
            Path suggestion) {
        if (tiles.isEmpty() || tileCount <= 0 || chosen == null) {
            return null;
        }
        int max = java.util.Collections.max(tiles);
        if (max < tileCount) {
            return null;
        }
        String out = "This table uses tiles up to " + max + ", but " + chosen.getFileName() + " has " + tileCount
                + " tiles: is it the right tileset?";
        if (suggestion != null
                && !suggestion.toAbsolutePath().normalize().equals(chosen.toAbsolutePath().normalize())) {
            out += " The table's name matches " + suggestion.getFileName() + ".";
        }
        return out;
    }

    /** {@code assets/tiles/<id>.autotile.json}. */
    public static Path fileFor(Path assetsDir, String id) {
        return assetsDir.resolve("tiles").resolve(id + SUFFIX).toAbsolutePath().normalize();
    }

    /** What is wrong with a new table's id, terrain and layout (empty when it can be created). */
    public static List<String> problems(Path assetsDir, String id, String layout, String terrain) {
        List<String> out = new ArrayList<>();
        if (!ID.matcher(id).matches()) {
            out.add("The id is lower case letters, digits, '-' and '_'");
        } else if (Files.exists(fileFor(assetsDir, id))) {
            out.add("tiles/" + id + SUFFIX + " already exists");
        }
        if (Masks.of(layout).length == 0) {
            out.add("The layout is wang16 or blob47");
        }
        if (terrain == null || terrain.isBlank()) {
            out.add("Name the terrain the table paints");
        }
        return out;
    }

    /** Writes a new, empty table and returns its file. */
    public static Path create(Path assetsDir, String id, String layout, String terrain) throws IOException {
        List<String> problems = problems(assetsDir, id, layout, terrain);
        if (!problems.isEmpty()) {
            throw new IOException(String.join("; ", problems));
        }
        Path file = fileFor(assetsDir, id);
        AutotileTableDocument.create(layout, terrain.strip(), file.getFileName().toString()).save(file);
        return file;
    }

    /** {@code file} relative to {@code dir}, with forward slashes. */
    public static String relative(Path dir, Path file) {
        return dir.toAbsolutePath().normalize().relativize(file.toAbsolutePath().normalize()).toString()
                .replace('\\', '/');
    }
}
