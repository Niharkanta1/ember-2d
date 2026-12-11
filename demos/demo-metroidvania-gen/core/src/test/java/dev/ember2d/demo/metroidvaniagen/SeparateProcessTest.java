package dev.ember2d.demo.metroidvaniagen;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.kit.common.world.Gates;
import dev.ember2d.kit.common.world.WorldProgress;
import dev.ember2d.kit.procgen.build.Checksum;
import dev.ember2d.kit.procgen.state.LevelWorld;
import dev.ember2d.kit.procgen.world.GeneratedWorld;
import dev.ember2d.save.SaveData;
import dev.ember2d.save.WorldFlags;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** F-080 criterion 5: a run saved by another JVM continues here in the same world, with its progress and flags. */
class SeparateProcessTest {

    static final long SEED = 777L;

    @TempDir
    Path temp;

    @Test
    void aRunSavedByAnotherProcessContinuesInTheSameWorld() throws Exception {
        Path file = temp.resolve("save.json");
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        Process p = new ProcessBuilder(List.of(java, "-cp", System.getProperty("java.class.path"),
                SeparateProcessTest.class.getName(), file.toString()))
                .directory(new File(".")).redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(p.waitFor(60, TimeUnit.SECONDS)).isTrue();
        assertThat(p.exitValue()).as(out).isZero();

        SaveData slot = SaveData.parse(Files.readString(file, StandardCharsets.UTF_8));
        LevelWorld run = slot.get("run", LevelWorld.CODEC, null);
        assertThat(run.seed()).isEqualTo(SEED);
        GeneratedWorld world = GenWorlds.generate(run.seed());
        assertThat(run.progress().getString("checksum", "")).isEqualTo(Checksum.hex(world.checksum()));
        WorldProgress progress = run.progress().get("world", WorldProgress.CODEC, null);
        assertThat(world.world().room(progress.room())).isNotNull();
        WorldFlags flags = new WorldFlags(null);
        flags.load(run.progress().child("flags"));
        assertThat(flags.keys()).contains(GenWorlds.DOUBLE_JUMP);
        assertThat(run.seed("r03")).isEqualTo(new LevelWorld("rooms_world", SEED).seed("r03"));
        assertThat(slot.toJson()).as("this process writes the same save").isEqualTo(save(SEED).toJson());
    }

    /** A run after the first pickup: the room of the double jump, its position, and the flag. */
    static SaveData save(long seed) {
        GeneratedWorld world = GenWorlds.generate(seed);
        GenWalk.Step first = GenWalk.route(world).get(0);
        LevelWorld run = new LevelWorld("rooms_world", seed);
        run.progress().set("checksum", Checksum.hex(world.checksum()));
        WorldProgress progress = WorldProgress.CODEC.read(new SaveData().set("room", first.room())
                .set("x", first.x()).set("y", first.y()));
        run.progress().put("world", progress, WorldProgress.CODEC);
        WorldFlags flags = new WorldFlags(null);
        new Gates(flags).grant(first.grants());
        SaveData f = new SaveData();
        flags.save(f);
        run.progress().set("flags", f);
        return new SaveData().put("run", run, LevelWorld.CODEC);
    }

    /** The other process: generates the world and writes the save to the file given. */
    public static void main(String[] args) throws Exception {
        Files.writeString(Path.of(args[0]), save(SEED).toJson(), StandardCharsets.UTF_8);
    }
}
