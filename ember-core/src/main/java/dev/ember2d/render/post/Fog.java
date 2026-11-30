package dev.ember2d.render.post;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.core.PublicApi;

/**
 * Fog over the world (F-039): the picture fades towards {@link #color} by {@link #density}, broken up by slowly
 * drifting soft noise, thickest at the bottom when {@link #height} is below 1. A grading effect: next to other
 * grading effects it costs no extra pass (it is applied before the grade). Drawn on the world stage, before the UI.
 * The climate drives it from the weather with {@code climate.attachFog(fog)}.
 */
@PublicApi
public final class Fog extends GradeEffect {

    public final Color color = new Color(0.8f, 0.8f, 0.82f, 1f);
    /** 0 none to 1 the fog colour everywhere it is thickest. */
    public float density;
    /** Noise cells across the image's height; larger is finer. */
    public float noiseScale = 3f;
    /** Drift in image heights per second. */
    public float speed = 0.02f;
    /** Drift direction in degrees (0 = to the right). */
    public float angle;
    /** Fraction of the image height the fog covers from the bottom; 1 or more covers it all evenly. */
    public float height = 1f;

    @Override
    public boolean active() {
        return super.active() && density > 0f;
    }

    @Override
    public void uniforms(ShaderProgram s, PostContext context) {
        s.setUniformf("u_fog", MathUtils.clamp(density * amount, 0f, 1f));
        s.setUniformf("u_fogColor", color.r, color.g, color.b);
        s.setUniformf("u_fogScale", noiseScale);
        s.setUniformf("u_fogDrift", MathUtils.cosDeg(angle) * speed, MathUtils.sinDeg(angle) * speed);
        s.setUniformf("u_fogHeight", height);
    }

    @Override
    public boolean read(JsonValue v) {
        switch (v.name) {
            case "density" -> density = v.asFloat();
            case "noiseScale" -> noiseScale = v.asFloat();
            case "speed" -> speed = v.asFloat();
            case "angle" -> angle = v.asFloat();
            case "height" -> height = v.asFloat();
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
