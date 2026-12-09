package dev.ember2d.editor.input;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.input.TouchControlsConfig;
import dev.ember2d.input.TouchControlsPlacement;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Touch controls placed on the preview profiles and checked for fit (F-063). */
class TouchFitTest {

    static TouchControlsConfig config(TouchControlsConfig.Joystick j, TouchControlsConfig.AimStick aim,
            TouchControlsConfig.Button... buttons) {
        return new TouchControlsConfig(0.35f, j, null, List.of(buttons), aim);
    }

    @Test
    void placesWithTheRuntimesMathOnTheProfile() {
        TouchControlsConfig c = config(new TouchControlsConfig.Joystick("move", false, 96, 96, 56, 0.2f), null,
                new TouchControlsConfig.Button("pause", "II", 48, -48, 24));
        List<TouchControlsPlacement.Placed> placed = TouchFit.place(c, TouchProfile.PHONE_LANDSCAPE);
        assertThat(placed).hasSize(2);
        float d = 2.625f;
        assertThat(placed.get(0).x()).isEqualTo(100 + 96 * d);   // the notch inset on the left
        assertThat(placed.get(0).radius()).isEqualTo(56 * d);
        assertThat(placed.get(1).x()).isEqualTo(2400 - 48 * d);
        assertThat(placed.get(1).y()).isEqualTo(1080 - 48 * d);  // negative y: from the top
    }

    @Test
    void theShooterAndInputDemosFitEveryProfile() throws IOException {
        for (String demo : List.of("demo-shooter", "demo-input")) {
            TouchControlsConfig c = InputDocument.load(InputDocumentTest.DEMOS.resolve(demo + "/core/assets/input.json"))
                    .touchConfig();
            assertThat(c).as(demo).isNotNull();
            for (TouchProfile p : TouchProfile.ALL) {
                assertThat(TouchFit.problems(c, p)).as(demo + " " + p.name()).isEmpty();
            }
        }
    }

    @Test
    void offScreenOverlapAndTheMiddleAreReported() {
        TouchControlsConfig c = config(new TouchControlsConfig.Joystick("move", false, 20, 96, 56, 0.2f),
                new TouchControlsConfig.AimStick("aim", 120, 120, 56, 0.2f, null, 0.5f),
                new TouchControlsConfig.Button("jump", "A", 120, 120, 30));
        assertThat(TouchFit.problems(c, TouchProfile.SMALL_PHONE)).containsExactly(
                "Small phone: joystick is partly off the safe area",
                "Small phone: aim stick overlaps button 1 (jump)");
        TouchControlsConfig wide = config(new TouchControlsConfig.Joystick("move", false, 300, 96, 56, 0.2f),
                null);
        assertThat(TouchFit.problems(wide, TouchProfile.SMALL_PHONE)).containsExactly(
                "Small phone: joystick crosses the middle of the screen");
        assertThat(TouchFit.problems(wide, TouchProfile.TABLET)).isEmpty();
        assertThat(TouchFit.problems(null)).isEmpty();
    }
}
