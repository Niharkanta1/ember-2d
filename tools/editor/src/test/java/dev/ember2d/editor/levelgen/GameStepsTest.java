package dev.ember2d.editor.levelgen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.ember2d.kit.procgen.DevLevel;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** F-075: the game's steps come from its classpath; Play this seed passes the level as DevLevel properties. */
class GameStepsTest {

    @TempDir
    Path temp;

    @Test
    void loadsTheGamesStepSetupFromItsClasspath() throws IOException {
        try (GameSteps steps = GameSteps.load(Path.of(System.getProperty("ember.graphPreviewClasspathFile")))) {
            assertThat(steps.loaded()).isTrue();
            assertThat(steps.setups()).containsExactly("dev.ember2d.demo.graphpreview.DemoSteps");
            assertThat(steps.registry().has("lanterns")).isTrue();
            assertThat(steps.registry().info("lanterns")).isNotNull();
            assertThat(steps.registry().reach("jump")).isNotNull();
            assertThat(steps.registry()).as("a new registry each time").isNotSameAs(steps.registry());
        }
        assertThat(GameSteps.builtIn().loaded()).isFalse();
        assertThat(GameSteps.builtIn().registry().has("lanterns")).isFalse();
        assertThat(GameSteps.builtIn().registry().has("cave")).isTrue();
        Path empty = Files.writeString(temp.resolve("classpath.txt"), "", StandardCharsets.UTF_8);
        try (GameSteps none = GameSteps.load(empty)) {
            assertThat(none.setups()).isEmpty();
            assertThat(none.problem()).isNull();
        }
    }

    @Test
    void theInitScriptWritesTheCoreClasspath() {
        String script = GameSteps.initScript(":demos:demo-graph-preview:core", temp.resolve("cp.txt"));
        assertThat(script).contains("p.path == ':demos:demo-graph-preview:core'", "'" + GameSteps.TASK + "'",
                "runtimeClasspath", temp.resolve("cp.txt").toString().replace('\\', '/'));
        assertThatThrownBy(() -> GameSteps.initScript(":x'; evil", temp.resolve("cp.txt")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void playThisSeedSetsTheDevLevelPropertiesOnTheDesktopRun() throws IOException {
        Map<String, String> values = new LinkedHashMap<>();
        values.put("lanterns", "3");
        values.put("lakes", "0.600");
        DevLevel level = new DevLevel("levelgen/lantern_dungeon", -5L, values);
        Path script = PlaySeed.write(temp, ":demos:demo-graph-preview:desktop", level);
        String text = Files.readString(script, StandardCharsets.UTF_8);
        assertThat(text).contains("p.path == ':demos:demo-graph-preview:desktop'", "it.name == 'run'",
                "'" + DevLevel.GRAPH + "', 'levelgen/lantern_dungeon'", "'" + DevLevel.SEED + "', '-5'",
                "'" + DevLevel.PARAMS + "', 'lanterns=3;lakes=0.600'");
        DevLevel back = DevLevel.parse(Map.of(DevLevel.GRAPH, "levelgen/lantern_dungeon", DevLevel.SEED, "-5",
                DevLevel.PARAMS, "lanterns=3;lakes=0.600")::get);
        assertThat(back.values()).isEqualTo(values);
        assertThatThrownBy(() -> PlaySeed.initScript(":a:desktop", new DevLevel("bad'id", 1L, Map.of())))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
