package dev.ember2d.render.post.internal;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import dev.ember2d.render.post.ColorGrade;
import dev.ember2d.render.post.GradeEffect;
import dev.ember2d.render.post.PostBuffer;
import dev.ember2d.render.post.PostContext;
import dev.ember2d.render.post.ShaderEffect;
import java.util.List;

/**
 * The merged grading pass (F-034): one shader for every {@link GradeEffect}.
 */
public final class GradePass {

    private static ShaderProgram shader;
    private static boolean broken;

    private GradePass() {
    }

    /** One pass with these effects (the rest neutral). */
    public static void apply(PostContext context, Texture input, PostBuffer output, List<GradeEffect> effects) {
        ShaderProgram s = shader();
        if (s == null) {
            context.begin(output, null);
            context.draw(input);
            context.end();
            return;
        }
        context.begin(output, s);
        neutral(s, context);
        Texture lut = null;
        for (int i = 0; i < effects.size(); i++) {
            GradeEffect e = effects.get(i);
            e.uniforms(s, context);
            if (e instanceof ColorGrade g && g.lut != null && g.lutIntensity > 0f) {
                lut = g.lut;
            }
        }
        bindLut(s, lut);
        context.draw(input);
        context.end();
        if (lut != null) {
            Gdx.gl.glActiveTexture(GL20.GL_TEXTURE1);
            Gdx.gl.glBindTexture(GL20.GL_TEXTURE_2D, 0);
            Gdx.gl.glActiveTexture(GL20.GL_TEXTURE0);
        }
    }

    /** One pass with a single effect. */
    public static void apply(PostContext context, Texture input, PostBuffer output, GradeEffect effect) {
        apply(context, input, output, List.of(effect));
    }

    private static void bindLut(ShaderProgram s, Texture lut) {
        if (lut != null) {
            lut.bind(1);
            Gdx.gl.glActiveTexture(GL20.GL_TEXTURE0);
            s.setUniformi("u_lut", 1);
        } else {
            s.setUniformi("u_lut", 0);
            s.setUniformf("u_lutMix", 0f);
        }
    }

    private static void neutral(ShaderProgram s, PostContext c) {
        s.setUniformf("u_aberration", 0f);
        s.setUniformf("u_exposure", 1f);
        s.setUniformf("u_contrast", 1f);
        s.setUniformf("u_saturation", 1f);
        s.setUniformf("u_balance", 1f, 1f, 1f);
        s.setUniformf("u_lutMix", 0f);
        s.setUniformf("u_vignette", 0f);
        s.setUniformf("u_vignetteRadius", 0.75f);
        s.setUniformf("u_vignetteSoftness", 0.45f);
        s.setUniformf("u_vignetteColor", 0f, 0f, 0f);
        s.setUniformf("u_aspect", c.height() > 0 ? (float) c.width() / c.height() : 1f);
        s.setUniformf("u_grain", 0f);
        s.setUniformf("u_grainSize", 1f);
        s.setUniformf("u_resolution", c.width(), c.height());
        s.setUniformf("u_time", c.time());
        s.setUniformf("u_fog", 0f);
        s.setUniformf("u_fogColor", 0f, 0f, 0f);
        s.setUniformf("u_fogScale", 1f);
        s.setUniformf("u_fogDrift", 0f, 0f);
        s.setUniformf("u_fogHeight", 1f);
    }

    private static ShaderProgram shader() {
        if (shader == null && !broken) {
            shader = ShaderEffect.compile("grading", PostShaders.GRADE);
            broken = shader == null;
        }
        return shader;
    }

    /** Engine: drops the shared shader (renderer disposed). */
    public static void dispose() {
        if (shader != null) {
            shader.dispose();
            shader = null;
        }
        broken = false;
    }
}
