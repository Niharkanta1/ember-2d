package dev.ember2d.demo.bake;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.assets.Assets;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.state.LevelExport;
import dev.ember2d.kit.procgen.state.PinnedLevel;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.jupiter.api.Test;

/** F-076: the pinned level and the baked rooms the editor wrote load in the game. */
class BakeDemoTest {

    @Test
    void thePinnedLevelIsTheGraphsLevelWithTheDesignersChanges() {
        Assets assets = HeadlessAssets.create();
        LevelGenerator generator = Levels.generator(assets);
        PinnedLevel pinned = PinnedLevel.parse(assets.get(Levels.PINNED, JsonValue.class), Levels.PINNED);
        assertThat(pinned.source()).isEqualTo(Levels.GRAPH);
        GeneratedLevel generated = generator.generate(pinned.source(), pinned.seed(), pinned.params());
        assertThat(pinned.orphans(generated)).as("the graph has not changed since the level was pinned").isEmpty();
        GeneratedLevel loaded = PinnedLevel.load(generator, assets, Levels.PINNED);
        assertThat(loaded.checksum()).isNotEqualTo(generated.checksum());
        assertThat(loaded.objects().size()).isEqualTo(generated.objects().size() - 1 + 2);
        assertThat(loaded.objects().count("pickup/heart")).isEqualTo(generated.objects().count("pickup/heart") + 2);
        assertThat(PinnedLevel.load(Levels.generator(assets), assets, Levels.PINNED).checksum())
                .isEqualTo(loaded.checksum());
    }

    @Test
    void theBakedRoomsStitchTheSameWayForASeed() throws IOException {
        Assets assets = HeadlessAssets.create();
        for (long seed = 1; seed <= 5; seed++) {
            GeneratedLevel a = Levels.generator(assets).generate(Levels.BAKED_HALLS, seed, null);
            GeneratedLevel b = Levels.generator(assets).generate(Levels.BAKED_HALLS, seed, null);
            assertThat(a.checksum()).as("seed " + seed).isEqualTo(b.checksum());
        }
        Levels.generator(assets).generate(Levels.BAKED_HALLS, DemoBakeGame.BAKED_SEED, null);
        for (int k = 1; k <= 3; k++) {
            String text = Files.readString(HeadlessAssets.ASSETS.resolve("rooms/hall_room_" + k + ".tmx"),
                    StandardCharsets.UTF_8);
            assertThat(text).contains("name=\"" + LevelExport.SOURCE + "\" value=\"levelgen/hall_room\"",
                    "<objectgroup id=\"3\" name=\"connectors\">", "source=\"../maps/dungeon.tsx\"");
        }
    }
}
