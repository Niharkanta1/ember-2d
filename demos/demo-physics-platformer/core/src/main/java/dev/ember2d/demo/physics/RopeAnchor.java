package dev.ember2d.demo.physics;

import dev.ember2d.ecs.EntityRef;

/** A rope, chain or rope bridge hanging from this object's position, built when the level starts (F-033): to the {@code to} object, or free with {@code length} world units hanging down. */
public final class RopeAnchor {

    /** Where the rope ends (a lamp, a post), or null for a free end. */
    public EntityRef to;
    public int segments = 8;
    /** 1 = taut; above 1 the rope sags. */
    public float slack = 1f;
    /** The segment prefab. */
    public String segment = "props/chain";
    /** The length of a free rope. */
    public float length = 6f;
}
