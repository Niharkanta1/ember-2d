package dev.ember2d.demo.levelsaves;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.kit.procgen.GenParams;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.build.Checksum;
import dev.ember2d.kit.procgen.state.LevelRestore;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Stored checksums (F-073): for fixed seeds, the generated dungeon and the restored level after the scripted play,
 * the values the emulator run logs. After a deliberate change: {@code gradlew :demos:demo-level-saves:core:checksums}.
 */
class ChecksumTest {

    static final long[] SEEDS = {0L, 1L, 2L, 42L, Levels.FIRST_SEED};
    static final Path STORED = Path.of("src/test/resources/checksums.txt");

    static List<String> lines() {
        LevelGenerator generator = Saves.original();
        List<String> out = new ArrayList<>();
        for (long seed : SEEDS) {
            String generated = Checksum.hex(generator.generate(Levels.GRAPH, seed, new GenParams()).checksum());
            Play play = Play.restore(generator, Saves.scriptedSave(generator, seed, false));
            if (play.outcome != LevelRestore.Outcome.EXACT) {
                throw new IllegalStateException("seed " + seed + " restored " + play.outcome);
            }
            out.add(Long.toHexString(seed).toUpperCase(java.util.Locale.ROOT) + " generated " + generated
                    + " restored " + Checksum.hex(play.level.checksum()));
        }
        return out;
    }

    @Test
    void storedChecksumsStillMatch() throws IOException {
        assertThat(lines()).containsExactlyElementsOf(Files.readAllLines(STORED));
    }

    public static void main(String[] args) {
        lines().forEach(System.out::println);
    }
}
