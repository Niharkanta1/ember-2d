package dev.ember2d.kit.ai;

import dev.ember2d.core.PublicApi;
import dev.ember2d.ecs.World;

/**
 * A sound agents can hear (F-038, event): queue it on the event bus (a gunshot, a footstep, an explosion, a voice).
 * {@link HearingSense} tells every agent with {@link Hearing} within its range times {@link #loudness}.
 */
@PublicApi
public final class Noise {

    public float x;
    public float y;
    /** 1 is a normal sound; the hearing range scales with it. */
    public float loudness = 1f;
    /** For game logic (gunshot, footstep, explosion, voice); the hearing sense does not read it. */
    public String kind;
    /** Who made it, or {@link World#NONE}; agents do not hear themselves. */
    public int source = World.NONE;

    public Noise() {
    }

    public Noise(float x, float y, float loudness, String kind, int source) {
        this.x = x;
        this.y = y;
        this.loudness = loudness;
        this.kind = kind;
        this.source = source;
    }

    @Override
    public String toString() {
        return "Noise[" + kind + " at " + x + ", " + y + " x" + loudness + "]";
    }
}
