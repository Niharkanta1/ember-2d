package dev.ember2d.editor.particles;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.g2d.ParticleEmitter;
import com.badlogic.gdx.graphics.g2d.ParticleEmitter.GradientColorValue;
import com.badlogic.gdx.graphics.g2d.ParticleEmitter.IndependentScaledNumericValue;
import com.badlogic.gdx.graphics.g2d.ParticleEmitter.ParticleValue;
import com.badlogic.gdx.graphics.g2d.ParticleEmitter.RangedNumericValue;
import com.badlogic.gdx.graphics.g2d.ParticleEmitter.ScaledNumericValue;
import com.badlogic.gdx.graphics.g2d.ParticleEmitter.SpawnShapeValue;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ParticleValuesTest {

    @Test
    void everyStoredValueHasARowOfTheRightKind() {
        ParticleEmitter e = ParticleDocument.newEmitter("e", "dot.png");
        Set<ParticleValue> seen = new HashSet<>();
        for (ParticleValues.Row row : ParticleValues.rows()) {
            ParticleValue v = row.value().apply(e);
            assertThat(seen.add(v)).as(row.label()).isTrue();
            assertThat(ParticleValues.GROUPS).contains(row.group());
            switch (row.kind()) {
                case RANGED -> assertThat(v).isInstanceOf(RangedNumericValue.class);
                case SCALED -> assertThat(v).isInstanceOf(ScaledNumericValue.class);
                case INDEPENDENT_SCALED -> assertThat(v).isInstanceOf(IndependentScaledNumericValue.class);
                case GRADIENT -> assertThat(v).isInstanceOf(GradientColorValue.class);
                case SPAWN_SHAPE -> assertThat(v).isInstanceOf(SpawnShapeValue.class);
            }
        }
        assertThat(ParticleValues.rows()).hasSize(19);   // every value section of the .p file
        assertThat(ParticleValues.options()).hasSize(6);
    }

    @Test
    void settingEachRowChangesTheSavedTextAndSurvivesARoundTrip() throws IOException {
        for (ParticleValues.Row row : ParticleValues.rows()) {
            ParticleDocument doc = ParticleDocument.empty();
            doc.addEmitter("e", "dot.png");
            String before = doc.saveText();
            ParticleValue v = row.value().apply(doc.emitter(0));
            v.setActive(true);
            switch (row.kind()) {
                case RANGED -> ((RangedNumericValue) v).setLow(3f, 7f);
                case SCALED, INDEPENDENT_SCALED -> {
                    ScaledNumericValue s = (ScaledNumericValue) v;
                    s.setLow(1f, 2f);
                    s.setHigh(11f, 13f);
                    s.setRelative(!s.isRelative());
                    s.setTimeline(new float[] {0f, 0.5f, 1f});
                    s.setScaling(new float[] {0.2f, 1f, 0f});
                    if (s instanceof IndependentScaledNumericValue i) {
                        i.setIndependent(true);
                    }
                }
                case GRADIENT -> {
                    GradientColorValue g = (GradientColorValue) v;
                    g.setTimeline(new float[] {0f, 1f});
                    g.setColors(new float[] {1f, 0f, 0f, 0f, 0f, 1f});
                }
                case SPAWN_SHAPE -> {
                    SpawnShapeValue s = (SpawnShapeValue) v;
                    s.setShape(ParticleEmitter.SpawnShape.ellipse);
                    s.setEdges(true);
                    s.setSide(ParticleEmitter.SpawnEllipseSide.top);
                }
            }
            String after = doc.saveText();
            assertThat(after).as(row.label()).isNotEqualTo(before);
            assertThat(ParticleDocument.parse(after, row.label()).saveText()).as(row.label()).isEqualTo(after);
        }
    }

    @Test
    void eachOptionIsStored() throws IOException {
        for (ParticleValues.Option option : ParticleValues.options()) {
            ParticleDocument doc = ParticleDocument.empty();
            doc.addEmitter("e", "dot.png");
            boolean was = option.get().test(doc.emitter(0));
            option.set().accept(doc.emitter(0), !was);
            ParticleDocument again = ParticleDocument.parse(doc.saveText(), option.label());
            assertThat(option.get().test(again.emitter(0))).as(option.label()).isEqualTo(!was);
        }
    }
}
