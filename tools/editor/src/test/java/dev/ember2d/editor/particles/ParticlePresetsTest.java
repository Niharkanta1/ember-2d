package dev.ember2d.editor.particles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ParticlePresetsTest {

    @TempDir
    Path assets;

    @Test
    void everyPresetCopiesItsEffectAndImagesAndHasNoFindings() throws IOException {
        for (String preset : ParticlePresets.names()) {
            String name = preset.toLowerCase() + "-copy";
            Path effect = ParticlePresets.create(preset, name, assets);
            assertThat(effect).isEqualTo(assets.resolve("fx/" + name + ".p"));
            ParticleDocument doc = ParticleDocument.load(effect);
            assertThat(doc.saveText()).isEqualTo(ParticlePresets.text(preset));
            for (String image : doc.imageNames()) {
                assertThat(assets.resolve("fx/" + image)).isRegularFile();
            }
            assertThat(ParticleValidation.check(doc, effect.getParent(), 360f)).as(preset).isEmpty();
        }
    }

    @Test
    void aSecondEffectReusesTheSameImageAndExistingNamesAreRefused() throws IOException {
        ParticlePresets.create("Sparks", "embers", assets);
        ParticlePresets.create("Sparks", "embers2", assets);   // spark.png is the same: kept
        assertThat(ParticlePresets.nameProblem("embers", assets)).isEqualTo("fx/embers.p already exists.");
        assertThatThrownBy(() -> ParticlePresets.create("Sparks", "embers", assets))
                .isInstanceOf(IOException.class).hasMessageContaining("already exists");
        assertThat(ParticlePresets.nameProblem("Bad Name", assets)).startsWith("Use lower-case");
    }

    @Test
    void aDifferentImageWithTheSameNameRefusesTheCopyAndWritesNothing() throws IOException {
        Files.createDirectories(assets.resolve("fx"));
        Files.write(assets.resolve("fx/puff.png"), new byte[] {1, 2, 3});
        assertThatThrownBy(() -> ParticlePresets.create("Smoke", "chimney", assets))
                .isInstanceOf(IOException.class).hasMessageContaining("fx/puff.png already exists");
        assertThat(assets.resolve("fx/chimney.p")).doesNotExist();
        assertThat(Files.readAllBytes(assets.resolve("fx/puff.png"))).containsExactly(1, 2, 3);
    }
}
