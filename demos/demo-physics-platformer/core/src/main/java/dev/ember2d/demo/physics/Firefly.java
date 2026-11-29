package dev.ember2d.demo.physics;

/** A light that drifts around where it was placed. */
public final class Firefly {

    public float range = 1.2f;
    public float speed = 0.6f;
    /** Home position and phase (runtime). */
    public float homeX = Float.NaN;
    public float homeY;
    public float phase;
}
