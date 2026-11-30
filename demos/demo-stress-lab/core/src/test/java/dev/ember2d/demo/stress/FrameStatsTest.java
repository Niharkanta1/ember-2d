package dev.ember2d.demo.stress;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Test;

/** The HUD's frame numbers (F-037): time windows, average, 1 % low, worst, and no allocation per frame. */
class FrameStatsTest {

    final FrameStats stats = new FrameStats(4096);

    @Test
    void emptyStatsAreZero() {
        assertThat(stats.fps(1f)).isZero();
        assertThat(stats.averageMs(1f)).isZero();
        assertThat(stats.percentileMs(1f, 0.99f)).isZero();
        assertThat(stats.worstMs(1f)).isZero();
    }

    @Test
    void steadyFramesGiveTheirRate() {
        for (int i = 0; i < 300; i++) {
            stats.add(1f / 120f);
        }
        assertThat(stats.fps(1f)).isCloseTo(120f, within(0.5f));
        assertThat(stats.averageMs(1f)).isCloseTo(8.33f, within(0.01f));
        assertThat(stats.percentileMs(1f, 0.99f)).isCloseTo(8.33f, within(0.01f));
        assertThat(stats.worstMs(1f)).isCloseTo(8.33f, within(0.01f));
    }

    /** Two 50 ms hitches among 10 ms frames: the average barely moves, the 1 % low and the worst show them. */
    @Test
    void theOnePercentLowShowsHitchesTheAverageHides() {
        for (int i = 0; i < 200; i++) {
            stats.add(0.010f);
        }
        stats.add(0.050f);
        stats.add(0.050f);
        assertThat(stats.averageMs(1f)).isLessThan(11f);
        assertThat(stats.percentileMs(1f, 0.99f)).isCloseTo(50f, within(0.01f));
        assertThat(stats.worstMs(1f)).isCloseTo(50f, within(0.01f));
    }

    @Test
    void theWindowIsTimeNotFrames() {
        for (int i = 0; i < 100; i++) {
            stats.add(0.040f);   // 4 s of slow frames ...
        }
        for (int i = 0; i < 100; i++) {
            stats.add(0.010f);   // ... then 1 s of fast ones
        }
        assertThat(stats.worstMs(1f)).as("only the last second").isCloseTo(10f, within(0.01f));
        assertThat(stats.worstMs(5f)).isCloseTo(40f, within(0.01f));
        stats.clear();
        assertThat(stats.fps(1f)).isZero();
    }

    @Test
    void readingTheStatsAllocatesNothing() {
        for (int i = 0; i < 4096; i++) {
            stats.add(0.005f + (i % 7) * 0.001f);
        }
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long tid = Thread.currentThread().getId();
        float sink = 0f;
        long before = mx.getThreadAllocatedBytes(tid);
        for (int i = 0; i < 1000; i++) {
            stats.add(0.006f);
            sink += stats.fps(1f) + stats.averageMs(1f) + stats.percentileMs(1f, 0.99f) + stats.worstMs(1f);
        }
        long allocated = mx.getThreadAllocatedBytes(tid) - before;
        assertThat(sink).isPositive();
        assertThat(allocated).as("bytes over 1,000 frames").isLessThan(1024);
    }
}
