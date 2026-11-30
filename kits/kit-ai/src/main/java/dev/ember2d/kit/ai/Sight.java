package dev.ember2d.kit.ai;

import com.badlogic.gdx.math.Vector2;
import dev.ember2d.core.PublicApi;

/**
 * What an agent can see (F-038, component), read by {@link SightSense}: a cone of {@link #fovDegrees} around
 * {@link #facing}, up to {@link #range}, remembering a lost target for {@link #memorySeconds}. Movement code keeps
 * {@link #facing} up to date.
 */
@PublicApi
public final class Sight {

    public float fovDegrees = 120f;
    /** World units. */
    public float range = 10f;
    public float memorySeconds = 5f;
    /** The direction the agent looks (need not be normalised). */
    public final Vector2 facing = new Vector2(1f, 0f);
}
