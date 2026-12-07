package dev.ember2d.demo.scenedata;

/** Bobs an entity's {@link dev.ember2d.render.Text} up and down; its fields come from the prefab and the scene. */
public final class Bob {

    /** Height of the bob in world units. */
    public float amplitude = 0.25f;
    /** Bobs per second, in radians per second. */
    public float speed = 2f;

    float time;
}
