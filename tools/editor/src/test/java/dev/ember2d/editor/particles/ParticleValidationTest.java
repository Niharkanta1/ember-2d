package dev.ember2d.editor.particles;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.g2d.ParticleEmitter;
import com.badlogic.gdx.utils.Array;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ParticleValidationTest {

    @TempDir
    Path folder;

    private ParticleDocument doc;

    @BeforeEach
    void setUp() throws IOException {
        Files.write(folder.resolve("dot.png"), new byte[] {1});
        doc = ParticleDocument.empty();
        doc.addEmitter("sparks", "dot.png");
    }

    private List<String> messages() {
        return ParticleValidation.check(doc, folder, 180f).stream().map(f -> f.text("fx.test")).toList();
    }

    @Test
    void aNewEmitterHasNoFindings() {
        assertThat(messages()).isEmpty();
    }

    @Test
    void rule1MissingImageOrNone() {
        doc.emitter(0).setImagePaths(Array.with("C:\\art\\spark.png"));
        assertThat(messages()).singleElement().asString()
                .isEqualTo("Effect fx.test, emitter \"sparks\": image spark.png is missing from "
                        + folder.getFileName() + "/ (the runtime loads images next to the .p file)");
        doc.emitter(0).setImagePaths(new Array<>());
        assertThat(messages()).singleElement().asString().contains("no image");
    }

    @Test
    void rule2TransparencyZeroEverywhere() {
        doc.emitter(0).getTransparency().setHigh(0f);
        assertThat(messages()).singleElement().asString().contains("transparency is 0 everywhere");
        doc.emitter(0).getTransparency().setHigh(1f);
        doc.emitter(0).getTransparency().setScaling(new float[] {0f, 0f});
        assertThat(messages()).singleElement().asString().contains("transparency is 0 everywhere");
    }

    @Test
    void rule3WouldReachCountMax() {
        ParticleEmitter e = doc.emitter(0);
        e.getEmission().setHigh(200f);    // 200 per second, living up to 1 s, continuous: about 200
        assertThat(messages()).singleElement().asString()
                .contains("about 200 particles would be alive but Count max is 50");
        e.setContinuous(false);
        e.getDuration().setLow(100f);     // a 0.1 s burst: about 20
        assertThat(messages()).isEmpty();
    }

    @Test
    void rule4SizeAgainstTheGamesView() {
        doc.emitter(0).getXScale().setHigh(120f);
        assertThat(messages()).singleElement().asString()
                .contains("particles up to 120 px are over half the game's view height (180 px)");
        doc.emitter(0).getXScale().setHigh(0.5f);
        assertThat(messages()).singleElement().asString().contains("under one pixel");
        assertThat(ParticleValidation.check(doc, folder, 0f)).isEmpty();   // no game: not checked
    }

    @Test
    void rule5EmitsNothing() {
        doc.emitter(0).getEmission().setHigh(0f);
        assertThat(messages()).singleElement().asString().contains("emits nothing");
        doc.emitter(0).getEmission().setHigh(10f);
        doc.emitter(0).setMaxParticleCount(0);
        assertThat(messages()).singleElement().asString().contains("emits nothing");
    }

    @Test
    void rule6NoEmitters() {
        doc.remove(0);
        assertThat(messages()).containsExactly("Effect fx.test: the effect has no emitters; it draws nothing");
    }

    @Test
    void theDemosAndPresetsHaveNoFindings() throws IOException {
        for (Path file : ParticleTestSupport.allEffects()) {
            ParticleDocument d = ParticleDocument.load(file);
            assertThat(ParticleValidation.check(d, file.getParent(), 360f)).as(file.toString()).isEmpty();
        }
    }
}
