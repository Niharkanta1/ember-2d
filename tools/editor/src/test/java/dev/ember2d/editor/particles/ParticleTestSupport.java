package dev.ember2d.editor.particles;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

final class ParticleTestSupport {

    private ParticleTestSupport() {
    }

    static Path repoRoot() {
        Path p = Path.of("").toAbsolutePath();
        while (p != null && !Files.exists(p.resolve("settings.gradle"))) {
            p = p.getParent();
        }
        if (p == null) {
            throw new IllegalStateException("repository root not found");
        }
        return p;
    }

    /** Every {@code .p} file in the demos' assets and in the editor's presets. */
    static List<Path> allEffects() {
        Path root = repoRoot();
        Path presetDir = root.resolve("tools/editor/src/main/resources/dev/ember2d/editor/particles/presets");
        try (Stream<Path> demos = Files.walk(root.resolve("demos"));
             Stream<Path> presets = Files.isDirectory(presetDir) ? Files.walk(presetDir) : Stream.empty()) {
            return Stream.concat(demos, presets)
                    .filter(p -> p.toString().replace('\\', '/').contains("/assets/")
                            || p.toString().replace('\\', '/').contains("/particles/presets/"))
                    .filter(p -> !p.toString().replace('\\', '/').contains("/build/"))
                    .filter(p -> p.getFileName().toString().endsWith(".p"))
                    .sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
