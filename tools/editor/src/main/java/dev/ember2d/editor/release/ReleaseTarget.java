package dev.ember2d.editor.release;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * What the Build panel can build (F-066): the game's tests, the four Construo desktop packages and the three Android
 * builds, each with the Gradle task F-020 documents and the files it leaves (F-020's output paths).
 */
public enum ReleaseTarget {
    TEST("Tests", "test", null, ":core:test", false),
    WIN_X64("Windows x64", "win-x64", "winX64", ":desktop:packageWinX64", true),
    LINUX_X64("Linux x64", "linux-x64", "linuxX64", ":desktop:packageLinuxX64", true),
    MAC_X64("macOS x64", "mac-x64", "macX64", ":desktop:packageMacX64", true),
    MAC_M1("macOS Apple silicon", "mac-m1", "macM1", ":desktop:packageMacM1", true),
    ANDROID_DEBUG_APK("Android debug APK", "android-debug-apk", null, ":android:assembleDebug", false),
    ANDROID_RELEASE_APK("Android release APK", "android-release-apk", null, ":android:assembleRelease", true),
    ANDROID_BUNDLE("Android bundle (AAB)", "android-bundle", null, ":android:bundleRelease", true);

    /** Outputs older than the task's start by more than this are left over from an earlier build. */
    static final long CLOCK_SLACK_MS = 2000;

    private final String label;
    private final String folderName;
    private final String construoTarget;
    private final String task;
    private final boolean release;

    ReleaseTarget(String label, String folderName, String construoTarget, String task, boolean release) {
        this.label = label;
        this.folderName = folderName;
        this.construoTarget = construoTarget;
        this.task = task;
        this.release = release;
    }

    public String label() {
        return label;
    }

    /** The folder under {@code releases/<version>/} and the {@code target} in {@code release.json}. */
    public String folderName() {
        return folderName;
    }

    /** A release build: the version must not be a snapshot, and Android signing matters. */
    public boolean release() {
        return release;
    }

    /** Construo's name for a desktop target ({@code winX64}), or null. */
    String construoTarget() {
        return construoTarget;
    }

    public boolean desktop() {
        return construoTarget != null;
    }

    public boolean android() {
        return name().startsWith("ANDROID");
    }

    /** The module the target needs ({@code desktop}, {@code android} or {@code core}). */
    public String module() {
        return desktop() ? "desktop" : android() ? "android" : "core";
    }

    /** Whether a successful build leaves files to keep. */
    public boolean producesFiles() {
        return this != TEST;
    }

    /** The Gradle arguments, for example {@code :projects:my-game:android:bundleRelease}; {@code gamePath} is
     *  the game's {@link dev.ember2d.editor.project.ProjectInspector.GameProject#gradlePath()}. */
    public List<String> gradleArguments(String gamePath) {
        return List.of(gamePath + task);
    }

    /** The task path inside the game, for example {@code :android:bundleRelease}. */
    public String gameTask() {
        return task;
    }

    /** The target's {@code ReleaseTarget} from its {@link #folderName()}, or null. */
    public static ReleaseTarget byFolderName(String name) {
        for (ReleaseTarget t : values()) {
            if (t.folderName.equals(name)) {
                return t;
            }
        }
        return null;
    }

    /**
     * The files the build left, newer than {@code since} (minus a little clock slack), so outputs of earlier builds
     * are not taken: the zip ending in {@code -<target>.zip}; the APK or AAB; {@code mapping.txt} for Android release
     * builds. {@code since} null takes every file.
     */
    public List<Path> findOutputs(Path gameRoot, Instant since) throws IOException {
        List<Path> out = new ArrayList<>();
        switch (this) {
            case TEST -> {
                return out;
            }
            case ANDROID_DEBUG_APK -> out.addAll(files(gameRoot.resolve("android/build/outputs/apk/debug"), ".apk", since));
            case ANDROID_RELEASE_APK -> out.addAll(files(gameRoot.resolve("android/build/outputs/apk/release"), ".apk",
                    since));
            case ANDROID_BUNDLE -> out.addAll(files(gameRoot.resolve("android/build/outputs/bundle/release"), ".aab",
                    since));
            default -> out.addAll(files(gameRoot.resolve("desktop/build/construo/dist"), "-" + construoTarget + ".zip",
                    since));
        }
        if (release && android() && !out.isEmpty()) {
            Path mapping = gameRoot.resolve("android/build/outputs/mapping/release/mapping.txt");
            if (Files.isRegularFile(mapping)) {
                out.add(mapping);
            }
        }
        return out;
    }

    private static List<Path> files(Path dir, String suffix, Instant since) throws IOException {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> s = Files.list(dir)) {
            List<Path> out = new ArrayList<>();
            for (Path p : s.filter(Files::isRegularFile).filter(p -> p.getFileName().toString().endsWith(suffix))
                    .sorted().toList()) {
                if (since == null || Files.getLastModifiedTime(p).toMillis() >= since.toEpochMilli() - CLOCK_SLACK_MS) {
                    out.add(p);
                }
            }
            return out;
        }
    }

    /** The manual checks for a release of this target (F-020, TEST_PLAN's smoke test), ticked in the panel. */
    public List<String> checklist() {
        if (this == TEST) {
            return List.of();
        }
        List<String> out = new ArrayList<>(List.of("Starts and shows the first scene", "Keyboard, pad or touch input works",
                "Music and sounds play", "Saves survive a restart", "Quits cleanly"));
        if (desktop()) {
            out.add(1, "Unzipped on a machine without Java, it starts");
        }
        if (android()) {
            out.add("Back button and pause/resume (home, then return) work");
            out.add("Rotation and screen sizes look right");
        }
        if (this == ANDROID_BUNDLE || this == ANDROID_RELEASE_APK) {
            out.add("Signed with the upload key (for Google Play)");
        }
        return List.copyOf(out);
    }
}
