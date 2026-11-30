package dev.ember2d.render.post;

import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import dev.ember2d.core.PublicApi;
import dev.ember2d.render.post.internal.GradePass;

/**
 * An effect the chain merges into one grading pass with its neighbours (F-034): {@link Fog} (F-039), {@link ColorGrade}, {@link Vignette},
 * {@link ChromaticAberration} and {@link FilmGrain}. Adjacent ones on the same stage cost one full-screen pass
 * together; inside the pass the order is fixed (aberration, grade, vignette, grain).
 */
@PublicApi
public abstract class GradeEffect implements PostEffect, JsonFields {

    public boolean enabled = true;
    /** Multiplies the effect's strength; 0 turns it off. */
    public float amount = 1f;
    public PostStage stage = PostStage.WORLD;

    @Override
    public PostStage stage() {
        return stage;
    }

    @Override
    public boolean active() {
        return enabled && amount > 0f;
    }

    /** Writes this effect's part of the grading uniforms (the others are neutral unless set by their effects). */
    public abstract void uniforms(ShaderProgram shader, PostContext context);

    /** Run alone: one grading pass with only this effect. */
    @Override
    public void apply(PostContext context, Texture input, PostBuffer output) {
        GradePass.apply(context, input, output, this);
    }

    boolean readCommon(com.badlogic.gdx.utils.JsonValue v) {
        switch (v.name) {
            case "enabled" -> enabled = v.asBoolean();
            case "amount" -> amount = v.asFloat();
            case "stage" -> stage = PostStage.valueOf(v.asString());
            default -> {
                return false;
            }
        }
        return true;
    }
}
