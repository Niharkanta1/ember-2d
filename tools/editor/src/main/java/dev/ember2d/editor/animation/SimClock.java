package dev.ember2d.editor.animation;

import dev.ember2d.core.Time;

/**
 * The simulator's game time (F-058): fixed 1/60 s steps, set by {@link AsmSimulator} before each {@code UPDATE}. The
 * runtime's animation systems only read {@link #delta()}; the rest answers as a running, unscaled game would.
 */
final class SimClock implements Time {

    static final float STEP = 1f / 60f;

    private double elapsed;
    private long ticks;

    /** Advances by one step. */
    void tick() {
        elapsed += STEP;
        ticks++;
    }

    void reset() {
        elapsed = 0;
        ticks = 0;
    }

    @Override
    public float delta() {
        return STEP;
    }

    @Override
    public float unscaledDelta() {
        return STEP;
    }

    @Override
    public float fixedDelta() {
        return STEP;
    }

    @Override
    public float alpha() {
        return 0f;
    }

    @Override
    public double elapsed() {
        return elapsed;
    }

    @Override
    public double unscaledElapsed() {
        return elapsed;
    }

    @Override
    public long fixedTick() {
        return ticks;
    }

    @Override
    public float timeScale() {
        return 1f;
    }

    @Override
    public void setTimeScale(float scale) {
        throw new UnsupportedOperationException("The simulator's speed is set in the Animation tab");
    }

    @Override
    public boolean paused() {
        return false;
    }

    @Override
    public void setPaused(boolean paused) {
        throw new UnsupportedOperationException("The simulator is paused in the Animation tab");
    }

    @Override
    public void step() {
        // the simulator steps itself
    }

    @Override
    public long droppedFixedSteps() {
        return 0L;
    }
}
