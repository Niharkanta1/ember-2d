package dev.ember2d.editor.lighting;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.light.LightingSettings;
import dev.ember2d.light.LightingStats;
import org.junit.jupiter.api.Test;

/** The Lighting panel's text and the layers field (F-060). */
class LightingPanelTest {

    @Test
    void budgetsReadAsOneLine() {
        LightingStats s = new LightingStats();
        s.lights = 5;
        s.drawn = 4;
        s.shadowed = 4;
        s.culled = 1;
        s.drawCalls = 7;
        s.buildMillis = 1.234f;
        assertThat(LightingPanel.budgetLine(s, new LightingSettings()))
                .isEqualTo("lights 5, drawn 4 of 256, shadowed 4 of 32, culled 1, draw calls 7, 1.2 ms");
    }

    @Test
    void layersAreCommaSeparatedNamesWithoutBlanksOrRepeats() {
        assertThat(LightingPanel.parseLayers(" world, lighting ,,overlay, world ")).containsExactly("world", "lighting",
                "overlay");
        assertThat(LightingPanel.parseLayers(" , ")).isEmpty();
    }
}
