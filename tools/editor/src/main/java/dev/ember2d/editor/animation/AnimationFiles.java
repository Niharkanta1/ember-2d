package dev.ember2d.editor.animation;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * File helpers for the Animation tab (F-058): the game's {@code *.clips.json} and {@code *.asm.json} files, the file
 * {@code makeClips} will write, and writing a new state machine next to its clip set.
 */
public final class AnimationFiles {

    public static final String CLIPS = ".clips.json";
    public static final String ASM = ".asm.json";
    private static final Pattern NAME = Pattern.compile("[a-z0-9][a-z0-9_.-]*");
    private static final Pattern FRAME = Pattern.compile("\\d+x\\d+");

    private AnimationFiles() {
    }

    /** Every clip set and state machine under the game's assets folder, sorted. */
    public static List<Path> animations(Path assetsDir) {
        if (assetsDir == null || !Files.isDirectory(assetsDir)) {
            return List.of();
        }
        try (Stream<Path> files = Files.walk(assetsDir)) {
            return files.filter(Files::isRegularFile).filter(AnimationFiles::isAnimation)
                    .map(p -> p.toAbsolutePath().normalize()).sorted().toList();
        } catch (IOException | RuntimeException e) {
            return List.of();
        }
    }

    public static boolean isAnimation(Path file) {
        return isClips(file) || isAsm(file);
    }

    public static boolean isClips(Path file) {
        return file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(CLIPS);
    }

    public static boolean isAsm(Path file) {
        return file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(ASM);
    }

    /** The path relative to the assets folder, with '/'. */
    public static String relative(Path assetsDir, Path file) {
        Path abs = file.toAbsolutePath().normalize();
        Path dir = assetsDir.toAbsolutePath().normalize();
        return abs.startsWith(dir) ? dir.relativize(abs).toString().replace('\\', '/') : abs.toString();
    }

    /** Why a new state machine cannot be written as {@code <folder>/<name>.asm.json}; empty when it can. */
    public static List<String> newAsmProblems(Path assetsDir, Path folder, String name, String clipSetId) {
        List<String> out = new ArrayList<>();
        if (name == null || !NAME.matcher(name).matches()) {
            out.add("The name must be lower case letters, digits, _ . or - (it becomes asm.<name>)");
        } else if (Files.exists(folder.resolve(name + ASM))) {
            out.add(relative(assetsDir, folder.resolve(name + ASM)) + " already exists");
        }
        if (clipSetId == null) {
            out.add("Pick the clip set the states play");
        }
        return out;
    }

    /** Writes a new state machine (one state per clip) and returns its path; refuses to overwrite. */
    public static Path createAsm(Path folder, String name, String clipSetId, List<String> clips) throws IOException {
        Path file = folder.resolve(name + ASM).toAbsolutePath().normalize();
        if (Files.exists(file)) {
            throw new IOException(file.getFileName() + " already exists");
        }
        AsmDocument.create(clipSetId, clips, file.getFileName().toString()).save(file);
        return file;
    }

    /** Why Make Clips cannot run with these options; empty when it can (the tool checks the files themselves). */
    public static List<String> makeClipsProblems(Path assetsDir, String from, String name, String frame,
            String duration) {
        List<String> out = new ArrayList<>();
        if (from == null || from.isBlank()) {
            out.add("From: a folder of sprite strips (gfx/hero) or an Aseprite export (gfx/hero.json)");
        } else if (!Files.exists(assetsDir.resolve(from.strip()))) {
            out.add("From: " + from.strip() + " is not in the game's assets");
        }
        if (frame != null && !frame.isBlank() && !FRAME.matcher(frame.strip()).matches()) {
            out.add("Frame must look like 32x32");
        }
        if (duration != null && !duration.isBlank()) {
            try {
                if (!(Float.parseFloat(duration.strip()) > 0f)) {
                    out.add("Duration must be seconds > 0");
                }
            } catch (NumberFormatException e) {
                out.add("Duration must be seconds > 0");
            }
        }
        Path out1 = makeClipsOutput(assetsDir, from, name);
        if (out1 != null && Files.exists(out1)) {
            out.add(relative(assetsDir, out1) + " already exists; Make Clips never overwrites (pick another name)");
        }
        return out;
    }

    /**
     * The file {@code makeClips} writes ({@code anim/<name>.clips.json}; the name defaults to the folder or the
     * export's file name, cleaned as the tool does), or null without {@code from}.
     */
    public static Path makeClipsOutput(Path assetsDir, String from, String name) {
        if (from == null || from.isBlank()) {
            return null;
        }
        String f = from.strip().replace('\\', '/');
        while (f.endsWith("/")) {
            f = f.substring(0, f.length() - 1);
        }
        String base = f.substring(f.lastIndexOf('/') + 1);
        if (base.toLowerCase(Locale.ROOT).endsWith(".json")) {
            base = base.substring(0, base.lastIndexOf('.'));
        }
        String set = clean(name == null || name.isBlank() ? base : name);
        return assetsDir.resolve("anim/" + set + CLIPS).toAbsolutePath().normalize();
    }

    /** The command that shows a file in the system's file manager ({@code os.name} decides). */
    static List<String> revealCommand(String osName, Path file) {
        String os = osName == null ? "" : osName.toLowerCase(Locale.ROOT);
        Path abs = file.toAbsolutePath().normalize();
        if (os.contains("win")) {
            return List.of("explorer.exe", "/select," + abs);
        }
        if (os.contains("mac")) {
            return List.of("open", "-R", abs.toString());
        }
        return List.of("xdg-open", abs.getParent().toString());
    }

    /** Shows the file in the file manager; returns null, or why it could not. */
    public static String reveal(Path file) {
        try {
            new ProcessBuilder(revealCommand(System.getProperty("os.name"), file))
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start();
            return null;
        } catch (IOException | RuntimeException e) {
            return "Cannot open the file manager: " + e.getMessage();
        }
    }

    /** As the asset tools clean names: lower case, spaces and dashes to _, only a-z 0-9 _ and dots. */
    static String clean(String s) {
        String out = s.trim().toLowerCase(Locale.ROOT).replaceAll("[\\s\\-]+", "_").replaceAll("[^a-z0-9_.]", "");
        return out.replaceAll("_+", "_").replaceAll("^_|_$", "");
    }
}
