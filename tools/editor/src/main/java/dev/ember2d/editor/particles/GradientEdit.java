package dev.ember2d.editor.particles;

import java.util.Arrays;

/**
 * Edits a tint gradient (F-061): colour stops on a 0–1 timeline, stored by libGDX as {@code timeline} and
 * {@code colors} (three floats per stop). The first stop stays at time 0 and at least one stop remains.
 */
public final class GradientEdit {

    /** A gradient: stop i is {@code timeline[i]} with colour {@code rgb[3i..3i+2]}. */
    public record Gradient(float[] timeline, float[] rgb) {
        public Gradient {
            if (timeline.length == 0 || rgb.length != timeline.length * 3) {
                throw new IllegalArgumentException("A gradient needs three colour values per stop, and one stop");
            }
            timeline = timeline.clone();
            rgb = rgb.clone();
        }

        public int size() {
            return timeline.length;
        }

        @Override
        public float[] timeline() {
            return timeline.clone();
        }

        @Override
        public float[] rgb() {
            return rgb.clone();
        }

        public float[] color(int i) {
            return new float[] {rgb[i * 3], rgb[i * 3 + 1], rgb[i * 3 + 2]};
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Gradient g && Arrays.equals(timeline, g.timeline) && Arrays.equals(rgb, g.rgb);
        }

        @Override
        public int hashCode() {
            return 31 * Arrays.hashCode(timeline) + Arrays.hashCode(rgb);
        }
    }

    private GradientEdit() {
    }

    /** Adds a stop at {@code t} with the gradient's colour there; a stop at the same time is kept. */
    public static Gradient add(Gradient g, float t) {
        float time = CurveEdit.clamp(t);
        float[] times = g.timeline();
        for (float existing : times) {
            if (existing == time) {
                return g;
            }
        }
        float[] color = colorAt(g, time);
        int at = 0;
        while (at < times.length && times[at] < time) {
            at++;
        }
        float[] rgb = g.rgb();
        float[] newTimes = new float[times.length + 1];
        float[] newRgb = new float[rgb.length + 3];
        System.arraycopy(times, 0, newTimes, 0, at);
        System.arraycopy(rgb, 0, newRgb, 0, at * 3);
        newTimes[at] = time;
        System.arraycopy(color, 0, newRgb, at * 3, 3);
        System.arraycopy(times, at, newTimes, at + 1, times.length - at);
        System.arraycopy(rgb, at * 3, newRgb, at * 3 + 3, rgb.length - at * 3);
        newTimes[0] = 0f;
        return new Gradient(newTimes, newRgb);
    }

    /** Moves stop {@code i} in time; the first stays at 0, others stay between their neighbours. */
    public static Gradient move(Gradient g, int i, float t) {
        if (i <= 0) {
            return g;
        }
        float[] times = g.timeline();
        float lo = times[i - 1];
        float hi = i + 1 < times.length ? times[i + 1] : 1f;
        times[i] = Math.max(lo, Math.min(hi, CurveEdit.clamp(t)));
        return new Gradient(times, g.rgb());
    }

    /** Sets stop {@code i}'s colour (each channel 0–1). */
    public static Gradient recolor(Gradient g, int i, float r, float gr, float b) {
        float[] rgb = g.rgb();
        rgb[i * 3] = CurveEdit.clamp(r);
        rgb[i * 3 + 1] = CurveEdit.clamp(gr);
        rgb[i * 3 + 2] = CurveEdit.clamp(b);
        return new Gradient(g.timeline(), rgb);
    }

    /** Removes stop {@code i}; the first stop and the last remaining stop stay. */
    public static Gradient remove(Gradient g, int i) {
        if (i <= 0 || g.size() <= 1 || i >= g.size()) {
            return g;
        }
        float[] times = g.timeline();
        float[] rgb = g.rgb();
        float[] newTimes = new float[times.length - 1];
        float[] newRgb = new float[rgb.length - 3];
        System.arraycopy(times, 0, newTimes, 0, i);
        System.arraycopy(rgb, 0, newRgb, 0, i * 3);
        System.arraycopy(times, i + 1, newTimes, i, times.length - i - 1);
        System.arraycopy(rgb, i * 3 + 3, newRgb, i * 3, rgb.length - i * 3 - 3);
        return new Gradient(newTimes, newRgb);
    }

    /** The colour at time {@code t}, as {@code GradientColorValue.getColor} computes it. */
    public static float[] colorAt(Gradient g, float t) {
        float[] times = g.timeline;
        int start = 0;
        int end = -1;
        for (int i = 1; i < times.length; i++) {
            if (times[i] > t) {
                end = i;
                break;
            }
            start = i;
        }
        if (end == -1) {
            return g.color(times.length - 1);
        }
        float span = times[end] - times[start];
        float f = span <= 0f ? 0f : (t - times[start]) / span;
        float[] a = g.color(start);
        float[] b = g.color(end);
        return new float[] {a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f, a[2] + (b[2] - a[2]) * f};
    }
}
