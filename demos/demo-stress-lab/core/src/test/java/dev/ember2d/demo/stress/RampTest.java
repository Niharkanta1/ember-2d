package dev.ember2d.demo.stress;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * The ramp's rule (F-037): warm up for 3 s, add at the rate while frames are within the 60 fps budget, stop after
 * 3 s over budget, and report the largest count that was within budget.
 */
class RampTest {

    /** A fake load: frames take 1 ms per 100 objects. */
    static final class Load implements Ramp.Target {
        int count;

        @Override
        public int count() {
            return count;
        }

        @Override
        public void add(int n) {
            count += n;
        }

        @Override
        public void remove(int n) {
            count -= n;
        }

        float frameSeconds() {
            return count / 100f / 1000f;
        }
    }

    final Load load = new Load();
    final FrameStats stats = new FrameStats(8192);
    final Ramp ramp = new Ramp(load, 200f);

    void run(float maxSeconds) {
        float t = 0f;
        while (t < maxSeconds && ramp.state() != Ramp.State.DONE) {
            float frame = Math.max(1f / 1000f, load.frameSeconds());
            stats.add(frame);
            ramp.update(frame, stats);
            t += frame;
        }
    }

    @Test
    void warmsUpBeforeAdding() {
        load.count = 500;
        ramp.start();
        assertThat(ramp.state()).isEqualTo(Ramp.State.WARMING);
        float t = 0f;
        while (t < Ramp.WARM_UP - 0.1f) {
            stats.add(0.005f);
            ramp.update(0.005f, stats);
            t += 0.005f;
        }
        assertThat(load.count).as("nothing added while warming up").isEqualTo(500);
        assertThat(ramp.state()).isEqualTo(Ramp.State.WARMING);
    }

    /** 1 ms per 100 objects: 16.7 ms is about 1,667 objects. The boundary lands just under it and the ramp stops. */
    @Test
    void findsTheLargestCountWithinBudget() {
        load.count = 500;
        ramp.start();
        run(120f);
        assertThat(ramp.state()).isEqualTo(Ramp.State.DONE);
        assertThat(ramp.boundary()).as("within one step (250) under the true 1,667").isBetween(1667 - 250, 1667);
        assertThat(ramp.steppedDown()).isFalse();
        assertThat(load.count).as("it went past the budget before stopping").isGreaterThan(ramp.boundary());
    }

    /** A slow device: 3,000 is 30 ms frames. It steps down by quarters until within budget, then climbs. */
    @Test
    void aLoadOverBudgetAtTheStartStepsDownFirst() {
        load.count = 3000;
        ramp.start();
        run(120f);
        assertThat(ramp.state()).isEqualTo(Ramp.State.DONE);
        assertThat(ramp.boundary()).as("within one step under the true 1,667").isBetween(1667 - 250, 1667);
        assertThat(ramp.steppedDown()).isTrue();
    }

    @Test
    void overBudgetWithNothingEndsAtZero() {
        Ramp.Target heavy = new Ramp.Target() {
            int count = 8;

            @Override
            public int count() {
                return count;
            }

            @Override
            public void add(int n) {
                count += n;
            }

            @Override
            public void remove(int n) {
                count -= n;
            }
        };
        Ramp r = new Ramp(heavy, 10f);
        r.start();
        for (int i = 0; i < 20000 && r.state() != Ramp.State.DONE; i++) {
            stats.add(0.040f);   // 25 fps whatever the count
            r.update(0.040f, stats);
        }
        assertThat(r.state()).isEqualTo(Ramp.State.DONE);
        assertThat(r.boundary()).isZero();
        assertThat(heavy.count()).isEqualTo(1);
    }

    @Test
    void stopTurnsItOff() {
        ramp.start();
        ramp.stop();
        assertThat(ramp.state()).isEqualTo(Ramp.State.OFF);
        stats.add(0.001f);
        ramp.update(10f, stats);
        assertThat(load.count).isZero();
    }
}
