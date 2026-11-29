package dev.ember2d.kit.platformer.box2d;

import dev.ember2d.core.PublicApi;
import dev.ember2d.ecs.World;

/**
 * Lets a platformer character on the {@link Box2dMotor} grab {@code Grabbable} bodies (rope segments) and swing
 * (F-032, F-033). In the air, holding up (or touching one, with {@link #autoGrab}) grabs; left and right pump the
 * swing; jump lets go with a boost, down lets go. Moved by {@link RopeGrabSystem}.
 */
@PublicApi
public final class RopeGrab {

    /** Grab on touch, without holding up. */
    public boolean autoGrab;
    /** Where the hands are, relative to the character's position. */
    public float handX;
    public float handY = 0.5f;
    /** Horizontal force from left and right input while hanging (newtons). */
    public float swingForce = 18f;
    /** Pumping stops adding speed above this (world units per second), so swings stay controllable. */
    public float maxSwingSpeed = 9f;
    /** Upward speed added when jumping off. */
    public float releaseJumpSpeed = 10f;
    /** No grabbing again for this many fixed ticks after letting go. */
    public int regrabTicks = 20;

    // Runtime.
    boolean hanging;
    int held = World.NONE;
    int cooldown;
    int waitTicks;

    /** True while hanging. */
    public boolean hanging() {
        return hanging;
    }

    /** The entity held, or {@link World#NONE}. */
    public int held() {
        return hanging ? held : World.NONE;
    }
}
