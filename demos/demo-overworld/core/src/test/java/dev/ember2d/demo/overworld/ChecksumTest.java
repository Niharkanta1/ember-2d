package dev.ember2d.demo.overworld;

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
 * Stored checksums (F-078, I-1461): the levels of fixed seeds must never change by accident, on any JVM or device.
 * {@code checksums.txt} lists "id seed checksum" for the overworld; the scripted Android run logs the first world's
 * checksum, which must be the line of seed 11.
 */
class ChecksumTest {

    static final long[] SEEDS = {0L, 1L, 2L, 3L, Levels.FIRST_SEED};

    static List<String> compute() {
        LevelGenerator generator = Levels.generator(HeadlessAssets.create());
        List<String> out = new ArrayList<>();
        for (String id : new String[] {Levels.OVERWORLD}) {
            for (long seed : SEEDS) {
                out.add(id + " " + seed + " " + Checksum.hex(generator.generate(id, seed, null).checksum()));
            }
        }
        return out;
    }

    static List<String> stored() throws IOException {
        try (InputStream in = ChecksumTest.class.getResourceAsStream("/checksums.txt")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().filter(l -> !l.isBlank()
                    && !l.startsWith("#")).toList();
        }
    }

    @Test
    void levelsOfFixedSeedsMatchTheStoredChecksums() throws IOException {
        assertThat(compute()).as("regenerate checksums.txt only after a deliberate change to the generators or data")
                .containsExactlyElementsOf(stored());
    }

    public static void main(String[] args) {
        compute().forEach(System.out::println);
    }
}
