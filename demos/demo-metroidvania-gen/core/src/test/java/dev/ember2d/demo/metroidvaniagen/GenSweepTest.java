package dev.ember2d.demo.metroidvaniagen;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.kit.procgen.build.Checksum;
import dev.ember2d.kit.procgen.world.GeneratedWorld;
import org.junit.jupiter.api.Test;

/** F-080 criterion 3: 1,000 seeds of the demo world, all finishable, locks in order, stored checksums. */
class GenSweepTest {

    /** The combined checksum of seeds 1 to 1,000; the emulator run logs the same value ("Gen sweep 1000 seeds"). */
    static final long SWEEP_CHECKSUM = 0xbc635225f4cc0adcL;
    /** The first world's checksum. */
    static final long FIRST_CHECKSUM = 0x9b4844c2e8e0751cL;

    @Test
    void thousandSeedsAreFinishableWithEveryLockAfterItsItem() {
        GenWorlds.Sweep sweep = GenWorlds.sweep(1, 1000);
        System.out.println("Gen sweep 1000 seeds: " + sweep.line());
        assertThat(sweep.finishable()).isEqualTo(1000);
        assertThat(sweep.lockOrder()).isEqualTo(1000);
        assertThat(sweep.minRooms()).isGreaterThanOrEqualTo(10);
        assertThat(sweep.maxRooms()).isLessThanOrEqualTo(14);
        assertThat(Checksum.hex(sweep.checksum())).isEqualTo(Checksum.hex(SWEEP_CHECKSUM));
    }

    @Test
    void theFirstWorldIsStoredAndHasEveryPickup() {
        GeneratedWorld w = GenWorlds.generate(GenWorlds.FIRST_SEED);
        assertThat(Checksum.hex(w.checksum())).isEqualTo(Checksum.hex(FIRST_CHECKSUM));
        assertThat(w.progression().order()).filteredOn(o -> o.startsWith("take ")).hasSize(3);
        assertThat(GenWalk.route(w)).hasSize(4);
        assertThat(GenWalk.route(w).get(3).grants()).isNull();
    }

    @Test
    void namesForTheScreen() {
        assertThat(GenWorlds.describe("key:red")).isEqualTo("red key");
        assertThat(GenWorlds.describe("ability:double_jump")).isEqualTo("double jump");
        assertThat(GenWorlds.describe("ability:dash")).isEqualTo("dash");
    }
}
