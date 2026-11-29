package dev.ember2d.render.post;

import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.core.PublicApi;

/** Animated noise over the image (F-034). */
@PublicApi
public final class FilmGrain extends GradeEffect {

    /** Noise strength (0.05 is subtle). */
    public float strength = 0.06f;
    /** Grain size in image pixels. */
    public float size = 1f;

    public FilmGrain() {
        stage = PostStage.SCREEN;
    }

    @Override
    public void uniforms(ShaderProgram s, PostContext context) {
        s.setUniformf("u_grain", strength * amount);
        s.setUniformf("u_grainSize", Math.max(1f, size));
    }

    @Override
    public boolean read(JsonValue v) {
        switch (v.name) {
            case "strength" -> strength = v.asFloat();
            case "size" -> size = v.asFloat();
            default -> {
                return readCommon(v);
            }
        }
        return true;
    }
}
