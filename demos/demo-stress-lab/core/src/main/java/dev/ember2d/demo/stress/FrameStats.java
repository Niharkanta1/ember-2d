package dev.ember2d.demo.stress;


/**
 * Frame times over the last seconds (F-037): average, a percentile (the "1 % low" is the 99th percentile frame time)
 * and the worst. Preallocated: nothing is allocated per frame.
 */
final class FrameStats {

    private final float[] times;
    private final float[] sorted;
    private int next;
    private int size;

    FrameStats(int capacity) {
        times = new float[capacity];
        sorted = new float[capacity];
    }

    /** Records one frame's time in seconds. */
    void add(float seconds) {
        times[next] = seconds;
        next = (next + 1) % times.length;
        size = Math.min(size + 1, times.length);
    }

    void clear() {
        size = 0;
        next = 0;
    }

    /** How many of the latest frames fit in {@code seconds} (at least one when any). */
    private int window(float seconds) {
        float total = 0f;
        int n = 0;
        while (n < size) {
            int i = (next - 1 - n + times.length) % times.length;
            total += times[i];
            n++;
            if (total >= seconds - 1e-4f) {   // float sums of frame times land just under round numbers
                break;
            }
        }
        return n;
    }

    /** Frames per second over the window. */
    float fps(float seconds) {
        int n = window(seconds);
        float total = sum(n);
        return total <= 0f ? 0f : n / total;
    }

    /** Average frame time in milliseconds over the window. */
    float averageMs(float seconds) {
        int n = window(seconds);
        return n == 0 ? 0f : sum(n) / n * 1000f;
    }

    /** The given percentile (0..1) of frame times in milliseconds over the window; 0.99 is the "1 % low". */
    float percentileMs(float seconds, float percentile) {
        int n = window(seconds);
        if (n == 0) {
            return 0f;
        }
        for (int k = 0; k < n; k++) {
            sorted[k] = times[(next - 1 - k + times.length) % times.length];
        }
        int index = Math.max(0, Math.min(n - 1, (int) Math.ceil(percentile * n) - 1));
        return select(sorted, n, index) * 1000f;
    }

    /** The k-th smallest of a[0..n) by quickselect, in place (Arrays.sort can allocate for its merge buffer). */
    static float select(float[] a, int n, int k) {
        int lo = 0;
        int hi = n - 1;
        while (lo < hi) {
            float pivot = a[(lo + hi) >>> 1];
            int i = lo;
            int j = hi;
            while (i <= j) {
                while (a[i] < pivot) {
                    i++;
                }
                while (a[j] > pivot) {
                    j--;
                }
                if (i <= j) {
                    float t = a[i];
                    a[i] = a[j];
                    a[j] = t;
                    i++;
                    j--;
                }
            }
            if (k <= j) {
                hi = j;
            } else if (k >= i) {
                lo = i;
            } else {
                return a[k];
            }
        }
        return a[k];
    }

    /** The worst frame in milliseconds over the window. */
    float worstMs(float seconds) {
        int n = window(seconds);
        float worst = 0f;
        for (int k = 0; k < n; k++) {
            worst = Math.max(worst, times[(next - 1 - k + times.length) % times.length]);
        }
        return worst * 1000f;
    }

    private float sum(int n) {
        float total = 0f;
        for (int k = 0; k < n; k++) {
            total += times[(next - 1 - k + times.length) % times.length];
        }
        return total;
    }
}
