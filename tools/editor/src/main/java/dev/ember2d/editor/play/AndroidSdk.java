package dev.ember2d.editor.play;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * Where the Android SDK's {@code adb} and {@code emulator} are (F-071), looked up as the build and the
 * {@code run-demo-android-*.bat} scripts do: {@code local.properties sdk.dir}, {@code ANDROID_SDK_ROOT},
 * {@code ANDROID_HOME}, the usual Android Studio folder, then the PATH.
 *
 * @param sdk the SDK folder, or null
 * @param adb {@code platform-tools/adb}, or null when not found
 * @param emulator {@code emulator/emulator}, or null when not found
 * @param from where the SDK folder came from ("local.properties sdk.dir", "ANDROID_HOME", "PATH", ...)
 */
public record AndroidSdk(Path sdk, Path adb, Path emulator, String from) {

    /** Finds the tools; parts not found are null. */
    public static AndroidSdk find(Path repoRoot, Map<String, String> env) {
        boolean windows = isWindows(env);
        String exe = windows ? ".exe" : "";
        for (Candidate c : candidates(repoRoot, env, windows)) {
            Path adb = c.dir().resolve("platform-tools").resolve("adb" + exe);
            if (Files.isRegularFile(adb)) {
                Path emulator = c.dir().resolve("emulator").resolve("emulator" + exe);
                return new AndroidSdk(c.dir(), adb, Files.isRegularFile(emulator) ? emulator : onPath("emulator" + exe,
                        env), c.from());
            }
        }
        Path adb = onPath("adb" + exe, env);
        Path emulator = onPath("emulator" + exe, env);
        return new AndroidSdk(null, adb, emulator, adb == null ? null : "PATH");
    }

    /** Why the Android buttons are off, or null when adb was found. */
    public String problem() {
        return adb == null ? "No Android SDK found (adb): set sdk.dir in local.properties, ANDROID_SDK_ROOT or "
                + "ANDROID_HOME, or install platform-tools." : null;
    }

    private record Candidate(Path dir, String from) {
    }

    private static List<Candidate> candidates(Path repoRoot, Map<String, String> env, boolean windows) {
        List<Candidate> out = new ArrayList<>();
        Path local = repoRoot == null ? null : repoRoot.resolve("local.properties");
        if (local != null && Files.isRegularFile(local)) {
            Properties p = new Properties();
            try (InputStream in = Files.newInputStream(local)) {
                p.load(in);
                add(out, p.getProperty("sdk.dir"), "local.properties sdk.dir");
            } catch (IOException | IllegalArgumentException ignored) {
                // an unreadable local.properties: the other places still count
            }
        }
        add(out, env.get("ANDROID_SDK_ROOT"), "ANDROID_SDK_ROOT");
        add(out, env.get("ANDROID_HOME"), "ANDROID_HOME");
        String home = env.getOrDefault("HOME", System.getProperty("user.home"));
        if (windows) {
            String appData = env.get("LOCALAPPDATA");
            add(out, appData == null ? null : Path.of(appData, "Android", "Sdk").toString(), "LOCALAPPDATA");
        } else if (home != null) {
            add(out, Path.of(home, "Library", "Android", "sdk").toString(), "~/Library/Android/sdk");
            add(out, Path.of(home, "Android", "Sdk").toString(), "~/Android/Sdk");
        }
        return out;
    }

    private static void add(List<Candidate> out, String dir, String from) {
        if (dir == null || dir.isBlank()) {
            return;
        }
        try {
            out.add(new Candidate(Path.of(dir.strip()), from));
        } catch (RuntimeException ignored) {
            // not a path
        }
    }

    private static Path onPath(String exe, Map<String, String> env) {
        String path = env.getOrDefault("PATH", env.get("Path"));
        if (path == null) {
            return null;
        }
        for (String dir : path.split(java.io.File.pathSeparator)) {
            if (dir.isBlank()) {
                continue;
            }
            try {
                Path p = Path.of(dir.strip()).resolve(exe);
                if (Files.isRegularFile(p)) {
                    return p;
                }
            } catch (RuntimeException ignored) {
                // a bad PATH entry
            }
        }
        return null;
    }

    private static boolean isWindows(Map<String, String> env) {
        String os = env.getOrDefault("OS", "");
        return os.toLowerCase(java.util.Locale.ROOT).contains("windows")
                || System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win");
    }
}
