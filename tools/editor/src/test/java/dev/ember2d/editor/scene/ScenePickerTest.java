package dev.ember2d.editor.scene;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Picking the entity under the cursor in the Scene View (F-050). */
class ScenePickerTest {

    @Test
    void theTopMostTargetWins() {
        List<ScenePicker.Target> targets = List.of(
                new ScenePicker.Target("back", 0f, 0f, 4f, 4f),
                new ScenePicker.Target("front", 1f, 1f, 2f, 2f));
        assertThat(ScenePicker.pick(targets, 2f, 2f)).isEqualTo("front");
        assertThat(ScenePicker.pick(targets, 0.5f, 0.5f)).isEqualTo("back");
    }

    @Test
    void markersArePickedByTheirScreenSizedBox() {
        // 14 px at 0.05 units per pixel is 0.7 units: the box spans 0.35 around the position
        ScenePicker.Target marker = ScenePicker.Target.marker("spawn", 10f, 10f, 14f * 0.05f);
        assertThat(ScenePicker.pick(List.of(marker), 10.3f, 9.7f)).isEqualTo("spawn");
        assertThat(ScenePicker.pick(List.of(marker), 10.4f, 10f)).isNull();
        // zoomed out (1 unit per pixel) the same marker covers 14 units
        ScenePicker.Target far = ScenePicker.Target.marker("spawn", 10f, 10f, 14f);
        assertThat(ScenePicker.pick(List.of(far), 16f, 4f)).isEqualTo("spawn");
    }

    @Test
    void emptySpaceSelectsNothing() {
        assertThat(ScenePicker.pick(List.of(new ScenePicker.Target("a", 0f, 0f, 1f, 1f)), 5f, 5f)).isNull();
        assertThat(ScenePicker.pick(List.of(), 0f, 0f)).isNull();
    }
}
