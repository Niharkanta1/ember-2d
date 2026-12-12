package dev.ember2d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** F-075: the editor's "Play this seed" level: parsed from properties, applied once to that graph's generation. */
class DevLevelTest {

    private static final String GRAPH = "{\"version\": 1, \"size\": [24, 16], \"kinds\": [\"empty\", \"floor\", "
            + "\"wall\"], \"params\": [{\"name\": \"fill\", \"type\": \"float\", \"default\": 0.45, \"min\": 0.3, "
            + "\"max\": 0.6}], \"nodes\": [{\"id\": \"cave\", \"type\": \"cave\", \"fill\": {\"$\": \"fill\"}, "
            + "\"minRegion\": 0}, {\"id\": \"out\", \"type\": \"output\", \"in\": \"cave\"}]}";

    @AfterEach
    void clear() {
        System.clearProperty(DevLevel.GRAPH);
        System.clearProperty(DevLevel.SEED);
        System.clearProperty(DevLevel.PARAMS);
        DevLevel.reset();
    }

    @Test
    void parsesThePropertiesTheEditorSets() {
        Map<String, String> props = Map.of(DevLevel.GRAPH, "levelgen/cave", DevLevel.SEED, "0x7F3A21C9",
                DevLevel.PARAMS, "fill=0.5; rooms=7;");
        DevLevel d = DevLevel.parse(props::get);
        assertThat(d.id()).isEqualTo("levelgen/cave");
        assertThat(d.seed()).isEqualTo(0x7F3A21C9L);
        assertThat(d.values()).containsExactly(Map.entry("fill", "0.5"), Map.entry("rooms", "7"));
        assertThat(DevLevel.parse(Map.of(DevLevel.SEED, "1")::get)).isNull();
        assertThat(DevLevel.parse(Map.of(DevLevel.GRAPH, "g", DevLevel.SEED, "-12")::get).seed()).isEqualTo(-12L);
        assertThatThrownBy(() -> DevLevel.parse(Map.of(DevLevel.GRAPH, "g", DevLevel.SEED, "x")::get))
                .hasMessageContaining("not a number");
        assertThatThrownBy(() -> DevLevel.parse(Map.of(DevLevel.GRAPH, "g", DevLevel.PARAMS, "fill")::get))
                .hasMessageContaining("name=value");
        Map<String, String> values = new LinkedHashMap<>();
        values.put("fill", "0.5");
        values.put("rooms", "7");
        assertThat(DevLevel.format(values)).isEqualTo("fill=0.5;rooms=7");
        GenParams base = new GenParams();
        base.depth = 3;
        base.values.put("fill", "0.4");
        GenParams p = d.params(base);
        assertThat(p.depth).isEqualTo(3);
        assertThat(p.values.get("fill")).isEqualTo("0.5");
    }

    @Test
    void theFirstGenerationOfThatGraphUsesTheEditorsSeedOnce() {
        ProcgenFixtures.FakeAssets assets = new ProcgenFixtures.FakeAssets();
        assets.put("levelgen/cave", GRAPH);
        assets.put("levelgen/other", GRAPH);
        StepRegistry steps = new StepRegistry();
        ProcgenKit.register(steps);
        LevelGenerator generator = new LevelGenerator(assets, steps);
        GenParams wanted = new GenParams();
        wanted.values.put("fill", "0.55");
        long expected = generator.generate("levelgen/cave", 99L, wanted).checksum();

        System.setProperty(DevLevel.GRAPH, "levelgen/cave");
        System.setProperty(DevLevel.SEED, "99");
        System.setProperty(DevLevel.PARAMS, "fill=0.55");
        DevLevel.reset();
        long other = generator.generate("levelgen/other", 1L, null).checksum();
        assertThat(other).as("another graph is the game's own").isEqualTo(generator.generate("levelgen/other", 1L,
                null).checksum());
        GeneratedLevel first = generator.generate("levelgen/cave", 1L, null);
        assertThat(first.seed()).isEqualTo(99L);
        assertThat(first.checksum()).isEqualTo(expected);
        GeneratedLevel second = generator.generate("levelgen/cave", 1L, null);
        assertThat(second.seed()).as("only once: New seed is the game's again").isEqualTo(1L);
    }
}
