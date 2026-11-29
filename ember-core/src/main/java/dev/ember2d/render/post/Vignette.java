package dev.ember2d.render.post;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.core.PublicApi;

/** Darkens (or tints) the edges of the image (F-034). */
@PublicApi
public final class Vignette extends GradeEffect {

    /** 0 = none, 1 = edges fully {@link #color}. */
    public float intensity = 0.4f;
    /** Where darkening starts, as a distance from the centre (0.5 = the middle of an edge, for height). */
    public float radius = 0.75f;
    public float softness = 0.45f;
    public final Color color = new Color(0f, 0f, 0f, 1f);

    @Override
    public void uniforms(ShaderProgram s, PostContext context) {
        s.setUniformf("u_vignette", intensity * amount);
        s.setUniformf("u_vignetteRadius", radius);
        s.setUniformf("u_vignetteSoftness", softness);
        s.setUniformf("u_vignetteColor", color.r, color.g, color.b);
    }

    @Override
    public boolean read(JsonValue v) {
        switch (v.name) {
            case "intensity" -> intensity = v.asFloat();
            case "radius" -> radius = v.asFloat();
            case "softness" -> softness = v.asFloat();
            case "color" -> {
                float[] c = v.asFloatArray();
                color.set(c[0], c[1], c[2], 1f);
            }
            default -> {
                return readCommon(v);
            }
        }
        return true;
    }
}
