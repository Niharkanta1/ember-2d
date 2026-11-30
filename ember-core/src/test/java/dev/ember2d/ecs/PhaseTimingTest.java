package dev.ember2d.ecs;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember2d.core.Phase;
import dev.ember2d.core.internal.TimeState;
import org.junit.jupiter.api.Test;

/** The time each phase took in the last frame (F-037, I-900). */
class PhaseTimingTest {

    /** A system that busy-waits for a set time in its phase. */
    static final class Busy extends EntitySystem {
        final long nanos;

        Busy(World world, Phase phase, long nanos) {
            super(phase, world.family(Transform.class));
            this.nanos = nanos;
        }

        @Override
        protected void begin() {
            long end = System.nanoTime() + nanos;
            while (System.nanoTime() < end) {
                Thread.onSpinWait();
            }
        }

        @Override
        protected void process(int entity, float delta) {
        }
    }

    static final class BusyRender extends EntitySystem {
        BusyRender(World world) {
            super(Phase.RENDER, world.family(Transform.class));
        }

        @Override
        protected void begin() {
            long end = System.nanoTime() + 1_000_000L;
            while (System.nanoTime() < end) {
                Thread.onSpinWait();
            }
        }

        @Override
        protected void process(int entity, float delta) {
        }
    }

    final World world = new World(false);
    final TimeState time = new TimeState(1f / 60f);

    void frame(int fixedSteps) {
        world.runPhase(Phase.INPUT, time);
        for (int i = 0; i < fixedSteps; i++) {
            world.runPhase(Phase.FIXED, time);
        }
        world.runPhase(Phase.UPDATE, time);
        world.runPhase(Phase.LATE, time);
        world.runPhase(Phase.RENDER, time);
    }

    @Test
    void phasesAreTimedPerFrameAndFixedStepsAddUp() {
        world.addSystem(new Busy(world, Phase.FIXED, 2_000_000L));
        world.addSystem(new BusyRender(world));
        assertThat(world.phaseNanos(Phase.FIXED)).as("before the first frame").isZero();
        frame(3);
        frame(1);   // its INPUT made frame 1 the last complete frame
        assertThat(world.phaseNanos(Phase.FIXED)).as("three steps of 2 ms").isGreaterThanOrEqualTo(6_000_000L);
        assertThat(world.phaseNanos(Phase.RENDER)).isGreaterThanOrEqualTo(1_000_000L);
        assertThat(world.phaseNanos(Phase.UPDATE)).isLessThan(1_000_000L);
        frame(0);
        assertThat(world.phaseNanos(Phase.FIXED)).as("frame 2 had one step").isBetween(2_000_000L, 5_999_999L);
        frame(0);
        assertThat(world.phaseNanos(Phase.FIXED)).as("frame 3 had none").isLessThan(1_000_000L);
    }
}
