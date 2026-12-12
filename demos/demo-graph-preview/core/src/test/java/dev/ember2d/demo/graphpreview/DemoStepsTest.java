package dev.ember2d.demo.graphpreview;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.assets.Assets;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.StepSetup;
import java.util.ServiceLoader;
import org.junit.jupiter.api.Test;

/** F-075: the game's own steps make both graphs, the same level for a seed, and are found as a StepSetup. */
class DemoStepsTest {

    @Test
    void bothGraphsMakeTheSameLevelForASeed() {
        Assets assets = HeadlessAssets.create();
        LevelGenerator generator = Levels.generator(assets);
        for (String id : Levels.GRAPHS) {
            for (long seed = 1; seed <= 5; seed++) {
                GeneratedLevel a = generator.generate(id, seed, null);
                GeneratedLevel b = Levels.generator(assets).generate(id, seed, null);
                assertThat(a.checksum()).as(id + " seed " + seed).isEqualTo(b.checksum());
            }
        }
        GeneratedLevel dungeon = generator.generate(Levels.GRAPHS[0], DemoGraphPreviewGame.FIRST_SEED, null);
        assertThat(dungeon.objects().count("pickup/heart")).as("lanterns").isPositive();
    }

    @Test
    void theEditorFindsTheStepsAsAServiceOnTheClasspath() {
        assertThat(ServiceLoader.load(StepSetup.class).stream().map(p -> p.type().getName()))
                .contains(DemoSteps.class.getName());
    }
}
