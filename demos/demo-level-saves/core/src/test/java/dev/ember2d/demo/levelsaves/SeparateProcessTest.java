package dev.ember2d.demo.levelsaves;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.state.LevelRestore;
import dev.ember2d.kit.procgen.state.LevelState;
import dev.ember2d.save.SaveData;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** F-073 criterion 5: a save written by another JVM restores to the same level here. */
class SeparateProcessTest {

    @TempDir
    Path temp;

    @Test
    void aSaveFromAnotherProcessRestoresTheSameLevel() throws Exception {
        Path file = temp.resolve("save.json");
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        Process p = new ProcessBuilder(List.of(java, "-cp", System.getProperty("java.class.path"),
                SeparateProcessTest.class.getName(), file.toString()))
                .directory(new File(".")).redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(p.waitFor(60, TimeUnit.SECONDS)).isTrue();
        assertThat(p.exitValue()).as(out).isZero();

        SaveData save = SaveData.parse(Files.readString(file, StandardCharsets.UTF_8));
        LevelGenerator generator = Saves.original();
        Play play = Play.restore(generator, save);
        assertThat(play.outcome).isEqualTo(LevelRestore.Outcome.EXACT);
        LevelState state = save.get("level", LevelState.CODEC, null);
        assertThat(Saves.content(play.level))
                .isEqualTo(Saves.content(Saves.expected(generator, Levels.FIRST_SEED, state.changes())));
        assertThat(save.toJson()).as("this process writes the same save")
                .isEqualTo(Saves.scriptedSave(generator, Levels.FIRST_SEED, true).toJson());
    }

    /** The other process: plays the first level by script and writes the save to the file given. */
    public static void main(String[] args) throws Exception {
        SaveData save = Saves.scriptedSave(Saves.original(), Levels.FIRST_SEED, true);
        Files.writeString(Path.of(args[0]), save.toJson(), StandardCharsets.UTF_8);
    }
}
