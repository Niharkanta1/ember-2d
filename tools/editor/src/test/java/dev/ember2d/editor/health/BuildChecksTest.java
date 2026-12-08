package dev.ember2d.editor.health;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Build prerequisites from files and environment values only (F-055). */
class BuildChecksTest {

    @TempDir
    Path dir;

    private final String java = File.separatorChar == '\\' ? "java.exe" : "java";

    @Test
    void aCompleteSetupHasNoProblems() throws IOException {
        Path root = Files.createDirectories(dir.resolve("project"));
        Files.writeString(root.resolve("gradlew"), "");
        Path jdk = Files.createDirectories(dir.resolve("jdk/bin"));
        Files.writeString(jdk.resolve(java), "");
        Path sdk = Files.createDirectories(dir.resolve("sdk/platforms"));
        Files.writeString(root.resolve("local.properties"),
                "sdk.dir=" + sdk.getParent().toString().replace("\\", "\\\\") + "\n");

        BuildChecks.Result r = BuildChecks.check(root, Map.of("JAVA_HOME", dir.resolve("jdk").toString()));

        assertThat(r.problems()).isEmpty();
        assertThat(r.notes()).anyMatch(n -> n.startsWith("Java: "))
                .anyMatch(n -> n.startsWith("Android SDK: ") && n.contains("local.properties"));
    }

    @Test
    void reportsWhatIsMissing() throws IOException {
        Path root = Files.createDirectories(dir.resolve("project"));

        BuildChecks.Result r = BuildChecks.check(root, Map.of("PATH", dir.toString()));

        assertThat(r.problems()).hasSize(2);
        assertThat(r.problems().get(0)).startsWith("No Gradle wrapper");
        assertThat(r.problems().get(1)).startsWith("Java not found");
        assertThat(r.notes()).singleElement().asString().startsWith("Warning: no Android SDK");
    }

    @Test
    void findsJavaOnThePathAndTheSdkFromTheEnvironment() throws IOException {
        Path root = Files.createDirectories(dir.resolve("project"));
        Files.writeString(root.resolve("gradlew.bat"), "");
        Path bin = Files.createDirectories(dir.resolve("jre/bin"));
        Files.writeString(bin.resolve(java), "");
        Path sdk = Files.createDirectories(dir.resolve("android"));

        BuildChecks.Result r = BuildChecks.check(root, Map.of("PATH", "nowhere" + File.pathSeparator + bin,
                "ANDROID_HOME", sdk.toString()));

        assertThat(r.problems()).isEmpty();
        assertThat(r.notes()).anyMatch(n -> n.equals("Java: " + dir.resolve("jre")
                + " (the build asks Gradle for a Java 21 toolchain)."))
                .anyMatch(n -> n.startsWith("Warning: the Android SDK from ANDROID_HOME"));
    }
}
