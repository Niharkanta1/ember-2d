package dev.ember2d.editor.prefab;

import dev.ember2d.editor.io.JsonTree;
import dev.ember2d.editor.project.GeneratedGameProjectManager.RecycleBin;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * A game's prefab files (F-053): {@code <assets>/prefabs/**.json}, each with the manifest ID of its path under
 * {@code prefabs/} without {@code .json}. Saves are atomic and keep the file's line ending; an unchanged prefab is not
 * rewritten. File actions refuse to overwrite another prefab; delete goes to the Recycle Bin.
 */
public final class PrefabStore {

    public static final String FOLDER = "prefabs";
    private static final Pattern ID = Pattern.compile("[a-z0-9_-]+(/[a-z0-9_-]+)*");

    private final Path assetsDir;
    private final Path dir;
    private final RecycleBin recycleBin;

    public PrefabStore(Path assetsDir, RecycleBin recycleBin) {
        this.assetsDir = Objects.requireNonNull(assetsDir, "assetsDir").toAbsolutePath().normalize();
        this.dir = this.assetsDir.resolve(FOLDER);
        this.recycleBin = Objects.requireNonNull(recycleBin, "recycleBin");
    }

    public Path assetsDir() {
        return assetsDir;
    }

    /** The file of a prefab ID. */
    public Path fileOf(String id) {
        return dir.resolve(id + ".json");
    }

    /** The file's path for messages: {@code prefabs/<id>.json}. */
    public static String label(String id) {
        return FOLDER + "/" + id + ".json";
    }

    /** Every prefab ID, sorted. */
    public List<String> ids() throws IOException {
        List<String> ids = new ArrayList<>();
        if (!Files.isDirectory(dir)) {
            return ids;
        }
        try (Stream<Path> files = Files.walk(dir)) {
            files.filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS))
                    .filter(p -> p.getFileName().toString().endsWith(".json"))
                    .forEach(p -> {
                        String rel = dir.relativize(p).toString().replace('\\', '/');
                        ids.add(rel.substring(0, rel.length() - ".json".length()));
                    });
        }
        ids.sort(null);
        return ids;
    }

    /**
     * Reads a prefab with the runtime's rules.
     *
     * @throws IOException naming the file and the broken rule
     */
    public PrefabDocument load(String id) throws IOException {
        Path file = existing(id);
        return PrefabDocument.parse(id, Files.readString(file, StandardCharsets.UTF_8), label(id));
    }

    /** When the file last changed, or null when it does not exist. */
    public FileTime modified(String id) throws IOException {
        Path file = fileOf(id);
        return Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) ? Files.getLastModifiedTime(file) : null;
    }

    /**
     * Writes the prefab atomically (a temporary file in the same folder, then a move), keeping the existing file's
     * line ending (LF for a new file). Returns false, writing nothing, when the file already holds the same values.
     */
    public boolean save(PrefabDocument document) throws IOException {
        Path file = fileOf(checkId(document.id()));
        String newline = "\n";
        if (Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException(label(document.id()) + " is not a regular file");
            }
            String old = Files.readString(file, StandardCharsets.UTF_8);
            newline = old.contains("\r\n") ? "\r\n" : "\n";
            try {
                if (JsonTree.parse(old, label(document.id())).sameAs(JsonTree.parse(document.toJson("\n"), "new"))) {
                    return false;
                }
            } catch (IOException e) {
                // the old file is broken JSON: write the new one
            }
        }
        write(file, document.toJson(newline));
        return true;
    }

    /** Creates an empty prefab. */
    public PrefabDocument create(String id, int version) throws IOException {
        PrefabDocument document = PrefabDocument.empty(id, version);
        Path file = free(id);
        write(file, document.toJson("\n"));
        return document;
    }

    /** Copies a prefab's file to a new ID, byte for byte. */
    public PrefabDocument duplicate(String from, String to) throws IOException {
        Path source = existing(from);
        Path target = free(to);
        Files.createDirectories(target.getParent());
        Files.copy(source, target);
        return load(to);
    }

    /** Moves a prefab's file to a new ID (sub-folders are made), and removes folders it leaves empty. */
    public void rename(String from, String to) throws IOException {
        Path source = existing(from);
        Path target = free(to);
        Files.createDirectories(target.getParent());
        Files.move(source, target);
        removeEmptyFolders(source.getParent());
    }

    /** Moves a prefab's file to the Recycle Bin, and removes folders it leaves empty. */
    public void delete(String id) throws IOException {
        Path file = existing(id);
        recycleBin.moveToTrash(file);
        removeEmptyFolders(file.getParent());
    }

    /**
     * Why an ID cannot name a new prefab, or null when it can: lower-case letters, digits, {@code _} and {@code -},
     * with {@code /} between folder parts.
     */
    public static String idProblem(String id) {
        if (id == null || id.isBlank()) {
            return "Enter a prefab ID, for example enemies/slime.";
        }
        if (!ID.matcher(id).matches()) {
            return "Use lower-case letters, digits, _ and -, with / between folders (for example enemies/slime).";
        }
        return null;
    }

    private Path existing(String id) throws IOException {
        Path file = fileOf(id);
        if (!file.normalize().startsWith(dir)) {
            throw new IOException("Prefab ID " + id + " leaves the prefabs folder");
        }
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException(label(id) + " does not exist");
        }
        return file;
    }

    private Path free(String id) throws IOException {
        Path file = fileOf(checkId(id));
        if (Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException(label(id) + " already exists");
        }
        return file;
    }

    private static String checkId(String id) throws IOException {
        String problem = idProblem(id);
        if (problem != null) {
            throw new IOException("Invalid prefab ID \"" + id + "\": " + problem);
        }
        return id;
    }

    private void write(Path file, String text) throws IOException {
        Path parent = file.getParent();
        Files.createDirectories(parent);
        Path temporary = Files.createTempFile(parent, "prefab", ".tmp");
        boolean moved = false;
        try {
            Files.writeString(temporary, text, StandardCharsets.UTF_8);
            try {
                Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                throw new IOException("Cannot atomically replace " + file, e);
            }
            moved = true;
        } finally {
            if (!moved) {
                Files.deleteIfExists(temporary);
            }
        }
    }

    private void removeEmptyFolders(Path folder) throws IOException {
        Path current = folder;
        while (current != null && current.startsWith(dir) && !current.equals(dir)) {
            try (Stream<Path> children = Files.list(current)) {
                if (children.findAny().isPresent()) {
                    return;
                }
            }
            Files.delete(current);
            current = current.getParent();
        }
    }
}
