package dev.ember2d.editor.autotile;

import dev.ember2d.kit.procgen.RandomXS;
import dev.ember2d.kit.procgen.paint.TerrainPainter;

/**
 * The Autotile tab's test pad (F-057): a 16 × 10 terrain grid the user turns on and off, painted with the runtime's
 * {@link TerrainPainter#paint} and a fixed seed, so it shows what the game would paint.
 */
final class TestPad {

    static final int WIDTH = 16;
    static final int HEIGHT = 10;
    static final long SEED = 1L;

    private final boolean[] on = new boolean[WIDTH * HEIGHT];
    private int version;

    /** Starts with a block with a notch and a hole, so edges, corners and inner corners show. */
    TestPad() {
        for (int y = 2; y <= 7; y++) {
            for (int x = 3; x <= 12; x++) {
                on[y * WIDTH + x] = !(x == 7 && y == 4) && !(x >= 10 && y <= 3);
            }
        }
    }

    boolean on(int x, int y) {
        return x >= 0 && y >= 0 && x < WIDTH && y < HEIGHT && on[y * WIDTH + x];
    }

    /** Sets a cell (rows from the top); returns whether it changed. */
    boolean set(int x, int y, boolean value) {
        if (x < 0 || y < 0 || x >= WIDTH || y >= HEIGHT || on[y * WIDTH + x] == value) {
            return false;
        }
        on[y * WIDTH + x] = value;
        version++;
        return true;
    }

    void clear() {
        java.util.Arrays.fill(on, false);
        version++;
    }

    /** Grows with every change, so the view repaints only when needed. */
    int version() {
        return version;
    }

    /** The local tile id of every cell, rows from the top; -1 where the terrain is off. */
    int[] paint(TerrainPainter painter) {
        int[] terrain = new int[WIDTH * HEIGHT];
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                terrain[(HEIGHT - 1 - y) * WIDTH + x] = on[y * WIDTH + x] ? 1 : 0;
            }
        }
        int[] out = new int[WIDTH * HEIGHT];
        painter.paint(terrain, WIDTH, HEIGHT, 1, out, new RandomXS(SEED));
        int[] tiles = new int[WIDTH * HEIGHT];
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                tiles[y * WIDTH + x] = out[(HEIGHT - 1 - y) * WIDTH + x] - 1;
            }
        }
        return tiles;
    }
}
