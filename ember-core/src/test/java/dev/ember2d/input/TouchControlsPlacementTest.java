package dev.ember2d.input;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Where the touch controls sit (F-063): dp from the safe area's edges, density, layout changes. */
class TouchControlsPlacementTest {

    static final TouchControlsConfig TWIN = new TouchControlsConfig(0.4f,
            new TouchControlsConfig.Joystick("move", false, 100f, 90f, 50f, 0.2f), null,
            List.of(new TouchControlsConfig.Button("jump", "A", 60f, 70f, 30f),
                    new TouchControlsConfig.Button("pause", "II", 40f, -40f, 20f)),
            new TouchControlsConfig.AimStick("aim", 150f, 110f, 52f, 0.15f, "fire", 0.5f));

    @Test
    void controlsAreMeasuredFromTheirEdgesInsideTheSafeArea() {
        // 2000x1000 screen, density 2, a 100 px notch on the left and 20 px at the bottom
        List<TouchControlsPlacement.Placed> placed = TouchControlsPlacement.place(TWIN, null, 2000f, 1000f, 2f,
                100f, 0f, 0f, 20f);

        assertThat(placed).extracting(TouchControlsPlacement.Placed::name)
                .containsExactly("joystick", "aimStick", "jump", "pause");
        TouchControlsPlacement.Placed stick = placed.get(0);
        assertThat(stick.x()).isEqualTo(100f + 100f * 2f);
        assertThat(stick.y()).isEqualTo(20f + 90f * 2f);
        assertThat(stick.radius()).isEqualTo(100f);
        assertThat(stick.button()).isEqualTo(-1);
        assertThat(placed.get(1).x()).isEqualTo(2000f - 150f * 2f);
        assertThat(placed.get(1).y()).isEqualTo(20f + 110f * 2f);
        TouchControlsPlacement.Placed jump = placed.get(2);
        assertThat(jump.x()).isEqualTo(2000f - 60f * 2f);
        assertThat(jump.y()).isEqualTo(20f + 70f * 2f);
        assertThat(jump.label()).isEqualTo("A");
        assertThat(jump.button()).isZero();
        assertThat(placed.get(3).y()).as("negative y: from the top").isEqualTo(1000f - 40f * 2f);
    }

    @Test
    void aPlayersLayoutMovesScalesAndHidesControls() {
        TouchLayout layout = TouchLayout.defaults().move("jump", 200f, 200f).scale("joystick", 1.5f)
                .setVisible("aimStick", false);
        List<TouchControlsPlacement.Placed> placed = TouchControlsPlacement.place(TWIN, layout, 1000f, 500f, 1f,
                0f, 0f, 0f, 0f);

        assertThat(placed).extracting(TouchControlsPlacement.Placed::name).containsExactly("joystick", "jump", "pause");
        assertThat(placed.get(0).radius()).isEqualTo(75f);
        assertThat(placed.get(1).x()).isEqualTo(800f);
        assertThat(placed.get(1).y()).isEqualTo(200f);
    }

    @Test
    void aDpadTakesTheStickPlaceAndNoConfigPlacesNothing() {
        TouchControlsConfig dpad = new TouchControlsConfig(0.4f, null,
                new TouchControlsConfig.Dpad("move", 96f, 96f, 60f, true), List.of());
        List<TouchControlsPlacement.Placed> placed = TouchControlsPlacement.place(dpad, null, 800f, 480f, 1.5f,
                0f, 0f, 0f, 0f);
        assertThat(placed).singleElement().satisfies(p -> {
            assertThat(p.name()).isEqualTo("dpad");
            assertThat(p.x()).isEqualTo(144f);
            assertThat(p.radius()).isEqualTo(90f);
        });
        assertThat(TouchControlsPlacement.place(null, null, 800f, 480f, 1f, 0f, 0f, 0f, 0f)).isEmpty();
        assertThat(TouchControlsPlacement.stickName(dpad)).isEqualTo("dpad");
        assertThat(TouchControlsPlacement.hasStick(TWIN)).isTrue();
    }

    @Test
    void theBindingNamesAreTheRuntimesOwn() {
        assertThat(InputBindings.inputNames()).contains("SPACE", "L_SHIFT", "MOUSE_LEFT", "TAP", "PAD_X",
                "PAD_LSTICK_UP").isSorted();
        assertThat(InputBindings.keyName(com.badlogic.gdx.Input.Keys.SPACE)).isEqualTo("SPACE");
        assertThat(InputBindings.keyName(com.badlogic.gdx.Input.Keys.SHIFT_LEFT)).isEqualTo("L_SHIFT");
        assertThat(InputBindings.keyName(-1)).isNull();
        assertThat(InputBindings.keyName(100_000)).isNull();
    }
}
