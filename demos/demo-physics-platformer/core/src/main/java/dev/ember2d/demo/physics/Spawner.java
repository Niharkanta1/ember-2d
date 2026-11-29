package dev.ember2d.demo.physics;

/** Spawns a prefab every {@code interval} seconds while fewer than {@code max} of its spawns exist. */
public final class Spawner {

    public String prefab = "props/ball";
    public float interval = 6f;
    public int max = 3;
    /** The spawned body's start velocity (world units per second). */
    public float velocityX;
    public float velocityY;
    /** Seconds to the next spawn (runtime). */
    public float timer = 1f;
}
