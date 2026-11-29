package dev.ember2d.demo.physics;

/** Moves a kinematic body back and forth by ({@code dx}, {@code dy}) world units at {@code speed}: lifts. */
public final class Mover {

    public float dx;
    public float dy = 4f;
    public float speed = 2f;
    /** Start position and direction (runtime). */
    public float startX = Float.NaN;
    public float startY;
    public float t;
    public int direction = 1;
}
