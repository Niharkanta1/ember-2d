package dev.ember2d.demo.levelgraphs;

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
 * Stored checksums (F-072, I-1401): the levels of fixed seeds must never change by accident, on any JVM.
 * {@code checksums.txt} lists "id seed checksum" for the three graphs and demo-procgen's four pipelines; the pipeline
 * lines are demo-procgen's stored checksums unchanged, and the converted dungeon graph has the dungeon's checksums.
 */
class ChecksumTest {

    static final long[] SEEDS = {0L, 1L, 2L, 3L, 0x7F3A21C9L};

    static List<String> compute() {
        LevelGenerator generator = Levels.generator(HeadlessAssets.create());
        List<String> out = new ArrayList<>();
        for (String[] ids : new String[][] {Levels.PIPELINES, Levels.GRAPHS}) {
            for (String id : ids) {
                for (long seed : SEEDS) {
                    out.add(id + " " + seed + " " + Checksum.hex(generator.generate(id, seed, null).checksum()));
                }
            }
        }
        return out;
    }

    static List<String> stored(String resource) throws IOException {
        try (InputStream in = ChecksumTest.class.getResourceAsStream(resource)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().filter(l -> !l.isBlank()
                    && !l.startsWith("#")).toList();
        }
    }

    @Test
    void levelsOfFixedSeedsMatchTheStoredChecksums() throws IOException {
        assertThat(compute()).as("regenerate checksums.txt only after a deliberate change to the generators or data")
                .containsExactlyElementsOf(stored("/checksums.txt"));
    }

    @Test
    void theConvertedDungeonHasTheDungeonPipelinesChecksums() throws IOException {
        List<String> lines = stored("/checksums.txt");
        List<String> pipeline = lines.stream().filter(l -> l.startsWith("levelgen/dungeon "))
                .map(l -> l.substring("levelgen/dungeon ".length())).toList();
        List<String> graph = lines.stream().filter(l -> l.startsWith("levelgen/dungeon_graph "))
                .map(l -> l.substring("levelgen/dungeon_graph ".length())).toList();
        assertThat(graph).hasSize(SEEDS.length).isEqualTo(pipeline);
    }

    public static void main(String[] args) {
        compute().forEach(System.out::println);
    }
}
