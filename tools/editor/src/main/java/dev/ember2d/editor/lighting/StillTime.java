package dev.ember2d.editor.lighting;

import dev.ember2d.core.Time;

/** A stopped clock at 0 for the lit Scene View (F-060): the preview is a still picture, as F-050. */
final class StillTime implements Time {

    @Override
    public float delta() {
        return 0f;
    }

    @Override
    public float unscaledDelta() {
        return 0f;
    }

    @Override
    public float fixedDelta() {
        return 1f / 60f;
    }

    @Override
    public float alpha() {
        return 1f;
    }

    @Override
    public double elapsed() {
        return 0d;
    }

    @Override
    public double unscaledElapsed() {
        return 0d;
    }

    @Override
    public long fixedTick() {
        return 0L;
    }

    @Override
    public float timeScale() {
        return 1f;
    }

    @Override
    public void setTimeScale(float scale) {
    }

    @Override
    public boolean paused() {
        return true;
    }

    @Override
    public void setPaused(boolean paused) {
    }

    @Override
    public void step() {
    }

    @Override
    public long droppedFixedSteps() {
        return 0L;
    }
}
