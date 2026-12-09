package dev.ember2d.demo.levelsaves;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.kit.procgen.GenParams;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.LevelGenerator;
import dev.ember2d.kit.procgen.state.LevelRestore;
import dev.ember2d.kit.procgen.state.LevelState;
import dev.ember2d.save.SaveData;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** F-073 criteria 2 to 4: restores of the demo's dungeon, unchanged and after the room set changed. */
class RestoreTest {

    static final int SEEDS = 200;

    @Test
    void twoHundredSeedsWithTwentyRandomChangesRestoreExactly() {
        LevelGenerator generator = Saves.original();
        int retried = 0;
        for (long seed = 0; seed < SEEDS; seed++) {
            GeneratedLevel level = generator.generate(Levels.GRAPH, seed, new GenParams());
            retried += level.attempts() > 1 ? 1 : 0;
            LevelState state = LevelState.of(level, new GenParams());
            Saves.randomChanges(level, state.changes(), new Random(seed), 20);
            SaveData save = new SaveData();
            save.put("level", state, LevelState.CODEC);
            String json = save.toJson();
            LevelState back = SaveData.parse(json).get("level", LevelState.CODEC, null);
            SaveData again = new SaveData();
            again.put("level", back, LevelState.CODEC);
            assertThat(again.toJson()).as("seed %d: read and written again", seed).isEqualTo(json);

            LevelRestore r = generator.restore(back);
            assertThat(r.outcome()).as("seed %d", seed).isEqualTo(LevelRestore.Outcome.EXACT);
            assertThat(r.level().attempts()).as("seed %d: no failed attempt again", seed).isEqualTo(1);
            assertThat(Saves.content(r.level())).as("seed %d", seed)
                    .isEqualTo(Saves.content(Saves.expected(generator, seed, state.changes())));
        }
        assertThat(retried).as("seeds whose level needed more than one attempt").isPositive();
    }

    @Test
    void thePlayedLevelComesBackWithTheHeroAndTheGold() {
        LevelGenerator generator = Saves.original();
        SaveData save = Saves.scriptedSave(generator, Levels.FIRST_SEED, false);
        Play play = Play.restore(generator, save);
        assertThat(play.outcome).isEqualTo(LevelRestore.Outcome.EXACT);
        assertThat(play.gold).isEqualTo(save.getInt("gold", -1)).isGreaterThanOrEqualTo(3 + 20);
        assertThat(play.heroX).isEqualTo(save.getInt("heroX", -1));
        LevelState state = save.get("level", LevelState.CODEC, null);
        assertThat(Saves.content(play.level))
                .isEqualTo(Saves.content(Saves.expected(generator, Levels.FIRST_SEED, state.changes())));
        assertThat(play.level.objects().count(Play.CHEST)).isBetween(2, 3);
        for (var o : play.level.objects().all()) {
            if (Play.CHEST.equals(o.type)) {
                assertThat(o.properties.get(Play.OPEN)).isEqualTo(true);
            }
        }
        // the dug walls are floor now; playing on records more changes on the same state
        int before = play.state.changes().size();
        play.digAt(1, 1);
        assertThat(play.state.changes().size()).isGreaterThanOrEqualTo(before);
    }

    @Test
    void afterTheRoomSetChangedASnapshotRestoresTheSavedLevelAndWithoutOneTheGameIsTold() {
        LevelGenerator original = Saves.original();
        LevelGenerator changed = Saves.changed();
        int differ = 0;
        for (long seed = 0; seed < 50; seed++) {
            SaveData withSnapshot = Saves.scriptedSave(original, seed, true);
            SaveData recipeOnly = Saves.scriptedSave(original, seed, false);
            LevelState state = withSnapshot.get("level", LevelState.CODEC, null);
            String saved = Saves.content(Saves.expected(original, seed, state.changes()));

            Play snap = Play.restore(changed, withSnapshot);
            Play fresh = Play.restore(changed, recipeOnly);
            if (snap.outcome == LevelRestore.Outcome.EXACT) {
                // this seed's level is the same with the changed room set: nothing to tell
                assertThat(fresh.outcome).isEqualTo(LevelRestore.Outcome.EXACT);
                assertThat(Saves.content(snap.level)).isEqualTo(saved);
                continue;
            }
            differ++;
            assertThat(snap.outcome).as("seed %d", seed).isEqualTo(LevelRestore.Outcome.SNAPSHOT);
            assertThat(Saves.content(snap.level)).as("seed %d: the saved level, changes applied", seed)
                    .isEqualTo(saved);
            assertThat(snap.gold).isEqualTo(withSnapshot.getInt("gold", -1));
            assertThat(fresh.outcome).isEqualTo(LevelRestore.Outcome.DATA_CHANGED);
            assertThat(fresh.message).contains("changed");
            assertThat(fresh.gold).isZero();
            assertThat(fresh.state.changes().isEmpty()).isTrue();
            assertThat(Saves.content(fresh.level)).as("seed %d: a new level of the changed data", seed)
                    .isEqualTo(Saves.content(changed.generate(Levels.GRAPH, seed, new GenParams())));
            assertThat(fresh.state.hasSnapshot()).isFalse();
        }
        assertThat(differ).as("seeds whose level the changed room set changes").isGreaterThanOrEqualTo(45);
    }

    @Test
    void savesAreSmallAndSnapshotsMeasured() {
        LevelGenerator generator = Saves.original();
        int recipe = Saves.scriptedSave(generator, Levels.FIRST_SEED, false).toJson().length();
        int snapshot = Saves.scriptedSave(generator, Levels.FIRST_SEED, true).toJson().length();
        System.out.println("demo-level-saves: save " + recipe + " bytes, with snapshot " + snapshot + " bytes");
        for (long seed = 0; seed < 200; seed++) {   // warm up
            Play.restore(generator, Saves.scriptedSave(generator, seed, false));
        }
        long nanos = 0;
        for (long seed = 0; seed < 200; seed++) {
            SaveData save = Saves.scriptedSave(generator, seed, false);
            long start = System.nanoTime();
            Play.restore(generator, save);
            nanos += System.nanoTime() - start;
        }
        long generate = 0;
        for (long seed = 0; seed < 200; seed++) {
            long start = System.nanoTime();
            generator.generate(Levels.GRAPH, seed, new GenParams());
            generate += System.nanoTime() - start;
        }
        System.out.printf(java.util.Locale.ROOT, "demo-level-saves: restore %.3f ms, generate %.3f ms (mean of 200)%n",
                nanos / 200 / 1e6, generate / 200 / 1e6);
        assertThat(recipe).isLessThan(2_000);
        assertThat(snapshot).isGreaterThan(recipe).isLessThan(20_000);
    }
}
