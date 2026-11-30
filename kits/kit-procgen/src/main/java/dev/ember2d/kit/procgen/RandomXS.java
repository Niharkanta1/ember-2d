package dev.ember2d.kit.procgen;

import dev.ember2d.core.PublicApi;

/**
 * The level generators' random numbers (F-040): xoroshiro128** by Blackman and Vigna, seeded through SplitMix64, in
 * integer arithmetic only, so a seed gives the same numbers on every JVM and on Android. Not thread-safe; use
 * {@link #split} for independent streams.
 */
@PublicApi
public final class RandomXS {

    private long s0;
    private long s1;

    /** Seeded through SplitMix64 (two outputs fill the state; never all zero). */
    public RandomXS(long seed) {
        long z = seed;
        z += 0x9E3779B97F4A7C15L;
        s0 = mix(z);
        z += 0x9E3779B97F4A7C15L;
        s1 = mix(z);
        if (s0 == 0L && s1 == 0L) {
            s1 = 1L;
        }
    }

    /** With the raw state (for reference values); not both 0. */
    public static RandomXS ofState(long s0, long s1) {
        if (s0 == 0L && s1 == 0L) {
            throw new IllegalArgumentException("xoroshiro128** needs a state that is not all zero");
        }
        RandomXS r = new RandomXS(0L);
        r.s0 = s0;
        r.s1 = s1;
        return r;
    }

    private static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    public long nextLong() {
        long a = s0;
        long b = s1;
        long result = Long.rotateLeft(a * 5L, 7) * 9L;
        b ^= a;
        s0 = Long.rotateLeft(a, 24) ^ b ^ (b << 16);
        s1 = Long.rotateLeft(b, 37);
        return result;
    }

    /** 0 (inclusive) to bound (exclusive), without bias. */
    public int nextInt(int bound) {
        if (bound <= 0) {
            throw new IllegalArgumentException("bound must be > 0 (was " + bound + ")");
        }
        long limit = (1L << 32) - ((1L << 32) % bound);
        while (true) {
            long r = nextLong() >>> 32;
            if (r < limit) {
                return (int) (r % bound);
            }
        }
    }

    /** min to max, both inclusive. */
    public int range(int min, int max) {
        return min + nextInt(max - min + 1);
    }

    /** 0 (inclusive) to 1 (exclusive), 24 bits. */
    public float nextFloat() {
        return (nextLong() >>> 40) * 0x1.0p-24f;
    }

    /** True with this chance (0 to 1). */
    public boolean chance(float probability) {
        return nextFloat() < probability;
    }

    public boolean nextBoolean() {
        return nextLong() < 0L;
    }

    /** An independent stream for a purpose: the same salt gives the same stream from the same state. */
    public RandomXS split(String salt) {
        long h = 0xCBF29CE484222325L;   // FNV-1a over the salt's chars
        for (int i = 0; i < salt.length(); i++) {
            h ^= salt.charAt(i);
            h *= 0x100000001B3L;
        }
        return new RandomXS(s0 ^ Long.rotateLeft(s1, 17) ^ h);
    }
}
