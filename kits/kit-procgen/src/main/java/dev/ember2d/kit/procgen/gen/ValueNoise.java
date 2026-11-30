package dev.ember2d.kit.procgen.gen;

import dev.ember2d.core.PublicApi;

/**
 * Value noise (F-040): random values on an integer lattice (from a hash of the coordinates and a seed, integer
 * arithmetic) blended with a smooth curve, summed over octaves. 0 to 1; the same everywhere for the same seed.
 */
@PublicApi
public final class ValueNoise {

    private final long seed;

    public ValueNoise(long seed) {
        this.seed = seed;
    }

    /** The lattice value at an integer point, 0 to 1. */
    public float lattice(int x, int y) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (y * 0xC2B2AE3D27D4EB4FL);
        h = (h ^ (h >>> 33)) * 0xFF51AFD7ED558CCDL;
        h = (h ^ (h >>> 33)) * 0xC4CEB9FE1A85EC53L;
        h ^= h >>> 33;
        return (h >>> 40) * 0x1.0p-24f;
    }

    /** One octave at a point (lattice spacing 1). */
    public float sample(float x, float y) {
        int x0 = (int) Math.floor(x);
        int y0 = (int) Math.floor(y);
        float tx = smooth(x - x0);
        float ty = smooth(y - y0);
        float a = lattice(x0, y0);
        float b = lattice(x0 + 1, y0);
        float c = lattice(x0, y0 + 1);
        float d = lattice(x0 + 1, y0 + 1);
        float top = a + (b - a) * tx;
        float bottom = c + (d - c) * tx;
        return top + (bottom - top) * ty;
    }

    /** Octaves summed, each twice the frequency and half the weight; {@code scale} cells per lattice step. */
    public float fractal(float x, float y, float scale, int octaves) {
        float sum = 0f;
        float weight = 1f;
        float total = 0f;
        float f = 1f / scale;
        for (int o = 0; o < octaves; o++) {
            sum += sample(x * f, y * f + o * 31.7f) * weight;
            total += weight;
            weight *= 0.5f;
            f *= 2f;
        }
        return sum / total;
    }

    private static float smooth(float t) {
        return t * t * (3f - 2f * t);
    }
}
