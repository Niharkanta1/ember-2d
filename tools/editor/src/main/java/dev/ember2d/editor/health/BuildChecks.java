package dev.ember2d.editor.health;

import java.io.IOException;
import java.io.InputStream;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * Build prerequisites (F-055, decision 2A): read-only file checks, no process is started. The Gradle wrapper, a Java
 * installation and an Android SDK. A missing Android SDK is a warning: desktop builds still work.
 */
public final class BuildChecks {

    /** {@code problems} block a build; {@code notes} are warnings and facts. */
    public record Result(List<String> problems, List<String> notes) {
        public Result {
            problems = List.copyOf(problems);
            notes = List.copyOf(notes);
        }
    }

    private BuildChecks() {
    }

    /** Checks the project at {@code root} with the given environment ({@code System.getenv()} in the editor). */
    public static Result check(Path root, Map<String, String> env) {
        List<String> problems = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        if (!Files.isRegularFile(root.resolve("gradlew")) && !Files.isRegularFile(root.resolve("gradlew.bat"))) {
            problems.add("No Gradle wrapper (gradlew) in " + root + ": the editor cannot run tasks.");
        }

        Path java = javaHome(env);
        if (java == null) {
            problems.add("Java not found: set JAVA_HOME or put java on the PATH. The build asks Gradle for a Java 21 "
                    + "toolchain.");
        } else {
            notes.add("Java: " + java + " (the build asks Gradle for a Java 21 toolchain).");
        }

        String sdk = null;
        String from = null;
        Path local = root.resolve("local.properties");
        if (Files.isRegularFile(local)) {
            Properties p = new Properties();
            try (InputStream in = Files.newInputStream(local)) {
                p.load(in);
                sdk = p.getProperty("sdk.dir");
                from = "local.properties sdk.dir";
            } catch (IOException e) {
                notes.add("Android SDK: unknown (local.properties cannot be read: " + e.getMessage() + ").");
                return new Result(problems, notes);
            }
        }
        for (String key : List.of("ANDROID_HOME", "ANDROID_SDK_ROOT")) {
            if (blank(sdk) && !blank(env.get(key))) {
                sdk = env.get(key);
                from = key;
            }
        }
        if (blank(sdk)) {
            notes.add("Warning: no Android SDK (local.properties sdk.dir, ANDROID_HOME or ANDROID_SDK_ROOT). "
                    + "Android builds will fail; desktop builds work.");
        } else if (!Files.isDirectory(Path.of(sdk).resolve("platforms"))) {
            notes.add("Warning: the Android SDK from " + from + " (" + sdk + ") has no platforms folder. Android "
                    + "builds will fail; desktop builds work.");
        } else {
            notes.add("Android SDK: " + sdk + " (from " + from + ").");
        }
        return new Result(problems, notes);
    }

    private static Path javaHome(Map<String, String> env) {
        String home = env.get("JAVA_HOME");
        String exe = isWindows(env) ? "java.exe" : "java";
        if (!blank(home) && Files.isRegularFile(Path.of(home, "bin", exe))) {
            return Path.of(home);
        }
        String path = env.getOrDefault("PATH", env.getOrDefault("Path", ""));
        for (String dir : path.split(File.pathSeparator)) {
            if (!dir.isBlank()) {
                try {
                    Path candidate = Path.of(dir.strip(), exe);
                    if (Files.isRegularFile(candidate)) {
                        return candidate.getParent().getParent() == null ? candidate : candidate.getParent().getParent();
                    }
                } catch (RuntimeException ignored) {
                    // an invalid PATH entry
                }
            }
        }
        return null;
    }

    private static boolean isWindows(Map<String, String> env) {
        return File.separatorChar == '\\';
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
