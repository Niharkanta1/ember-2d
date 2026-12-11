package dev.ember2d.kit.platformer;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector2;
import dev.ember2d.ecs.Transform;
import dev.ember2d.kit.procgen.check.Reachability;
import dev.ember2d.kit.procgen.grid.CellKinds;
import dev.ember2d.kit.procgen.grid.IntGrid;
import dev.ember2d.kit.procgen.world.AbilityProfiles;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The progression check's profiles match the body (F-080 criterion 2): what the check says the hero reaches with and
 * without double jump and dash is what the kit's own simulation (same body, scripted input) does.
 */
class AbilityProfilesTest {

    static final CellKinds KINDS = new CellKinds(List.of("empty", "wall", "platform"));

    /** The simulation's tile grid as the check's grid. */
    static IntGrid gridOf(PlatformerSystemTest sim) {
        IntGrid g = new IntGrid(sim.grid.width(), sim.grid.height());
        for (int y = 0; y < g.height(); y++) {
            for (int x = 0; x < g.width(); x++) {
                g.set(x, y, sim.grid.solid(x, y) ? 1 : 0);
            }
        }
        return g;
    }

    static boolean reaches(Reachability reach, IntGrid g, int fx, int fy, int tx, int ty) {
        int[] d = new int[g.width() * g.height()];
        reach.distances(g, KINDS, fx, fy, d);
        return d[ty * g.width() + tx] >= 0;
    }

    static Vector2 at(PlatformerSystemTest sim) {
        return sim.world.get(sim.player, Transform.class).position;
    }

    final AbilityProfiles profiles = JumpReachability.profiles(new PlatformerBody(), 1f, "wall");

    @Test
    void theDefaultBodyGivesFourProfiles() {
        assertThat(profiles.keys()).containsExactly("", "double_jump", "dash", "dash+double_jump");
        JumpReachability none = (JumpReachability) profiles.forAbilities(Set.of());
        JumpReachability dj = (JumpReachability) profiles.forAbilities(Set.of("ability:double_jump"));
        JumpReachability dash = (JumpReachability) profiles.forAbilities(Set.of("dash"));
        // apex 16^2/80 = 3.2; with an air jump of 14: + 2.45
        assertThat(none.jumpHeight()).isEqualTo(3);
        assertThat(dj.jumpHeight()).isEqualTo(5);
        assertThat(dash.jumpHeight()).isEqualTo(3);
        // 8 * (0.4 s up + 0.316 s down) = 5.7; dash adds 20 * 10 / 60 = 3.3
        assertThat(none.jumpDistance()).isEqualTo(5);
        assertThat(dash.jumpDistance()).isEqualTo(9);
        assertThat(none.rise()).isEqualTo(3);
    }

    /** Runs right from x = 3, jumps, and with {@code airJump} jumps again at the apex. */
    static PlatformerSystemTest ledge(boolean airJump) {
        PlatformerSystemTest sim = new PlatformerSystemTest();
        for (int x = 8; x < 60; x++) {
            sim.wall(x, 1, 5);   // a ledge five cells high to the grid's end: its top at y = 6
        }
        sim.world.get(sim.player, PlatformerBody.class).airJumps = airJump ? 1 : 0;
        sim.script.moveX = 1f;
        sim.holdJump(24);
        sim.holdJump(24);
        sim.ticks(90);
        return sim;
    }

    @Test
    void doubleJumpReachesTheLedgeTheCheckSaysAndNoHigher() {
        PlatformerSystemTest with = ledge(true);
        assertThat(at(with).y).as("on the ledge").isCloseTo(6f, org.assertj.core.data.Offset.offset(0.05f));
        assertThat(at(with).x).isGreaterThan(8f);
        PlatformerSystemTest without = ledge(false);
        assertThat(at(without).y).as("still on the floor").isCloseTo(1f, org.assertj.core.data.Offset.offset(0.05f));

        IntGrid g = gridOf(with);
        assertThat(reaches(profiles.forAbilities(Set.of("double_jump")), g, 3, 1, 9, 6)).isTrue();
        assertThat(reaches(profiles.forAbilities(Set.of()), g, 3, 1, 9, 6)).isFalse();
        assertThat(reaches(profiles.forAbilities(Set.of("dash")), g, 3, 1, 9, 6)).isFalse();
    }

    /** Runs right to the gap's edge (floor missing from x = 10 to 16), jumps, and with {@code dash} dashes at the apex. */
    static PlatformerSystemTest gap(boolean dash) {
        PlatformerSystemTest sim = new PlatformerSystemTest();
        for (int x = 10; x <= 16; x++) {
            sim.grid.setSolid(x, 0, false);
        }
        sim.world.get(sim.player, PlatformerBody.class).dash = dash;
        sim.script.moveX = 1f;
        while (at(sim).x < 9.4f) {
            sim.tick();
        }
        sim.holdJump(24);
        sim.script.dash = true;
        sim.tick();
        sim.script.dash = false;
        sim.ticks(120);
        return sim;
    }

    @Test
    void dashCrossesTheGapTheCheckSaysAndNoWider() {
        PlatformerSystemTest with = gap(true);
        assertThat(at(with).y).as("landed across").isCloseTo(1f, org.assertj.core.data.Offset.offset(0.05f));
        assertThat(at(with).x).isGreaterThan(17f);
        PlatformerSystemTest without = gap(false);
        assertThat(at(without).y).as("fell in").isLessThan(0f);

        IntGrid g = gridOf(with);
        assertThat(reaches(profiles.forAbilities(Set.of("dash")), g, 9, 1, 17, 1)).isTrue();
        assertThat(reaches(profiles.forAbilities(Set.of()), g, 9, 1, 17, 1)).isFalse();
        assertThat(reaches(profiles.forAbilities(Set.of("double_jump")), g, 9, 1, 17, 1))
                .as("the longer air time of a double jump also crosses").isTrue();
    }
}
