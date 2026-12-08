package dev.ember2d.editor.map;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** The Map tab's side panel can be resized but never squeezes the canvas or itself away. */
class MapSidePanelTest {

    @Test
    void theSidePanelWidthIsClampedToTheRoomThereIs() {
        assertThat(MapEditorPanel.sideWidth(500f, 1600f)).isEqualTo(500f);
        assertThat(MapEditorPanel.sideWidth(1500f, 1600f)).as("the canvas keeps its minimum")
                .isEqualTo(1600f - MapEditorPanel.CANVAS_MIN - 6f);
        assertThat(MapEditorPanel.sideWidth(50f, 1600f)).isEqualTo(MapEditorPanel.SIDE_MIN);
        assertThat(MapEditorPanel.sideWidth(330f, 300f)).as("a narrow window: the side panel wins")
                .isEqualTo(MapEditorPanel.SIDE_MIN);
    }
}
