package dev.ember2d.render.post;

import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.core.PublicApi;

/**
 * Colour grading (F-034): exposure, contrast, saturation, a warm/cold {@link #temperature} and a green/magenta
 * {@link #tint}; optionally a look-up table (a 256x16 strip of 16 cells, blue across cells) mixed in by
 * {@link #lutIntensity}.
 */
@PublicApi
public final class ColorGrade extends GradeEffect {

    public float exposure = 1f;
    public float contrast = 1f;
    public float saturation = 1f;
    /** -1 cold to 1 warm. */
    public float temperature;
    /** -1 green to 1 magenta. */
    public float tint;
    /** A 256x16 LUT strip, or null. Set its filter to Linear. */
    public Texture lut;
    public float lutIntensity = 1f;

    @Override
    public void uniforms(ShaderProgram s, PostContext context) {
        float a = amount;
        s.setUniformf("u_exposure", 1f + (exposure - 1f) * a);
        s.setUniformf("u_contrast", 1f + (contrast - 1f) * a);
        s.setUniformf("u_saturation", 1f + (saturation - 1f) * a);
        float t = temperature * a * 0.2f;
        float g = tint * a * 0.15f;
        s.setUniformf("u_balance", 1f + t + g * 0.5f, 1f - g, 1f - t + g * 0.5f);
        s.setUniformf("u_lutMix", lut == null ? 0f : lutIntensity * a);
    }

    @Override
    public boolean read(JsonValue v) {
        switch (v.name) {
            case "exposure" -> exposure = v.asFloat();
            case "contrast" -> contrast = v.asFloat();
            case "saturation" -> saturation = v.asFloat();
            case "temperature" -> temperature = v.asFloat();
            case "tint" -> tint = v.asFloat();
            case "lutIntensity" -> lutIntensity = v.asFloat();
            default -> {
                return readCommon(v);
            }
        }
        return true;
    }
}
