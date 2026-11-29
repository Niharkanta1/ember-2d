package dev.ember2d.demo.rpg.spike;

/**
 * The S-05 lighting spike's prototype (spikes/S-05-lighting.md), kept in the demo for reference and comparison:
 * {@link SpikeLights} is the throwaway renderer the engine's lighting (F-031) was designed from, and {@link BenchScene}
 * measures it. Desktop dev runs only: {@code -Dspike.bench=1}, with {@code spike.hd}, {@code spike.lights},
 * {@code spike.shadowed}, {@code spike.boxes}, {@code spike.sprites}, {@code spike.normals}, {@code spike.scale},
 * {@code spike.twox} and {@code spike.lit} as in the spike report. The engine's own bench is
 * {@code bench.LightingBenchScene}.
 */
public final class SpikeBench {

    private SpikeBench() {
    }

    public static boolean requested() {
        return System.getProperty("spike.bench") != null;
    }

    public static boolean hd() {
        return Integer.parseInt(System.getProperty("spike.hd", "0").trim()) == 1;
    }
}
