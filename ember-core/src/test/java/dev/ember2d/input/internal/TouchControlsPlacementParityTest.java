package dev.ember2d.input.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import dev.ember2d.input.InputBindings;
import dev.ember2d.input.TouchControlsConfig;
import dev.ember2d.input.TouchControlsPlacement;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * F-063: the public {@link TouchControlsPlacement} (what the editor's preview draws) places every demo's touch
 * controls where the game's {@link TouchControls} puts them, on a notched phone screen.
 */
class TouchControlsPlacementParityTest {

    @Test
    void everyDemoConfigIsPlacedWhereTheGameDrawsIt() throws IOException {
        Path demos = Path.of("../demos").toAbsolutePath().normalize();
        List<Path> files;
        try (Stream<Path> s = Files.list(demos)) {
            files = s.map(d -> d.resolve("core/assets/input.json")).filter(Files::isRegularFile).sorted().toList();
        }
        int checked = 0;
        for (Path f : files) {
            TouchControlsConfig config = InputBindings.parse(new JsonReader().parse(Files.readString(f)), f.toString())
                    .touchControls();
            if (config == null) {
                continue;
            }
            TouchControls game = new TouchControls();
            game.configure(config, 2.625f);
            game.setScreen(2400f, 1080f);
            game.setInsets(100f, 20f, 30f, 10f);
            List<TouchControlsPlacement.Placed> placed = TouchControlsPlacement.place(config, null, 2400f, 1080f,
                    2.625f, 100f, 20f, 30f, 10f);
            int i = 0;
            if (game.hasStick()) {
                TouchControlsPlacement.Placed p = placed.get(i++);
                assertThat(p.name()).as(f.toString()).isEqualTo(game.stickName());
                assertThat(new float[] {p.x(), p.y(), p.radius()}).as(f + " stick")
                        .containsExactly(game.stickHomeX(), game.stickHomeY(), game.stickRadius());
            }
            if (game.hasAim()) {
                TouchControlsPlacement.Placed p = placed.get(i++);
                assertThat(new float[] {p.x(), p.y(), p.radius()}).as(f + " aim")
                        .containsExactly(game.aimBaseX(), game.aimBaseY(), game.aimRadius());
            }
            for (int b = 0; b < game.buttonCount(); b++) {
                TouchControlsPlacement.Placed p = placed.get(i++);
                assertThat(p.button()).isEqualTo(b);
                assertThat(new float[] {p.x(), p.y(), p.radius()}).as(f + " button " + b)
                        .containsExactly(game.buttonX(b), game.buttonY(b), game.buttonRadius(b));
            }
            assertThat(placed).as(f.toString()).hasSize(i);
            checked++;
        }
        assertThat(checked).as("demos with touch controls").isGreaterThanOrEqualTo(7);
    }
}
