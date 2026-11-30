package dev.ember2d.kit.platformer;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.kit.procgen.grid.CellKinds;
import dev.ember2d.kit.procgen.grid.IntGrid;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Jump-aware reachability for generated platformer stages (F-040, I-1240). */
class JumpReachabilityTest {

    static final CellKinds KINDS = new CellKinds(List.of("empty", "floor", "wall", "platform"));

    /** Rows top first: '#' wall, '=' platform, '.' empty. */
    static IntGrid level(String... rows) {
        int h = rows.length;
        int w = rows[0].length();
        IntGrid g = new IntGrid(w, h);
        for (int row = 0; row < h; row++) {
            for (int x = 0; x < w; x++) {
                char c = rows[row].charAt(x);
                g.set(x, h - 1 - row, c == '#' ? 2 : c == '=' ? 3 : 0);
            }
        }
        return g;
    }

    final JumpReachability hero = new JumpReachability(3, 4, new String[] {"wall"}, new String[] {"platform"});

    int moves(IntGrid g, int fx, int fy, int tx, int ty) {
        int[] d = new int[g.width() * g.height()];
        hero.distances(g, KINDS, fx, fy, d);
        return d[ty * g.width() + tx];
    }

    @Test
    void gapsWithinTheJumpAreCrossedAndWiderOnesAreNot() {
        IntGrid narrow = level(
                "..............",
                "..............",
                "####...#######",
                "####...#######");
        assertThat(moves(narrow, 1, 2, 10, 2)).isPositive();
        IntGrid wide = level(
                "..............",
                "..............",
                "##.......#####",
                "##.......#####");
        assertThat(moves(wide, 0, 2, 12, 2)).as("7 cells: too wide").isEqualTo(-1);
    }

    @Test
    void ledgesUpToTheJumpHeightAreClimbedAndCeilingsBlock() {
        IntGrid ledge = level(
                "..........",
                "..........",
                "......####",
                "......####",
                "......####",
                "##########");
        assertThat(moves(ledge, 1, 1, 8, 4)).as("three up").isPositive();
        IntGrid tall = level(
                "..........",
                "......####",
                "......####",
                "......####",
                "......####",
                "##########");
        assertThat(moves(tall, 1, 1, 8, 5)).as("four up").isEqualTo(-1);
        IntGrid roofed = level(
                "##########",
                "..........",
                "......####",
                "......####",
                "......####",
                "##########");
        assertThat(moves(roofed, 1, 1, 8, 4)).as("no head room under the roof").isEqualTo(-1);
    }

    @Test
    void platformsAreJumpedThroughAndStoodOnAndFallsWork() {
        IntGrid g = level(
                "..........",
                "..........",
                "...====...",
                "..........",
                "##########");
        assertThat(moves(g, 0, 1, 4, 3)).as("up through the platform").isPositive();
        assertThat(moves(g, 4, 3, 9, 1)).as("walk off and fall").isPositive();
        int[] d = new int[g.width() * g.height()];
        hero.distances(g, KINDS, 0, 1, d);
        assertThat(d[4 * 10 + 4]).as("a coin above the platform, within a jump").isPositive();
    }

    @Test
    void theBodysTuningGivesTheJump() {
        PlatformerBody body = new PlatformerBody();
        JumpReachability r = JumpReachability.fromBody(body, 1f, null, null);
        assertThat(r.jumpHeight()).as("16^2 / 80 = 3.2").isEqualTo(3);
        assertThat(r.jumpDistance()).as("8 * 32 / 40 = 6.4").isEqualTo(6);
    }
}
