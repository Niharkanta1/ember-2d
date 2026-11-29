package dev.ember2d.demo.physics;

/** Collected by touching it: points, and with {@code key} the key the level's goal needs. */
public final class Fruit {

    public boolean key;
    public int points = 1;
    /** Collected (runtime): the collected animation plays, then it goes. */
    public boolean taken;
    public float takenTime;
}
