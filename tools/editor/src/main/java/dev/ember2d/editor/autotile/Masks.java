package dev.ember2d.editor.autotile;

import java.util.TreeSet;

/**
 * The F-040 bitmask rules, as {@code TerrainPainter} applies them (its helpers are not public): {@code wang16} masks
 * are N 1, E 2, S 4, W 8 (0 to 15); {@code blob47} masks are N 1, NE 2, E 4, SE 8, S 16, SW 32, W 64, NW 128 with a
 * corner counted only when both its edges are set, which leaves 47 masks. {@code MasksTest} checks this copy against
 * the runtime parser.
 */
public final class Masks {

    public static final String WANG16 = "wang16";
    public static final String BLOB47 = "blob47";

    private Masks() {
    }

    /** The layout's masks in ascending order; empty for an unknown layout. */
    public static int[] of(String layout) {
        if (WANG16.equals(layout)) {
            int[] m = new int[16];
            for (int i = 0; i < 16; i++) {
                m[i] = i;
            }
            return m;
        }
        if (BLOB47.equals(layout)) {
            TreeSet<Integer> set = new TreeSet<>();
            for (int raw = 0; raw < 256; raw++) {
                set.add(reduce(raw));
            }
            return set.stream().mapToInt(Integer::intValue).toArray();
        }
        return new int[0];
    }

    /** Drops each corner bit whose two edges are not both set. */
    static int reduce(int m) {
        if ((m & 1) == 0 || (m & 4) == 0) {
            m &= ~2;
        }
        if ((m & 4) == 0 || (m & 16) == 0) {
            m &= ~8;
        }
        if ((m & 16) == 0 || (m & 64) == 0) {
            m &= ~32;
        }
        if ((m & 64) == 0 || (m & 1) == 0) {
            m &= ~128;
        }
        return m;
    }

    /**
     * The 3×3 neighbour picture of a mask: {@code [row from the top][column]}, true where the cell is the same
     * terrain; the centre is always true.
     */
    static boolean[][] picture(String layout, int mask) {
        boolean[][] p = new boolean[3][3];
        p[1][1] = true;
        if (WANG16.equals(layout)) {
            p[0][1] = (mask & 1) != 0;
            p[1][2] = (mask & 2) != 0;
            p[2][1] = (mask & 4) != 0;
            p[1][0] = (mask & 8) != 0;
        } else {
            p[0][1] = (mask & 1) != 0;
            p[0][2] = (mask & 2) != 0;
            p[1][2] = (mask & 4) != 0;
            p[2][2] = (mask & 8) != 0;
            p[2][1] = (mask & 16) != 0;
            p[2][0] = (mask & 32) != 0;
            p[1][0] = (mask & 64) != 0;
            p[0][0] = (mask & 128) != 0;
        }
        return p;
    }
}
