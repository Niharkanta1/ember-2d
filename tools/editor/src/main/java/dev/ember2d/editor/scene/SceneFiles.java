package dev.ember2d.editor.scene;

import dev.ember2d.editor.project.GeneratedGameProjectManager.RecycleBin;
import java.io.IOException;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * A game's scene files (F-070): every {@code scenes/**}{@code /*.scene.json} under its assets, with the manifest ID
 * the manifest tool gives it ({@code scenes/levels/forest.scene.json} → {@code scene.levels.forest}). Names for new
 * files are lower-case words with {@code -} and {@code _}, optionally in folders ({@code levels/forest}).
 */
public final class SceneFiles {

    /** The folder under the assets that holds scene files. */
    public static final String FOLDER = "scenes";
    /** A scene file's suffix. */
    public static final String SUFFIX = ".scene.json";
    /** The ID a game starts with by convention. */
    public static final String MAIN = "scene.main";

    private static final Pattern PART = Pattern.compile("[a-z0-9][a-z0-9_-]*");
    private static final int MAX_FILES = 2000;

    /** One scene file: its manifest ID, its file and whether the manifest lists it yet. */
    public record Entry(String id, Path file, boolean inManifest) {
    }

    /** A line of game code that names a scene ID as a string. */
    public record CodeReference(Path file, int line, String text) {
    }

    private SceneFiles() {
    }

    /**
     * Every scene file under {@code assetsDir/scenes}, {@code scene.main} first, then by ID. Empty when the folder
     * does not exist.
     */
    public static List<Entry> list(Path assetsDir, Set<String> manifestIds) throws IOException {
        Path folder = assetsDir.resolve(FOLDER);
        List<Entry> out = new ArrayList<>();
        if (!Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS)) {
            return out;
        }
        try (Stream<Path> files = Files.walk(folder)) {
            files.filter(f -> f.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(SUFFIX))
                    .filter(f -> Files.isRegularFile(f, LinkOption.NOFOLLOW_LINKS))
                    .limit(MAX_FILES)
                    .forEach(f -> {
                        String id = idOf(assetsDir, f);
                        out.add(new Entry(id, f.toAbsolutePath().normalize(),
                                manifestIds != null && manifestIds.contains(id)));
                    });
        }
        out.sort(Comparator.comparing((Entry e) -> !e.id().equals(MAIN)).thenComparing(Entry::id)
                .thenComparing(e -> e.file().toString()));
        return out;
    }

    /**
     * The scene file a game opens at (F-070): the one with {@code lastId}, else {@code scene.main}, else the first
     * file, else {@code fallback} (a new, unsaved main scene).
     */
    public static Path startFile(List<Entry> entries, String lastId, Path fallback) {
        for (String id : new String[] {lastId, MAIN}) {
            for (Entry e : entries) {
                if (e.id().equals(id)) {
                    return e.file();
                }
            }
        }
        return entries.isEmpty() ? fallback : entries.get(0).file();
    }

    /** The manifest ID of a scene file, as the manifest tool gives it. */
    public static String idOf(Path assetsDir, Path file) {
        String rel = assetsDir.toAbsolutePath().normalize().resolve(FOLDER)
                .relativize(file.toAbsolutePath().normalize()).toString().replace('\\', '/');
        return "scene." + rel.substring(0, rel.length() - SUFFIX.length()).replace('/', '.');
    }

    /** The name of a scene file for the dialogs: its path under {@code scenes/} without the suffix. */
    public static String nameOf(Path assetsDir, Path file) {
        String rel = assetsDir.toAbsolutePath().normalize().resolve(FOLDER)
                .relativize(file.toAbsolutePath().normalize()).toString().replace('\\', '/');
        return rel.substring(0, rel.length() - SUFFIX.length());
    }

    /** The file of a scene name: {@code levels/forest} → {@code <assets>/scenes/levels/forest.scene.json}. */
    public static Path fileFor(Path assetsDir, String name) {
        return assetsDir.resolve(FOLDER).resolve(name + SUFFIX).toAbsolutePath().normalize();
    }

    /** The manifest ID of a scene name: {@code levels/forest} → {@code scene.levels.forest}. */
    public static String idFor(String name) {
        return "scene." + name.replace('/', '.');
    }

    /** Why a name cannot be used for a new scene file, or null when it can. */
    public static String nameProblem(String name) {
        if (name == null || name.isBlank()) {
            return "Enter a name.";
        }
        if (name.startsWith("/") || name.endsWith("/")) {
            return "A name cannot start or end with /.";
        }
        for (String part : name.split("/", -1)) {
            if (!PART.matcher(part).matches()) {
                return "Use lower-case letters, digits, - and _ (folders with /), for example levels/forest.";
            }
        }
        if (name.length() > 120) {
            return "The name is too long.";
        }
        return null;
    }

    /** Why a name cannot be used in this game: invalid, or its file or ID already exists; null when free. */
    public static String nameProblem(Path assetsDir, String name, List<Entry> existing) {
        String problem = nameProblem(name);
        if (problem != null) {
            return problem;
        }
        Path file = fileFor(assetsDir, name);
        if (Files.exists(file)) {
            return "scenes/" + name + SUFFIX + " already exists.";
        }
        String id = idFor(name);
        for (Entry e : existing) {
            if (e.id().equals(id)) {
                return "Another scene file already has the ID " + id + ": "
                        + assetsDir.relativize(e.file()).toString().replace('\\', '/');
            }
        }
        return null;
    }

    /** Scene files whose names give the same ID (for example {@code a/b.scene.json} and {@code a.b.scene.json}). */
    public static Map<String, List<Path>> clashes(List<Entry> entries) {
        Map<String, List<Path>> byId = new LinkedHashMap<>();
        for (Entry e : entries) {
            byId.computeIfAbsent(e.id(), k -> new ArrayList<>()).add(e.file());
        }
        byId.values().removeIf(files -> files.size() < 2);
        return byId;
    }

    /** Moves a scene file to a new name (folders are created); fails when the target exists. */
    public static Path rename(Path assetsDir, Path file, String newName) throws IOException {
        Path target = fileFor(assetsDir, newName);
        if (Files.exists(target)) {
            throw new IOException("scenes/" + newName + SUFFIX + " already exists.");
        }
        Files.createDirectories(target.getParent());
        return Files.move(file, target, StandardCopyOption.ATOMIC_MOVE);
    }

    /** Moves a scene file to the Recycle Bin. */
    public static void delete(Path file, RecycleBin recycleBin) throws IOException {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("The scene file is missing or is not a regular file: " + file);
        }
        Objects.requireNonNull(recycleBin, "recycleBin").moveToTrash(file);
    }

    /**
     * The lines in the game's {@code core/src} Java files that name {@code sceneId} as a string literal
     * ({@code "scene.forest"}), in file and line order. The editor lists them and never edits code.
     */
    public static List<CodeReference> codeReferences(Path gameRoot, String sceneId) throws IOException {
        Path src = gameRoot.resolve("core/src");
        List<CodeReference> out = new ArrayList<>();
        if (!Files.isDirectory(src)) {
            return out;
        }
        String literal = "\"" + sceneId + "\"";
        List<Path> javaFiles;
        try (Stream<Path> files = Files.walk(src)) {
            javaFiles = files.filter(f -> f.toString().endsWith(".java") && Files.isRegularFile(f)).sorted()
                    .limit(MAX_FILES).toList();
        }
        for (Path f : javaFiles) {
            List<String> lines;
            try {
                lines = Files.readAllLines(f, StandardCharsets.UTF_8);
            } catch (MalformedInputException e) {
                continue;
            }
            for (int i = 0; i < lines.size(); i++) {
                if (lines.get(i).contains(literal)) {
                    out.add(new CodeReference(f, i + 1, lines.get(i).strip()));
                }
            }
        }
        return out;
    }

    /** Whether the game's {@code core/src} sets {@code sceneForFile}, so a dev run can start at a scene file. */
    public static boolean supportsPlayScene(Path gameRoot) {
        Path src = gameRoot.resolve("core/src/main");
        if (!Files.isDirectory(src)) {
            return false;
        }
        try (Stream<Path> files = Files.walk(src)) {
            return files.filter(f -> f.toString().endsWith(".java") && Files.isRegularFile(f)).limit(MAX_FILES)
                    .anyMatch(f -> {
                        try {
                            return Files.readString(f, StandardCharsets.UTF_8).contains(".sceneForFile");
                        } catch (IOException e) {
                            return false;
                        }
                    });
        } catch (IOException e) {
            return false;
        }
    }
}
