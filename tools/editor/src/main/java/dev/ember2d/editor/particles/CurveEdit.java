package dev.ember2d.editor.particles;

import java.util.Arrays;

/**
 * Edits a scaled value's curve (F-061): points on a 0–1 timeline with values 0–1, as libGDX stores them in
 * {@code timeline} and {@code scaling}. The first point stays at time 0 and at least one point remains; points stay in
 * time order.
 */
public final class CurveEdit {

    /** A curve: {@code timeline[i]} and {@code values[i]} form point i. */
    public record Curve(float[] timeline, float[] values) {
        public Curve {
            if (timeline.length != values.length || timeline.length == 0) {
                throw new IllegalArgumentException("A curve needs one value per time, and at least one point");
            }
            timeline = timeline.clone();
            values = values.clone();
        }

        public int size() {
            return timeline.length;
        }

        @Override
        public float[] timeline() {
            return timeline.clone();
        }

        @Override
        public float[] values() {
            return values.clone();
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Curve c && Arrays.equals(timeline, c.timeline) && Arrays.equals(values, c.values);
        }

        @Override
        public int hashCode() {
            return 31 * Arrays.hashCode(timeline) + Arrays.hashCode(values);
        }

        @Override
        public String toString() {
            return "Curve" + Arrays.toString(timeline) + Arrays.toString(values);
        }
    }

    private CurveEdit() {
    }

    /** Adds a point at time {@code t}; a point at the same time takes the new value. */
    public static Curve add(Curve c, float t, float v) {
        float time = clamp(t);
        float value = clamp(v);
        float[] times = c.timeline();
        float[] values = c.values();
        for (int i = 0; i < times.length; i++) {
            if (times[i] == time) {
                values[i] = value;
                return new Curve(times, values);
            }
        }
        int at = 0;
        while (at < times.length && times[at] < time) {
            at++;
        }
        float[] newTimes = new float[times.length + 1];
        float[] newValues = new float[values.length + 1];
        System.arraycopy(times, 0, newTimes, 0, at);
        System.arraycopy(values, 0, newValues, 0, at);
        newTimes[at] = time;
        newValues[at] = value;
        System.arraycopy(times, at, newTimes, at + 1, times.length - at);
        System.arraycopy(values, at, newValues, at + 1, values.length - at);
        if (newTimes[0] != 0f) {   // a point added before the first one becomes the start
            newTimes[0] = 0f;
        }
        return new Curve(newTimes, newValues);
    }

    /** Moves point {@code i}; the first point keeps time 0, others stay between their neighbours. */
    public static Curve move(Curve c, int i, float t, float v) {
        float[] times = c.timeline();
        float[] values = c.values();
        values[i] = clamp(v);
        if (i > 0) {
            float lo = times[i - 1];
            float hi = i + 1 < times.length ? times[i + 1] : 1f;
            times[i] = Math.max(lo, Math.min(hi, clamp(t)));
        }
        return new Curve(times, values);
    }

    /** Removes point {@code i}; the first point and the last remaining point cannot be removed. */
    public static Curve remove(Curve c, int i) {
        if (i <= 0 || c.size() <= 1 || i >= c.size()) {
            return c;
        }
        float[] times = c.timeline();
        float[] values = c.values();
        float[] newTimes = new float[times.length - 1];
        float[] newValues = new float[values.length - 1];
        System.arraycopy(times, 0, newTimes, 0, i);
        System.arraycopy(values, 0, newValues, 0, i);
        System.arraycopy(times, i + 1, newTimes, i, times.length - i - 1);
        System.arraycopy(values, i + 1, newValues, i, values.length - i - 1);
        return new Curve(newTimes, newValues);
    }

    /** The curve's value at time {@code t}, as {@code ScaledNumericValue.getScale} computes it. */
    public static float valueAt(Curve c, float t) {
        float[] times = c.timeline;
        float[] values = c.values;
        int end = -1;
        for (int i = 1; i < times.length; i++) {
            if (times[i] > t) {
                end = i;
                break;
            }
        }
        if (end == -1) {
            return values[times.length - 1];
        }
        int start = end - 1;
        float span = times[end] - times[start];
        float f = span <= 0f ? 0f : (t - times[start]) / span;
        return values[start] + (values[end] - values[start]) * f;
    }

    static float clamp(float x) {
        return Float.isNaN(x) ? 0f : Math.max(0f, Math.min(1f, x));
    }
}
