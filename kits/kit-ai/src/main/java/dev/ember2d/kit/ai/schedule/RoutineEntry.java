package dev.ember2d.kit.ai.schedule;

import dev.ember2d.core.PublicApi;

/**
 * One entry of a routine (F-038): from {@link #at} (minutes of the day) the character goes to {@link #place} and does
 * {@link #activity} there, running {@link #tree} (or standing, playing {@link #anim}).
 */
@PublicApi
public final class RoutineEntry {

    public final float at;
    public final String activity;
    public final String place;
    /** The behaviour tree run at the place, or null. */
    public final String tree;
    /** An animation clip to play while standing there, or null. */
    public final String anim;
    /** The area the tree may use around the place, world units (0: none given). */
    public final float radius;

    RoutineEntry(float at, String activity, String place, String tree, String anim, float radius) {
        this.at = at;
        this.activity = activity;
        this.place = place;
        this.tree = tree;
        this.anim = anim;
        this.radius = radius;
    }

    /** "HH:MM". */
    public String time() {
        int m = Math.round(at);
        return String.format(java.util.Locale.ROOT, "%02d:%02d", m / 60, m % 60);
    }
}
