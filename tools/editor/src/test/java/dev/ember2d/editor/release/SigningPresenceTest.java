package dev.ember2d.editor.release;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.editor.health.BuildChecks;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Signing keys by name only (F-066, decision 3A): dummy secret values must never come out. */
class SigningPresenceTest {

    static final String SECRET_PASSWORD = "s3cr3t-Pa55word-do-not-show";
    static final String SECRET_ALIAS = "alias-do-not-show";

    @TempDir
    Path temp;

    Path home() throws IOException {
        return Files.createDirectories(temp.resolve("gradle-home"));
    }

    Path repo() throws IOException {
        return Files.createDirectories(temp.resolve("repo"));
    }

    Path android() throws IOException {
        return Files.createDirectories(temp.resolve("repo/demos/g/android"));
    }

    @Test
    void allFourInTheUserHomeWithAnExistingStoreFile() throws IOException {
        Path store = Files.writeString(temp.resolve("upload.jks"), "key");
        Files.writeString(home().resolve("gradle.properties"), "ember.signing.storeFile=" + store.toString()
                .replace('\\', '/') + "\nember.signing.storePassword=" + SECRET_PASSWORD + "\nember.signing.keyAlias="
                + SECRET_ALIAS + "\nember.signing.keyPassword=" + SECRET_PASSWORD + "\n");
        SigningPresence s = SigningPresence.read(home(), repo(), android(), Map.of());
        assertThat(s.definedKeys()).containsExactlyInAnyOrderElementsOf(SigningPresence.KEYS);
        assertThat(s.storeFileExists()).isTrue();
        assertThat(s.complete()).isTrue();
        assertThat(s.toString()).doesNotContain(SECRET_PASSWORD, SECRET_ALIAS, store.toString(), "upload.jks");
        List<ReleaseCheck> checks = checks(s);
        assertThat(checks).filteredOn(c -> c.name().equals("Signing")).singleElement()
                .extracting(ReleaseCheck::status).isEqualTo(ReleaseCheck.Status.PASS);
        assertThat(checks.toString()).doesNotContain(SECRET_PASSWORD, SECRET_ALIAS, "upload.jks");
    }

    @Test
    void environmentBeatsFilesAndAnEmptyValueIsNotDefined() throws IOException {
        Files.writeString(home().resolve("gradle.properties"), "ember.signing.keyAlias=" + SECRET_ALIAS + "\n");
        Files.writeString(repo().resolve("gradle.properties"), "ember.signing.storePassword=" + SECRET_PASSWORD + "\n");
        SigningPresence s = SigningPresence.read(home(), repo(), android(),
                Map.of("ORG_GRADLE_PROJECT_ember.signing.keyAlias", "",
                        "ORG_GRADLE_PROJECT_ember.signing.storeFile", "missing/upload.jks"));
        assertThat(s.definedKeys()).containsExactlyInAnyOrder("storePassword", "storeFile");
        assertThat(s.storeFileExists()).isFalse();
        assertThat(s.missingKeys()).containsExactly("keyAlias", "keyPassword");
        assertThat(checks(s)).filteredOn(c -> c.name().equals("Signing")).singleElement().satisfies(c -> {
            assertThat(c.status()).isEqualTo(ReleaseCheck.Status.FAIL);
            assertThat(c.message()).doesNotContain("missing/upload.jks");
        });
    }

    @Test
    void aRelativeStoreFileIsFromTheAndroidFolderAndNoneDefinedWarns() throws IOException {
        Files.writeString(android().resolve("upload.jks"), "key");
        Files.writeString(repo().resolve("gradle.properties"), "ember.signing.storeFile=upload.jks\n");
        SigningPresence s = SigningPresence.read(home(), repo(), android(), Map.of());
        assertThat(s.storeFileExists()).isTrue();
        assertThat(checks(s)).filteredOn(c -> c.name().equals("Signing")).singleElement().satisfies(c -> {
            assertThat(c.status()).isEqualTo(ReleaseCheck.Status.WARN);
            assertThat(c.message()).contains("missing storePassword, keyAlias, keyPassword");
        });
        SigningPresence none = SigningPresence.read(home(), repo().resolve("nowhere"), android(), Map.of());
        assertThat(none.definedKeys()).isEmpty();
        assertThat(none.storeFileExists()).isNull();
        assertThat(checks(none)).filteredOn(c -> c.name().equals("Signing")).singleElement().satisfies(c -> {
            assertThat(c.status()).isEqualTo(ReleaseCheck.Status.WARN);
            assertThat(c.message()).contains("debug key");
        });
    }

    List<ReleaseCheck> checks(SigningPresence s) throws IOException {
        return ReleaseChecks.run(new ReleaseChecks.Inputs(repo(), android().getParent(), ReleaseTarget.ANDROID_BUNDLE,
                new BuildChecks.Result(List.of(), List.of()), 0, 0, GitState.UNKNOWN, s));
    }
}
