package dev.ember2d.demo.input;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import dev.ember2d.input.InputBindings;
import dev.ember2d.input.TouchControlsConfig;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The demo's input.json, headless (F-063): what the runtime reads from it and the bindings list the scene shows. */
class InputDemoTest {

    static InputBindings bindings() throws IOException {
        return InputBindings.parse(new JsonReader().parse(Files.readString(Path.of("assets/input.json"))),
                "input.json");
    }

    @Test
    void theFileHasWalkDashJumpAndAUiContext() throws IOException {
        InputBindings b = bindings();
        assertThat(b.contexts()).containsExactly("gameplay", "ui");
        assertThat(b.actions()).contains("jump", "dash", "quit", "ui_back", "ui_confirm");
        assertThat(b.actionInputs("dash")).containsExactly("L_SHIFT", "K", "PAD_X");
        assertThat(b.isAxis2D("move")).isTrue();
        assertThat(b.axisInputs("move", "up")).contains("W", "PAD_LSTICK_UP");
        assertThat(Files.readString(Path.of("assets/manifest.json"))).contains("\"input.json\"");
    }

    @Test
    void touchControlsAreAFloatingJoystickAndJumpAndDashButtons() throws IOException {
        TouchControlsConfig t = bindings().touchControls();
        assertThat(t.joystick().axis()).isEqualTo("move");
        assertThat(t.joystick().floating()).isTrue();
        assertThat(t.buttons()).extracting(TouchControlsConfig.Button::action).containsExactly("jump", "dash");
        assertThat(t.aimStick()).isNull();
    }

    @Test
    void theListShowsEachActionsBindingsAndTheMoveKeys() throws IOException {
        InputBindings b = bindings();
        String text = MainScene.describe(new MainScene.Bindings() {
            @Override
            public List<String> action(String action) {
                return b.actionInputs(action);
            }

            @Override
            public List<String> axis(String axis, String direction) {
                return b.axisInputs(axis, direction);
            }
        });
        assertThat(text).isEqualTo("jump  SPACE J PAD_A\ndash  L_SHIFT K PAD_X\nquit  ESCAPE BACK PAD_BACK\n"
                + "move  A D W S");
        assertThat(MainScene.line("x".repeat(50))).hasSize(38).endsWith("~");
    }
}
