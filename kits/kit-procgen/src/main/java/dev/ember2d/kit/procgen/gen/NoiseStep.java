package dev.ember2d.kit.procgen.gen;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.GenContext;
import dev.ember2d.kit.procgen.Step;
import dev.ember2d.kit.procgen.grid.CellKinds;
import dev.ember2d.kit.procgen.grid.IntGrid;
import java.util.List;

/**
 * Noise terrain (F-040, step {@code noise}), two modes:
 * <ul>
 *   <li>{@code "mode": "height"} (default), for side-on surfaces:
 *       {@code {"step": "noise", "base": 0.35, "amplitude": 0.25, "scale": 12, "octaves": 3, "ground": "wall"}}:
 *       each column is {@code ground} up to a height of {@code base} plus noise times {@code amplitude} (fractions
 *       of the grid's height) and {@code air} (default {@code empty}) above ({@link #surfaceY} finds the
 *       surface);</li>
 *   <li>{@code "mode": "map"}, for overworlds: {@code "bands": [{"below": 0.35, "kind": "water"}, {"below": 0.7,
 *       "kind": "grass"}, {"below": 1.01, "kind": "hill"}]}: each cell takes the first band its noise is below.</li>
 * </ul>
 */
@PublicApi
public final class NoiseStep implements Step {

    @Override
    public void run(GenContext c) {
        JsonValue p = c.params();
        IntGrid g = c.grid();
        ValueNoise noise = new ValueNoise(c.rng().nextLong());
        float scale = p.getFloat("scale", 12f);
        int octaves = p.getInt("octaves", 3);
        if ("map".equals(p.getString("mode", "height"))) {
            JsonValue bands = p.get("bands");
            int n = bands.size;
            float[] below = new float[n];
            int[] kinds = new int[n];
            int i = 0;
            for (JsonValue b = bands.child; b != null; b = b.next, i++) {
                below[i] = b.getFloat("below");
                kinds[i] = c.kinds().id(b.getString("kind"));
            }
            for (int y = 0; y < g.height(); y++) {
                for (int x = 0; x < g.width(); x++) {
                    float v = noise.fractal(x, y, scale, octaves);
                    int k = kinds[n - 1];
                    for (int j = 0; j < n; j++) {
                        if (v < below[j]) {
                            k = kinds[j];
                            break;
                        }
                    }
                    g.set(x, y, k);
                }
            }
            return;
        }
        int ground = c.kind("ground", "wall");
        int air = c.kind("air", "empty");
        float base = p.getFloat("base", 0.35f);
        float amplitude = p.getFloat("amplitude", 0.25f);
        for (int x = 0; x < g.width(); x++) {
            float v = noise.fractal(x, 0.5f, scale, octaves) - 0.5f;
            int top = Math.max(1, Math.min(g.height() - 2, Math.round((base + v * 2f * amplitude) * g.height())));
            for (int y = 0; y < g.height(); y++) {
                g.set(x, y, y < top ? ground : air);
            }
        }
    }

    /** The first air cell above the ground in a column of a height-mode grid, or -1. */
    public static int surfaceY(IntGrid g, int x, int ground) {
        for (int y = 0; y < g.height(); y++) {
            if (g.get(x, y) != ground) {
                return y;
            }
        }
        return -1;
    }

    @Override
    public void validate(JsonValue p, CellKinds kinds, List<String> problems) {
        if ("map".equals(p.getString("mode", "height"))) {
            JsonValue bands = p.get("bands");
            if (bands == null || !bands.isArray() || bands.size == 0) {
                problems.add("map mode needs \"bands\": [{\"below\": 0.4, \"kind\": \"water\"}, ...]");
                return;
            }
            for (JsonValue b = bands.child; b != null; b = b.next) {
                kinds.id(b.getString("kind", "?"));
            }
        } else {
            kinds.id(p.getString("ground", "wall"));
            kinds.id(p.getString("air", "empty"));
        }
        if (p.getFloat("scale", 12f) <= 0f) {
            problems.add("scale: must be > 0");
        }
    }
}
