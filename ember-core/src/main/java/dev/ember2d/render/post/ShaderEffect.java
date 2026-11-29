package dev.ember2d.render.post;

import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import dev.ember2d.core.Log;
import dev.ember2d.core.PublicApi;
import dev.ember2d.render.post.internal.PostShaders;
import java.util.Objects;

/**
 * A one-pass effect from a fragment shader (F-034). The shader gets {@code u_texture} (the image so far),
 * {@code v_texCoords} and {@code v_color} from the chain's vertex shader ({@link #VERTEX}), and the uniforms set in
 * {@link #uniforms}. Use GLSL ES 1.00 (with {@code precision mediump float;} under {@code #ifdef GL_ES}).
 *
 * <p>A shader that does not compile throws in a dev run; in release it is logged once and the effect turns off.
 */
@PublicApi
public abstract class ShaderEffect implements PostEffect {

    /** The vertex shader every post effect's fragment shader is paired with. */
    public static final String VERTEX = PostShaders.VERTEX;

    private static final Log LOG = Log.get("render");

    public boolean enabled = true;
    /** Multiplies the effect's strength; 0 turns it off. */
    public float amount = 1f;

    private final PostStage stage;
    private final String fragment;
    private ShaderProgram shader;
    private boolean broken;

    protected ShaderEffect(PostStage stage, String fragmentSource) {
        this.stage = Objects.requireNonNull(stage, "stage");
        this.fragment = Objects.requireNonNull(fragmentSource, "fragmentSource");
    }

    @Override
    public PostStage stage() {
        return stage;
    }

    @Override
    public boolean active() {
        return enabled && amount > 0f && !broken;
    }

    /** Sets this frame's uniforms; the shader is bound. */
    protected abstract void uniforms(ShaderProgram shader, PostContext context);

    @Override
    public void apply(PostContext context, Texture input, PostBuffer output) {
        ShaderProgram s = shader();
        if (s == null) {
            context.begin(output, null);
            context.draw(input);
            context.end();
            return;
        }
        context.begin(output, s);
        uniforms(s, context);
        context.draw(input);
        context.end();
    }

    /** The compiled shader, or null after a failed compile in release. */
    protected ShaderProgram shader() {
        if (shader == null && !broken) {
            shader = compile(name(), fragment);
            broken = shader == null;
        }
        return shader;
    }

    /**
     * Compiles a post fragment shader with {@link #VERTEX}. Throws in a dev run; logs and returns null in release.
     */
    public static ShaderProgram compile(String name, String fragmentSource) {
        ShaderProgram program = new ShaderProgram(VERTEX, fragmentSource);
        if (!program.isCompiled()) {
            String message = "Post effect " + name + " shader does not compile:\n" + program.getLog();
            program.dispose();
            if (PostProcessing.devMode) {
                throw new IllegalStateException(message);
            }
            LOG.error(message);
            return null;
        }
        return program;
    }

    @Override
    public void dispose() {
        if (shader != null) {
            shader.dispose();
            shader = null;
        }
    }
}
