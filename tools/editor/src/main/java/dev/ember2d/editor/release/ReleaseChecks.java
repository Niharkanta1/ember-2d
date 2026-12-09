package dev.ember2d.editor.release;

import dev.ember2d.editor.health.BuildChecks;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pre-flight checks before a build (F-066). Keep rules and the release classpath are not checked here: Gradle
 * regenerates the keep rules on every Android build and fails a package that contains dev tools.
 */
public final class ReleaseChecks {

    private static final Pattern VERSION = Pattern.compile("(?m)^\\s*version\\s*=\\s*['\"]([^'\"]+)['\"]");
    private static final Pattern SEMVER = Pattern.compile("^(\\d+)\\.(\\d+)\\.(\\d+)(-.*)?$");

    /** What the checks look at; the editor fills it, tests build it by hand. */
    public record Inputs(Path repoRoot, Path gameRoot, ReleaseTarget target, BuildChecks.Result prerequisites,
            int healthErrors, int unsavedDocuments, GitState git, SigningPresence signing) {
    }

    private ReleaseChecks() {
    }

    public static List<ReleaseCheck> run(Inputs in) {
        List<ReleaseCheck> out = new ArrayList<>();
        ReleaseTarget t = in.target();
        Path module = in.gameRoot().resolve(t.module()).resolve("build.gradle");
        if (!Files.isRegularFile(module)) {
            out.add(ReleaseCheck.fail("Module", "This game has no " + t.module() + "/ module.",
                    "Games made with New Game have core, desktop and android modules."));
        } else {
            out.add(ReleaseCheck.pass("Module", t.module() + "/build.gradle"));
        }

        String version = version(in.repoRoot());
        Integer code = version == null ? null : versionCode(version);
        if (version == null) {
            out.add(ReleaseCheck.fail("Version", "No version = '...' in the root build.gradle.",
                    "Set version = 'MAJOR.MINOR.PATCH' in the allprojects block of build.gradle."));
        } else if (code == null) {
            out.add(ReleaseCheck.fail("Version", version + " is not MAJOR.MINOR.PATCH[-SUFFIX] with MINOR and PATCH "
                    + "below 100; the Android build rejects it.", "Change version in the root build.gradle."));
        } else if (t.release() && version.contains("-SNAPSHOT")) {
            out.add(ReleaseCheck.warn("Version", version + " (version code " + code + ") is a snapshot.",
                    "For a release, remove -SNAPSHOT from version in the root build.gradle (one version for all games)."));
        } else {
            out.add(ReleaseCheck.pass("Version", version + (t.android() ? " (version code " + code + ")" : "")));
        }

        if (t.android() && t.release()) {
            SigningPresence s = in.signing();
            if (s == null || s.definedKeys().isEmpty()) {
                out.add(ReleaseCheck.warn("Signing", "Not configured: signed with the debug key. Fine for testing, "
                        + "not for Google Play.", "Set ember.signing.storeFile, storePassword, keyAlias and keyPassword "
                        + "in ~/.gradle/gradle.properties (guide chapter 03, Android release)."));
            } else if (Boolean.FALSE.equals(s.storeFileExists())) {
                out.add(ReleaseCheck.fail("Signing", "The store file named by ember.signing.storeFile was not found.",
                        "Check the path in ~/.gradle/gradle.properties; a relative path is from the game's android/ "
                                + "folder."));
            } else if (!s.missingKeys().isEmpty()) {
                out.add(ReleaseCheck.warn("Signing", "Incomplete (missing " + String.join(", ", s.missingKeys())
                        + "): signed with the debug key. Fine for testing, not for Google Play.",
                        "Define all four ember.signing.* properties."));
            } else {
                out.add(ReleaseCheck.pass("Signing", "Upload key configured (store file found)."));
            }
        }

        BuildChecks.Result pre = in.prerequisites();
        if (pre != null) {
            for (String p : pre.problems()) {
                out.add(ReleaseCheck.fail("Prerequisites", p, null));
            }
            if (t.android()) {
                String sdk = pre.notes().stream().filter(n -> n.startsWith("Android SDK: ")
                        && !n.startsWith("Android SDK: unknown")).findFirst().orElse(null);
                if (sdk == null) {
                    String why = pre.notes().stream().filter(n -> n.contains("Android SDK")).findFirst()
                            .orElse("No Android SDK found.");
                    out.add(ReleaseCheck.fail("Android SDK", why.replaceFirst("^Warning: ", ""),
                            "Install the SDK with Android Studio, then set sdk.dir in local.properties."));
                } else {
                    out.add(ReleaseCheck.pass("Android SDK", sdk.substring("Android SDK: ".length())));
                }
            }
        }

        if (in.healthErrors() > 0) {
            out.add(ReleaseCheck.fail("Project Health", in.healthErrors() + " problem"
                    + (in.healthErrors() == 1 ? "" : "s") + " (missing IDs, files or regions would fail in the game).",
                    "Fix them in the Project Health panel."));
        } else {
            out.add(ReleaseCheck.pass("Project Health", "No problems."));
        }
        if (in.unsavedDocuments() > 0) {
            out.add(ReleaseCheck.warn("Unsaved", in.unsavedDocuments() + " open document"
                    + (in.unsavedDocuments() == 1 ? " has" : "s have") + " unsaved changes; the build uses the files "
                    + "on disk.", "Save with Ctrl+S, or build without them."));
        }
        GitState git = in.git() == null ? GitState.UNKNOWN : in.git();
        if (git.commit() == null) {
            out.add(ReleaseCheck.pass("Commit", "Unknown (not a git repository, or git is not installed)."));
        } else if (git.dirty()) {
            out.add(ReleaseCheck.warn("Commit", git.commit() + " with uncommitted changes; the release records that.",
                    "Commit first to tie the release to a commit."));
        } else {
            out.add(ReleaseCheck.pass("Commit", git.commit()));
        }
        if (t.desktop()) {
            out.add(ReleaseCheck.pass("Java runtime", "Each package downloads a Java runtime (about 200 MB) and "
                    + "takes minutes; the download is deleted afterwards to keep the project small."));
        }
        return out;
    }

    /** Whether no check failed. */
    public static boolean canBuild(List<ReleaseCheck> checks) {
        return checks.stream().noneMatch(c -> c.status() == ReleaseCheck.Status.FAIL);
    }

    /** The version from the root {@code build.gradle}, or null. */
    public static String version(Path repoRoot) {
        try {
            Matcher m = VERSION.matcher(Files.readString(repoRoot.resolve("build.gradle"), StandardCharsets.UTF_8));
            return m.find() ? m.group(1) : null;
        } catch (IOException e) {
            return null;
        }
    }

    /** The Android version code by the games' {@code emberVersionCode} rule (0.1.0 → 100), or null when rejected. */
    public static Integer versionCode(String version) {
        Matcher m = SEMVER.matcher(version);
        if (!m.matches()) {
            return null;
        }
        try {
            int major = Integer.parseInt(m.group(1));
            int minor = Integer.parseInt(m.group(2));
            int patch = Integer.parseInt(m.group(3));
            if (minor > 99 || patch > 99) {
                return null;
            }
            return major * 10000 + minor * 100 + patch;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
