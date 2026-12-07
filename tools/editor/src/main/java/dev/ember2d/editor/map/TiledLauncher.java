package dev.ember2d.editor.map;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * "Open in Tiled" (F-056): starts the Tiled executable set in the workspace settings, or {@code tiled} found on the
 * {@code PATH}, with the map file.
 */
public final class TiledLauncher {

    private TiledLauncher() {
    }

    /**
     * The Tiled executable: the configured path if it is a file, else {@code tiled} (or {@code tiled.exe} on
     * Windows) in a {@code PATH} folder; null when there is none.
     */
    static Path find(String configured, String pathEnv, boolean windows) {
        if (configured != null && !configured.isBlank()) {
            try {
                Path p = Path.of(configured.strip());
                return Files.isRegularFile(p) ? p : null;
            } catch (InvalidPathException e) {
                return null;
            }
        }
        if (pathEnv == null) {
            return null;
        }
        List<String> names = windows ? List.of("tiled.exe", "Tiled.exe", "tiled") : List.of("tiled", "Tiled");
        for (String dir : pathEnv.split(File.pathSeparator)) {
            if (dir.isBlank()) {
                continue;
            }
            for (String name : names) {
                try {
                    Path p = Path.of(dir.strip().replace("\"", "")).resolve(name);
                    if (Files.isRegularFile(p)) {
                        return p;
                    }
                } catch (InvalidPathException e) {
                    // a malformed PATH entry is skipped
                }
            }
        }
        return null;
    }

    /** The executable for this machine, or null. */
    public static Path find(String configured) {
        return find(configured, System.getenv("PATH"),
                System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win"));
    }

    /** Opens the map in Tiled; returns null when started, otherwise the problem. */
    public static String open(Path mapFile, String configured) {
        Path exe = find(configured);
        if (exe == null) {
            return configured != null && !configured.isBlank()
                    ? "Tiled was not found at " + configured
                    : "Tiled was not found on the PATH; set its path in the Map tab";
        }
        try {
            new ProcessBuilder(exe.toString(), mapFile.toAbsolutePath().toString())
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start();
            return null;
        } catch (IOException | RuntimeException e) {
            return "Could not start Tiled (" + exe + "): " + e.getMessage();
        }
    }
}
