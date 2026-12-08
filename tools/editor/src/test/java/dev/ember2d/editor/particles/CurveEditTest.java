package dev.ember2d.editor.particles;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.g2d.ParticleEmitter.ScaledNumericValue;
import org.junit.jupiter.api.Test;

class CurveEditTest {

    private static CurveEdit.Curve curve(float[] t, float[] v) {
        return new CurveEdit.Curve(t, v);
    }

    @Test
    void addKeepsTimeOrderAndReplacesAPointAtTheSameTime() {
        CurveEdit.Curve c = curve(new float[] {0f, 1f}, new float[] {1f, 0f});
        c = CurveEdit.add(c, 0.5f, 0.8f);
        assertThat(c.timeline()).containsExactly(0f, 0.5f, 1f);
        assertThat(c.values()).containsExactly(1f, 0.8f, 0f);
        c = CurveEdit.add(c, 0.5f, 0.3f);
        assertThat(c.values()).containsExactly(1f, 0.3f, 0f);
        c = CurveEdit.add(c, 2f, -1f);   // clamped to 0..1: replaces the point at 1
        assertThat(c.timeline()).containsExactly(0f, 0.5f, 1f);
        assertThat(c.values()).containsExactly(1f, 0.3f, 0f);
    }

    @Test
    void moveKeepsTheFirstAtZeroAndPointsBetweenNeighbours() {
        CurveEdit.Curve c = curve(new float[] {0f, 0.4f, 0.6f}, new float[] {0f, 0.5f, 1f});
        c = CurveEdit.move(c, 0, 0.3f, 0.9f);
        assertThat(c.timeline()[0]).isZero();
        assertThat(c.values()[0]).isEqualTo(0.9f);
        c = CurveEdit.move(c, 1, 0.9f, 2f);
        assertThat(c.timeline()[1]).isEqualTo(0.6f);   // not past the next point
        assertThat(c.values()[1]).isEqualTo(1f);
        c = CurveEdit.move(c, 2, 1.5f, 0f);
        assertThat(c.timeline()[2]).isEqualTo(1f);
    }

    @Test
    void removeNeverTakesTheFirstOrLastPoint() {
        CurveEdit.Curve c = curve(new float[] {0f, 0.5f}, new float[] {1f, 0f});
        assertThat(CurveEdit.remove(c, 0)).isEqualTo(c);
        CurveEdit.Curve one = CurveEdit.remove(c, 1);
        assertThat(one.size()).isEqualTo(1);
        assertThat(CurveEdit.remove(one, 0)).isEqualTo(one);
    }

    @Test
    void valueAtMatchesLibgdxGetScale() {
        CurveEdit.Curve c = curve(new float[] {0f, 0.25f, 1f}, new float[] {0f, 1f, 0.5f});
        ScaledNumericValue v = new ScaledNumericValue();
        v.setTimeline(c.timeline());
        v.setScaling(c.values());
        for (float t = 0f; t <= 1f; t += 0.05f) {
            assertThat(CurveEdit.valueAt(c, t)).as("t=" + t).isCloseTo(v.getScale(t),
                    org.assertj.core.data.Offset.offset(1e-5f));
        }
    }
}
