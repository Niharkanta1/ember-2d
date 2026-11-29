package dev.ember2d.render.post;

import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.core.PublicApi;

/** Splits red and blue towards the edges of the image (F-034): hits, dizziness. Pairs well with a tween on amount. */
@PublicApi
public final class ChromaticAberration extends GradeEffect {

    /** The split at the edges, as a fraction of the image (0.01 is strong). */
    public float strength = 0.006f;

    public ChromaticAberration() {
        stage = PostStage.SCREEN;
    }

    @Override
    public void uniforms(ShaderProgram s, PostContext context) {
        s.setUniformf("u_aberration", strength * amount * 2f);
    }

    @Override
    public boolean read(JsonValue v) {
        if (v.name.equals("strength")) {
            strength = v.asFloat();
            return true;
        }
        return readCommon(v);
    }
}
