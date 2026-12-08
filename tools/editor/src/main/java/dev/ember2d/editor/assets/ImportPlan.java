package dev.ember2d.editor.assets;

import dev.ember2d.core.Log;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Copying files into a game's assets folder (F-054). {@link #plan} lists each file with its target and whether it
 * clashes with a file already there (or with another file of the same import); {@link #execute} copies, asking the
 * caller's choice for every clash. Nothing is overwritten unless the choice is {@link Choice#REPLACE}.
 */
public final class ImportPlan {

    private static final Log LOG = Log.get("editor.assets");

    /** What to do with a file whose target exists. */
    public enum Choice { REPLACE, KEEP_BOTH, SKIP }

    /** One file to copy: the source, the target relative to the assets folder (with '/'), and whether it clashes. */
    public record ImportStep(Path source, String target, boolean clash) {
    }

    /** What an import did; {@code failure} is null when every step ran. */
    public record Result(List<String> copied, List<String> skipped, String failure) {
        public Result {
            copied = List.copyOf(copied);
            skipped = List.copyOf(skipped);
        }
    }

    private ImportPlan() {
    }

    /**
     * Why a target folder cannot take an import, or null: it must be a relative '/' path inside the assets folder
     * ("" for the root), without {@code ..}.
     */
    public static String folderProblem(String targetFolder) {
        String f = targetFolder == null ? "" : targetFolder.replace('\\', '/');
        if (f.startsWith("/") || f.contains(":")) {
            return "The folder must be inside core/assets (a relative path such as gfx/).";
        }
        for (String part : f.split("/")) {
            if (part.equals("..") || part.equals(".")) {
                return "The folder must be inside core/assets (no . or .. parts).";
            }
        }
        return null;
    }

    /**
     * The copy steps for files and folders (a folder keeps its name and its files' sub-folders), in source order.
     *
     * @throws IOException for a missing source or a folder that cannot be read
     * @throws IllegalArgumentException for a target folder outside the assets folder
     */
    public static List<ImportStep> plan(Path assetsDir, List<Path> sources, String targetFolder) throws IOException {
        String problem = folderProblem(targetFolder);
        if (problem != null) {
            throw new IllegalArgumentException(problem);
        }
        String folder = normalizeFolder(targetFolder);
        List<ImportStep> steps = new ArrayList<>();
        Set<String> planned = new HashSet<>();
        for (Path source : sources) {
            if (Files.isDirectory(source)) {
                Path base = source.getParent() == null ? source : source.getParent();
                List<Path> files;
                try (Stream<Path> walk = Files.walk(source)) {
                    files = walk.filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)).sorted().toList();
                }
                for (Path file : files) {
                    add(steps, planned, assetsDir, file, folder + base.relativize(file).toString().replace('\\', '/'));
                }
            } else if (Files.isRegularFile(source)) {
                add(steps, planned, assetsDir, source, folder + source.getFileName());
            } else {
                throw new IOException("Not found: " + source);
            }
        }
        return steps;
    }

    private static void add(List<ImportStep> steps, Set<String> planned, Path assetsDir, Path source, String target) {
        boolean clash = Files.exists(assetsDir.resolve(target)) || !planned.add(target);
        steps.add(new ImportStep(source, target, clash));
    }

    /** A free name next to {@code target}: {@code gfx/boss (2).png}, then {@code (3)}…, not on disk and not taken. */
    public static String keepBothName(Path assetsDir, String target, Set<String> taken) {
        int slash = target.lastIndexOf('/');
        String folder = target.substring(0, slash + 1);
        String file = target.substring(slash + 1);
        int dot = file.lastIndexOf('.');
        String stem = dot <= 0 ? file : file.substring(0, dot);
        String ext = dot <= 0 ? "" : file.substring(dot);
        for (int n = 2; ; n++) {
            String candidate = folder + stem + " (" + n + ")" + ext;
            if (!Files.exists(assetsDir.resolve(candidate)) && !taken.contains(candidate)) {
                return candidate;
            }
        }
    }

    /**
     * Copies the steps in order. A clashing step uses its choice by target (no choice means {@link Choice#SKIP}).
     * Stops at the first failure; what was copied before stays and is listed.
     */
    public static Result execute(Path assetsDir, List<ImportStep> steps, Map<String, Choice> choices) {
        Objects.requireNonNull(choices, "choices");
        List<String> copied = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        Set<String> taken = new HashSet<>();
        for (ImportStep step : steps) {
            Choice choice = step.clash() ? choices.getOrDefault(step.target(), Choice.SKIP) : Choice.REPLACE;
            if (choice == Choice.SKIP) {
                skipped.add(step.target());
                continue;
            }
            String target = choice == Choice.KEEP_BOTH ? keepBothName(assetsDir, step.target(), taken) : step.target();
            try {
                Path to = assetsDir.resolve(target);
                Files.createDirectories(to.getParent());
                if (step.clash() && choice == Choice.REPLACE) {
                    Files.copy(step.source(), to, StandardCopyOption.REPLACE_EXISTING);
                } else {
                    Files.copy(step.source(), to);   // fails rather than overwrite
                }
                taken.add(target);
                copied.add(target);
            } catch (IOException | RuntimeException e) {
                LOG.warn("Import stopped at " + step.source() + " -> " + target + "; copied " + copied, e);
                return new Result(copied, skipped, "Could not copy " + step.source() + " to " + target + ": "
                        + e.getMessage());
            }
        }
        LOG.info("Imported " + copied + (skipped.isEmpty() ? "" : "; skipped " + skipped));
        return new Result(copied, skipped, null);
    }

    private static String normalizeFolder(String folder) {
        String f = folder == null ? "" : folder.replace('\\', '/').strip();
        while (f.startsWith("./")) {
            f = f.substring(2);
        }
        if (!f.isEmpty() && !f.endsWith("/")) {
            f += "/";
        }
        return f.replaceAll("/+", "/");
    }
}
