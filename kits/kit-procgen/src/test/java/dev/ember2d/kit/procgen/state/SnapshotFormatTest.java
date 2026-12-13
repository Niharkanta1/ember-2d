package dev.ember2d.kit.procgen.state;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.kit.procgen.GenParams;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.ProcgenFixtures;
import dev.ember2d.kit.procgen.ProcgenKit;
import dev.ember2d.kit.procgen.StepRegistry;
import dev.ember2d.save.SaveData;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * F-078 (I-1460, acceptance 4): snapshots of 256 x 256 levels stay in format version 1 (run-length text): the demo's
 * overworld saves are measured at about 200 KB, under the 256 KB limit, so the compact version 2 was not needed. A
 * 256 x 256 snapshot is written, read back equal, and encoded and decoded in measured time.
 */
class SnapshotFormatTest {

    @Test
    void a256CellSnapshotRoundTripsInFormatVersion1() {
        ProcgenFixtures.FakeAssets assets = new ProcgenFixtures.FakeAssets();
        StepRegistry steps = new StepRegistry();
        ProcgenKit.register(steps);
        assets.put("levelgen/big", """
                {"version": 1, "size": [256, 256], "kinds": ["empty", "floor", "wall"],
                 "steps": [{"step": "cave", "fill": 0.45, "smooth": 4, "minRegion": 30},
                           {"step": "tiles", "layer": "ground", "tiles": {"floor": [1, 2, 3], "wall": [4]}}]}
                """);
        GeneratedLevel level = new LevelGenerator(assets, steps).generate("levelgen/big", 5, null);
        LevelState state = LevelState.of(level, new GenParams()).keepSnapshot(level);
        long start = System.nanoTime();
        SaveData save = new SaveData();
        save.put("level", state, LevelState.CODEC);
        String json = save.toJson();
        long encoded = System.nanoTime() - start;
        start = System.nanoTime();
        LevelState back = SaveData.parse(json).get("level", LevelState.CODEC, null);
        long decoded = System.nanoTime() - start;
        System.out.printf(Locale.ROOT, "256 x 256 snapshot: %d KB, encode %.1f ms, decode %.1f ms%n",
                json.length() / 1024, encoded / 1e6, decoded / 1e6);
        assertThat(LevelState.VERSION).isEqualTo(1);
        assertThat(json).contains("\"v\": 1");
        LevelSnapshot s = back.snapshot();
        assertThat(s.grid().cells()).isEqualTo(level.grid().cells());
        assertThat(s.layers().find("ground").get(17, 200)).isEqualTo(level.layers().find("ground").get(17, 200));
        for (int y = 0; y < 256; y++) {
            for (int x = 0; x < 256; x++) {
                assertThat(s.layers().find("ground").get(x, y)).isEqualTo(level.layers().find("ground").get(x, y));
            }
        }
    }
}
