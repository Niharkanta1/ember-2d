package dev.ember2d.editor.release;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/**
 * Which Android upload-key properties Gradle will see (F-066, decision 3A), by name only. Gradle takes a project
 * property from the first of: an {@code ORG_GRADLE_PROJECT_<name>} environment variable, the Gradle user home's
 * {@code gradle.properties}, the project's {@code gradle.properties}. A key counts as defined when that first value is
 * not empty. No value is kept: the property files are read into a local {@link Properties} that is dropped before
 * this returns. The one value used is {@code ember.signing.storeFile}, a path, to see whether the file exists; it is
 * resolved against the game's {@code android/} folder as Gradle's {@code file()} does, and then dropped too.
 *
 * @param definedKeys the defined keys' short names ({@code storeFile}, {@code storePassword}, ...)
 * @param storeFileExists whether the store file exists, or null when {@code storeFile} is not defined
 */
public record SigningPresence(Set<String> definedKeys, Boolean storeFileExists) {

    public static final List<String> KEYS = List.of("storeFile", "storePassword", "keyAlias", "keyPassword");
    static final String PREFIX = "ember.signing.";

    public SigningPresence {
        definedKeys = Set.copyOf(definedKeys);
    }

    /** All four keys defined (and the store file found): Gradle signs with the upload key. */
    public boolean complete() {
        return definedKeys.containsAll(KEYS) && Boolean.TRUE.equals(storeFileExists);
    }

    /** The keys not defined, in {@link #KEYS} order. */
    public List<String> missingKeys() {
        List<String> out = new ArrayList<>();
        for (String k : KEYS) {
            if (!definedKeys.contains(k)) {
                out.add(k);
            }
        }
        return out;
    }

    /** The Gradle user home: {@code GRADLE_USER_HOME}, else {@code ~/.gradle}. */
    public static Path gradleUserHome(Map<String, String> env) {
        String home = env.get("GRADLE_USER_HOME");
        return home != null && !home.isBlank() ? Path.of(home) : Path.of(System.getProperty("user.home"), ".gradle");
    }

    /**
     * Reads which keys are defined.
     *
     * @param gradleUserHome the Gradle user home folder
     * @param repoRoot the repository root (its {@code gradle.properties})
     * @param androidDir the game's {@code android/} folder, for a relative store file
     * @param env the environment
     */
    public static SigningPresence read(Path gradleUserHome, Path repoRoot, Path androidDir, Map<String, String> env) {
        Properties user = load(gradleUserHome.resolve("gradle.properties"));
        Properties project = load(repoRoot.resolve("gradle.properties"));
        Set<String> defined = new LinkedHashSet<>();
        Boolean storeExists = null;
        for (String key : KEYS) {
            String name = PREFIX + key;
            String value = env.containsKey("ORG_GRADLE_PROJECT_" + name) ? env.get("ORG_GRADLE_PROJECT_" + name)
                    : user.containsKey(name) ? user.getProperty(name) : project.getProperty(name);
            if (value != null && !value.isEmpty()) {
                defined.add(key);
                if (key.equals("storeFile")) {
                    storeExists = storeFileExists(value, androidDir);
                }
            }
        }
        user.clear();
        project.clear();
        return new SigningPresence(defined, storeExists);
    }

    private static boolean storeFileExists(String path, Path androidDir) {
        try {
            Path p = Path.of(path);
            return Files.isRegularFile(p.isAbsolute() ? p : androidDir.resolve(p));
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static Properties load(Path file) {
        Properties p = new Properties();
        if (Files.isRegularFile(file)) {
            try (InputStream in = Files.newInputStream(file)) {
                p.load(in);
            } catch (IOException | IllegalArgumentException e) {
                p.clear();   // unreadable: as if absent (Gradle would fail on it with its own message)
            }
        }
        return p;
    }
}
