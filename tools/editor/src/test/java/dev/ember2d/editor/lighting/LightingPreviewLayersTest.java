package dev.ember2d.editor.lighting;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.render.RenderLayer;
import dev.ember2d.render.SortMode;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The lit preview's render layers (F-060, decision 3A) and which of them are lit. */
class LightingPreviewLayersTest {

    @Test
    void theCompositeLayerIsAddedLastWhenTheListLacksIt() {
        assertThat(LightingPreview.renderLayers(List.of("world", "overlay"), "lighting"))
                .extracting(RenderLayer::name).containsExactly("world", "overlay", "lighting");
        assertThat(LightingPreview.renderLayers(List.of("world", "lighting", "overlay"), "lighting"))
                .extracting(RenderLayer::sort).containsExactly(SortMode.Z, SortMode.NONE, SortMode.Z);
        assertThat(LightingPreview.renderLayers(List.of(), "lighting")).extracting(RenderLayer::name)
                .containsExactly("lighting");
    }

    @Test
    void layersBeforeTheCompositeAreLitAndUnknownLayersFallBackToWorld() {
        Map<String, Boolean> lit = LightingPreview.litLayers(
                LightingPreview.renderLayers(List.of("ground", "world", "lighting", "overlay"), "lighting"),
                "lighting");
        assertThat(lit).containsEntry("ground", true).containsEntry("world", true).containsEntry("lighting", false)
                .containsEntry("overlay", false).containsEntry(null, true);
        Map<String, Boolean> noWorld = LightingPreview.litLayers(
                LightingPreview.renderLayers(List.of("lighting", "fx"), "lighting"), "lighting");
        assertThat(noWorld).containsEntry(null, false);   // the first layer is the composite
    }
}
