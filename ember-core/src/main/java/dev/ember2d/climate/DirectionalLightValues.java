package dev.ember2d.climate;

import com.badlogic.gdx.graphics.Color;
import dev.ember2d.core.PublicApi;

/**
 * The sky's directional light for this frame (F-039): the sun by day, the moon by night. Read only: the sky
 * overwrites it every frame. {@code SkyLighting} copies it into the lighting's directional light.
 */
@PublicApi
public final class DirectionalLightValues {

    public final Color color = new Color(Color.WHITE);
    public float intensity;
    /** The direction the light travels, degrees (0 right, 90 up), as in the lighting; shadows fall this way. */
    public float angle = 270f;
    /** 0 grazing to 1 straight down (normal-mapped lighting). */
    public float elevation = 0.6f;
    /** World units. */
    public float shadowLength = 1f;
    /** True while the moon gives the light. */
    public boolean moon;

    @Override
    public String toString() {
        return (moon ? "moon " : "sun ") + color + " x" + intensity + " at " + angle + " deg";
    }
}
