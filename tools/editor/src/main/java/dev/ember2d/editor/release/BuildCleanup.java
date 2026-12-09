package dev.ember2d.editor.release;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Removes what a build leaves in the game's {@code build/} folders besides its result (F-066 amendment, 2026-12-09:
 * the developer asked for a clean workspace after every build). A desktop package leaves about 1 GB per game: the
 * downloaded JDK zip, two unpacked copies of it, the jlink runtime image, Construo's working folders and the release
 * jar, next to a zip of about 50 MB. An Android build leaves its intermediates next to the APK or bundle.
 *
 * <p>The result itself stays unless it was copied into {@code releases/} ({@code outputsKept}): a built-in demo keeps
 * nothing elsewhere, so its zip, APK or bundle stays in {@code build/}. Only paths inside
 * {@code <game>/desktop/build} or {@code <game>/android/build} are ever deleted.
 */
public final class BuildCleanup {

    /** What was removed: bytes and paths, and the paths that could not be deleted (in use, for example). */
    public record Result(long bytes, List<Path> removed, List<String> problems) {

        public String summary() {
            if (removed.isEmpty() && problems.isEmpty()) {
                return "No build files to clean up.";
            }
            String text = "Cleaned up " + size(bytes) + " of build files.";
            return problems.isEmpty() ? text : text + " Could not delete " + problems.size() + ": " + problems.get(0);
        }
    }

    private BuildCleanup() {
    }

    /** The paths to delete after building {@code target}; {@code outputsKept} when its files are in releases/. */
    static List<Path> leftovers(Path gameRoot, ReleaseTarget target, boolean outputsKept) throws IOException {
        List<Path> out = new ArrayList<>();
        if (target.desktop()) {
            Path build = gameRoot.resolve("desktop/build");
            Path construo = build.resolve("construo");
            for (String name : List.of("jdk", "runtime-image", "roast-exe", "roast-zip")) {
                out.add(construo.resolve(name));
            }
            for (ReleaseTarget t : ReleaseTarget.values()) {   // every platform's working folder
                if (t.desktop()) {
                    out.add(construo.resolve(t.construoTarget()));
                }
            }
            out.add(build.resolve("release-jar"));
            try (DirectoryStream<Path> tmp = Files.isDirectory(build.resolve("tmp"))
                    ? Files.newDirectoryStream(build.resolve("tmp"), "unzipJdk*") : null) {
                if (tmp != null) {
                    tmp.forEach(out::add);
                }
            }
            if (outputsKept) {
                out.add(construo.resolve("dist"));
            }
        } else if (target.android()) {
            Path build = gameRoot.resolve("android/build");
            if (Files.isDirectory(build)) {
                try (DirectoryStream<Path> children = Files.newDirectoryStream(build)) {
                    for (Path c : children) {
                        if (outputsKept || !c.getFileName().toString().equals("outputs")) {
                            out.add(c);
                        }
                    }
                }
            }
        }
        out.removeIf(p -> !Files.exists(p));
        return out;
    }

    /** Deletes the leftovers of a build of {@code target} (see {@link #leftovers}). Never throws. */
    public static Result afterBuild(Path gameRoot, ReleaseTarget target, boolean outputsKept) {
        List<Path> paths;
        try {
            paths = leftovers(gameRoot, target, outputsKept);
        } catch (IOException | RuntimeException e) {
            return new Result(0, List.of(), List.of(e.getMessage()));
        }
        Path desktop = gameRoot.resolve("desktop/build").toAbsolutePath().normalize();
        Path android = gameRoot.resolve("android/build").toAbsolutePath().normalize();
        long bytes = 0;
        List<Path> removed = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        for (Path p : paths) {
            Path abs = p.toAbsolutePath().normalize();
            if (!abs.startsWith(desktop) && !abs.startsWith(android) || abs.equals(desktop) || abs.equals(android)) {
                problems.add("not a build folder: " + p);   // never happens with leftovers(); a guard
                continue;
            }
            long size = size(abs);
            try {
                delete(abs);
                bytes += size;
                removed.add(abs);
            } catch (IOException e) {
                problems.add(gameRoot.relativize(abs) + " (" + e.getMessage() + ")");
            }
        }
        return new Result(bytes, List.copyOf(removed), List.copyOf(problems));
    }

    static long size(Path path) {
        long[] total = {0};
        try {
            Files.walkFileTree(path, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    total[0] += attrs.size();
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException exc) {
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException ignored) {
            // what was counted
        }
        return total[0];
    }

    /** Deletes a file or a folder tree; symbolic links are removed, not followed. */
    static void delete(Path path) throws IOException {
        if (Files.isDirectory(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            Files.walkFileTree(path, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                    file.toFile().setWritable(true);   // Gradle and jlink leave read-only files on Windows
                    Files.delete(file);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
                    if (exc != null) {
                        throw exc;
                    }
                    Files.delete(dir);
                    return FileVisitResult.CONTINUE;
                }
            });
        } else {
            Files.deleteIfExists(path);
        }
    }

    static String size(long bytes) {
        if (bytes < 1024L * 1024) {
            return String.format(Locale.ROOT, "%.0f KB", bytes / 1024.0);
        }
        if (bytes < 1024L * 1024 * 1024) {
            return String.format(Locale.ROOT, "%.0f MB", bytes / (1024.0 * 1024));
        }
        return String.format(Locale.ROOT, "%.1f GB", bytes / (1024.0 * 1024 * 1024));
    }
}
