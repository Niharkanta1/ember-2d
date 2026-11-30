package dev.ember2d.demo.procgen;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.build.Checksum;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Stored checksums (F-040 acceptance 2, I-1270): the levels of fixed seeds must never change by accident, on any
 * JVM. {@code checksums.txt} lists "pipeline seed checksum"; the API 23 emulator showed the same checksums for the
 * demo's seed 7F3A21C9 (see the F-040 measured results).
 */
class ChecksumTest {

    static final long[] SEEDS = {0L, 1L, 2L, 3L, 0x7F3A21C9L};

    static List<String> compute() {
        LevelGenerator generator = Levels.generator(HeadlessAssets.create());
        List<String> out = new ArrayList<>();
        for (String pipeline : Levels.PIPELINES) {
            for (long seed : SEEDS) {
                out.add(pipeline + " " + seed + " " + Checksum.hex(generator.generate(pipeline, seed, null).checksum()));
            }
        }
        return out;
    }

    @Test
    void levelsOfFixedSeedsMatchTheStoredChecksums() throws IOException {
        List<String> stored;
        try (InputStream in = ChecksumTest.class.getResourceAsStream("/checksums.txt")) {
            stored = new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().filter(l -> !l.isBlank()
                    && !l.startsWith("#")).toList();
        }
        assertThat(compute()).as("regenerate checksums.txt only after a deliberate change to the generators or data")
                .containsExactlyElementsOf(stored);
    }

    public static void main(String[] args) {
        compute().forEach(System.out::println);
    }
}
