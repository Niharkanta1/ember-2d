package dev.ember2d.kit.procgen;

import dev.ember2d.core.PublicApi;
import dev.ember2d.kit.procgen.grid.CellKinds;
import dev.ember2d.kit.procgen.grid.IntGrid;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Colour grids of generated levels for minimaps (F-081): one RGBA8888 value per grid cell, row 0 at the bottom,
 * 0 for cells not drawn. Hand the result to kit-common's {@code MinimapData.ofColours(colours, level.grid().width(),
 * level.grid().height(), cellWidth, cellHeight)}; kit-common does not know kit-procgen, so the grid travels as a plain
 * array.
 */
@PublicApi
public final class MinimapGrids {

    private MinimapGrids() {
    }

    /**
     * Default colours by kind name: {@code wall} dark, {@code floor}, {@code door} and {@code corridor} light,
     * {@code water} blue, {@code platform} like floor; {@code empty} and other kinds are not drawn.
     */
    public static Map<String, Integer> defaults() {
        Map<String, Integer> m = new LinkedHashMap<>();
        m.put("wall", 0x3A3550FF);
        m.put("floor", 0xB8B0C8FF);
        m.put("corridor", 0xB8B0C8FF);
        m.put("door", 0xE09050FF);
        m.put("platform", 0xB8B0C8FF);
        m.put("water", 0x2050C0FF);
        return m;
    }

    /** The colour grid of a generated level, by cell kind name; kinds not in {@code colours} are not drawn. */
    public static int[] of(GeneratedLevel level, Map<String, Integer> colours) {
        Objects.requireNonNull(level, "level");
        return of(level.grid(), level.kinds(), colours);
    }

    /** The colour grid of any level grid. */
    public static int[] of(IntGrid grid, CellKinds kinds, Map<String, Integer> colours) {
        Objects.requireNonNull(grid, "grid");
        Objects.requireNonNull(kinds, "kinds");
        Objects.requireNonNull(colours, "colours");
        int[] byKind = new int[kinds.size()];
        for (int k = 0; k < byKind.length; k++) {
            Integer c = colours.get(kinds.name(k));
            byKind[k] = c == null ? 0 : c;
        }
        int[] cells = grid.cells();
        int[] out = new int[cells.length];
        for (int i = 0; i < cells.length; i++) {
            int k = cells[i];
            out[i] = k >= 0 && k < byKind.length ? byKind[k] : 0;
        }
        return out;
    }
}
