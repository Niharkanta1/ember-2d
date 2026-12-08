package dev.ember2d.editor.particles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.g2d.ParticleEffect;
import java.io.IOException;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ParticleDocumentTest {

    @TempDir
    Path temp;

    @Test
    void everyDemoAndPresetEffectRoundTripsThroughLibgdxSave() throws IOException {
        List<Path> files = ParticleTestSupport.allEffects();
        assertThat(files).hasSizeGreaterThanOrEqualTo(5);
        for (Path file : files) {
            ParticleDocument doc = ParticleDocument.load(file);
            String once = doc.saveText();
            String twice = ParticleDocument.parse(once, "again").saveText();
            assertThat(twice).as(file.toString()).isEqualTo(once);

            // libGDX's own loader reads what the editor writes, with the same emitters
            Path written = temp.resolve(file.getFileName());
            doc.save(written);
            ParticleEffect effect = new ParticleEffect();
            effect.loadEmitters(new FileHandle(written.toFile()));
            StringWriter out = new StringWriter();
            effect.save(out);
            assertThat(out.toString()).as(file.toString()).isEqualTo(once);
            assertThat(effect.getEmitters().size).isEqualTo(doc.size());
        }
    }

    @Test
    void addDuplicateRenameMoveAndRemoveEmitters() throws IOException {
        ParticleDocument doc = ParticleDocument.empty();
        assertThat(doc.addEmitter("sparks", "dot.png")).isZero();
        assertThat(doc.duplicate(0)).isEqualTo(1);
        assertThat(doc.emitterNames()).containsExactly("sparks", "sparks 2");
        doc.addEmitter("smoke", "puff.png");
        doc.rename(1, "smoke");   // taken: made unique
        assertThat(doc.emitterNames()).containsExactly("sparks", "smoke 2", "smoke");
        doc.move(2, 0);
        assertThat(doc.emitterNames()).containsExactly("smoke", "sparks", "smoke 2");
        doc.remove(1);
        assertThat(doc.emitterNames()).containsExactly("smoke", "smoke 2");
        assertThat(doc.imageNames()).containsExactly("puff.png", "dot.png");

        ParticleDocument again = ParticleDocument.parse(doc.saveText(), "test");
        assertThat(again.emitterNames()).containsExactly("smoke", "smoke 2");
        assertThat(again.emitter(0).getTransparency().getHighMax()).isEqualTo(1f);
        assertThat(again.saveText()).isEqualTo(doc.saveText());
    }

    @Test
    void anEmptyTextIsAnEmptyEffectAndBrokenTextNamesTheEmitter() throws IOException {
        assertThat(ParticleDocument.parse("", "empty.p").size()).isZero();
        String good = ParticleDocument.load(ParticleTestSupport.allEffects().get(0)).saveText();
        String broken = good.replaceFirst("max: \\d+", "max: lots");
        assertThatThrownBy(() -> ParticleDocument.parse(broken, "bad.p"))
                .isInstanceOf(IOException.class).hasMessageContaining("bad.p").hasMessageContaining("line 1");
    }

    @Test
    void saveReplacesTheFileAndLeavesNoTemporaryFile() throws IOException {
        Path file = temp.resolve("fx.p");
        Files.writeString(file, "old");
        ParticleDocument doc = ParticleDocument.empty();
        doc.addEmitter("a", "dot.png");
        doc.save(file);
        assertThat(Files.readString(file)).isEqualTo(doc.saveText());
        try (var list = Files.list(temp)) {
            assertThat(list.toList()).containsExactly(file);
        }
    }

    @Test
    void imageNameIsTheLastPathElementAsLibgdxLoadsIt() {
        assertThat(ParticleDocument.imageName("C:\\art\\fx\\dot.png")).isEqualTo("dot.png");
        assertThat(ParticleDocument.imageName("images/spark.png")).isEqualTo("spark.png");
        assertThat(ParticleDocument.imageName("dot.png")).isEqualTo("dot.png");
    }
}
