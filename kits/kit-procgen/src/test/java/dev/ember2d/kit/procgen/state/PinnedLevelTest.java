package dev.ember2d.kit.procgen.state;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.ember2d.kit.procgen.GenParams;
import dev.ember2d.kit.procgen.GeneratedLevel;
import dev.ember2d.kit.procgen.ProcgenDataException;
import dev.ember2d.kit.procgen.build.PlacedObjects;
import org.junit.jupiter.api.Test;

/** F-076: pinned levels: the file format, loading with the changes applied, orphans after a graph change. */
class PinnedLevelTest {

    private final LevelStateTest fixture = new LevelStateTest();

    private PinnedLevel pinned() {
        GenParams params = new GenParams();
        params.values.put("rooms", "6");
        params.difficulty = 0.5f;
        PinnedLevel p = PinnedLevel.of("levelgen/g", 42L, params);
        LevelStateTest.someChanges(p.changes());
        return p;
    }

    @Test
    void theFileReadsBackTheSame() {
        PinnedLevel p = pinned();
        String text = p.toJson();
        assertThat(text).contains("\"source\": \"levelgen/g\"", "\"seed\": \"000000000000002a\"",
                "\"rooms\": \"6\"", "\"difficulty\": 0.5", "{\"layer\": \"ground\", \"x\": 1, \"y\": 1, \"gid\": 1}",
                "{\"id\": \"things/0\", \"removed\": true}", "\"Coin.value\": 2.5", "\"Chest.gold\": 0",
                "{\"id\": \"+1\", \"type\": \"bomb\", \"x\": 3.5, \"y\": 3.5, \"props\": {\"Bomb.fuse\": 3}}");
        PinnedLevel back = PinnedLevel.parse(text, "pinned.level.json");
        assertThat(back.toJson()).isEqualTo(text);
        assertThat(back.source()).isEqualTo("levelgen/g");
        assertThat(back.seed()).isEqualTo(42L);
        assertThat(back.params().values.get("rooms")).isEqualTo("6");
        assertThat(back.changeKeys()).containsExactly("tile:decor:0,0", "tile:ground:1,1", "object:things/0",
                "object:things/1", "object:things/3", "object:things/2", "object:+1");
        assertThat(back.describe("object:things/1")).isEqualTo("things/1: moved to 6.5,1.5");
        assertThat(back.describe("tile:decor:0,0")).isEqualTo("decor 0,0: cleared");

        // the level a game loads is the level with the changes, the same as a restored save with these changes
        GeneratedLevel loaded = back.generate(fixture.generator);
        GeneratedLevel generated = fixture.generator.generate("levelgen/g", 42L, p.params());
        LevelState state = LevelState.of(generated, p.params());
        LevelStateTest.someChanges(state.changes());
        GeneratedLevel restored = fixture.generator.restore(state).level();
        assertThat(LevelStateTest.fingerprint(loaded)).isEqualTo(LevelStateTest.fingerprint(restored));
        assertThat(loaded.checksum()).isNotEqualTo(generated.checksum());

        fixture.assets.put("levels/pinned", text);
        GeneratedLevel viaAsset = PinnedLevel.load(fixture.generator, fixture.assets, "levels/pinned");
        assertThat(viaAsset.checksum()).isEqualTo(loaded.checksum());
    }

    @Test
    void changesWithoutTargetsAreOrphansAndCanBeRemoved() {
        PinnedLevel p = pinned();
        p.changes().setTile("gone", 0, 0, 3);
        p.changes().setTile("ground", 30, 0, 3);
        p.changes().moveObject("things/9", 1f, 1f);
        GeneratedLevel generated = fixture.generator.generate("levelgen/g", 42L, p.params());
        assertThat(p.orphans(generated)).containsExactly("tile:gone:0,0", "tile:ground:30,0", "object:things/9");

        // the graph changes: no "things" node any more, so every change of its objects is an orphan
        fixture.assets.put("levelgen/g", LevelStateTest.graphJson("1")
                .replace("{\"id\": \"things\", \"type\": \"things\", \"in\": \"paint\"},", "")
                .replace("\"in\": \"things\"", "\"in\": \"paint\""));
        fixture.assets.generation++;
        GeneratedLevel changed = fixture.generator.generate("levelgen/g", 42L, p.params());
        assertThat(p.orphans(changed)).containsExactly("tile:gone:0,0", "tile:ground:30,0", "object:things/0",
                "object:things/1", "object:things/3", "object:things/2", "object:things/9");
        GeneratedLevel loaded = p.generate(fixture.generator);   // applies what still fits
        assertThat(loaded.layers().find("decor").get(0, 0)).isZero();
        assertThat(loaded.objects().all()).extracting(o -> o.type).containsExactly("bomb");
        PlacedObjects.PlacedObject bomb = loaded.objects().all().first();
        assertThat(bomb.properties.get("Bomb.fuse")).isEqualTo(3);

        assertThat(p.removeChange("object:things/9")).isTrue();
        assertThat(p.removeChange("tile:gone:0,0")).isTrue();
        assertThat(p.removeChange("tile:gone:0,0")).isFalse();
        assertThat(p.orphans(changed)).doesNotContain("object:things/9", "tile:gone:0,0");
    }

    @Test
    void badFilesListTheirProblems() {
        assertThatThrownBy(() -> PinnedLevel.parse("{\"version\": 2, \"seed\": \"xyz\", \"changes\": {\"tiles\": "
                + "[{\"layer\": \"a\"}], \"objects\": [{\"id\": \"+1\"}]}}", "bad.level.json"))
                .isInstanceOf(ProcgenDataException.class)
                .hasMessageContaining("bad.level.json").hasMessageContaining("version").hasMessageContaining("source")
                .hasMessageContaining("seed").hasMessageContaining("tiles[0]").hasMessageContaining("type");
        assertThatThrownBy(() -> PinnedLevel.of("", 1L, null)).isInstanceOf(IllegalArgumentException.class);
    }
}
