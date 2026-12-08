package dev.ember2d.editor.particles;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.g2d.ParticleEmitter.GradientColorValue;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.Test;

class GradientEditTest {

    private static final GradientEdit.Gradient RED_TO_BLUE =
            new GradientEdit.Gradient(new float[] {0f, 1f}, new float[] {1f, 0f, 0f, 0f, 0f, 1f});

    @Test
    void addTakesTheColourAtThatTime() {
        GradientEdit.Gradient g = GradientEdit.add(RED_TO_BLUE, 0.5f);
        assertThat(g.timeline()).containsExactly(0f, 0.5f, 1f);
        assertThat(g.color(1)).containsExactly(0.5f, 0f, 0.5f);
        assertThat(GradientEdit.add(g, 0.5f)).isEqualTo(g);
    }

    @Test
    void recolorMoveAndRemove() {
        GradientEdit.Gradient g = GradientEdit.add(RED_TO_BLUE, 0.5f);
        g = GradientEdit.recolor(g, 1, 0f, 2f, 0f);
        assertThat(g.color(1)).containsExactly(0f, 1f, 0f);
        g = GradientEdit.move(g, 1, 0.9f);
        assertThat(g.timeline()[1]).isEqualTo(0.9f);
        assertThat(GradientEdit.move(g, 0, 0.5f)).isEqualTo(g);
        g = GradientEdit.remove(g, 1);
        assertThat(g).isEqualTo(RED_TO_BLUE);
        assertThat(GradientEdit.remove(g, 0)).isEqualTo(g);
    }

    @Test
    void colorAtMatchesLibgdx() {
        GradientEdit.Gradient g = GradientEdit.recolor(GradientEdit.add(RED_TO_BLUE, 0.3f), 1, 0f, 1f, 0f);
        GradientColorValue v = new GradientColorValue();
        v.setTimeline(g.timeline());
        v.setColors(g.rgb());
        for (float t = 0f; t <= 1f; t += 0.05f) {
            float[] expected = v.getColor(t);
            float[] actual = GradientEdit.colorAt(g, t);
            for (int c = 0; c < 3; c++) {
                assertThat(actual[c]).as("t=" + t).isCloseTo(expected[c], Offset.offset(1e-5f));
            }
        }
    }
}
