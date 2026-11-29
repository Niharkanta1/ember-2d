package dev.ember2d.render.post;

import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.core.PublicApi;
import dev.ember2d.render.post.internal.PostShaders;

/**
 * Bloom (F-034): what is brighter than {@link #threshold} is blurred at reduced size ({@link #scale}) and added back,
 * so lamps and fire glow. Costs 2 + 2 x {@link #iterations} small passes.
 */
@PublicApi
public final class Bloom implements PostEffect, JsonFields {

    public boolean enabled = true;
    public float amount = 1f;
    /** Brightness (0 to 1, the brightest channel) where glowing starts. */
    public float threshold = 0.75f;
    /** How strongly the glow is added. */
    public float intensity = 1f;
    /** Blur spread per iteration, in blur-buffer texels. */
    public float radius = 1.5f;
    /** Blur iterations (each a horizontal and a vertical pass): the glow widens with more. 1 to 8. */
    public int iterations = 3;
    /** The blur buffer's size relative to the image: 0.5 or 0.25. */
    public float scale = 0.25f;
    public PostStage stage = PostStage.WORLD;

    private ShaderProgram bright;
    private ShaderProgram blur;
    private boolean broken;

    @Override
    public PostStage stage() {
        return stage;
    }

    @Override
    public boolean active() {
        return enabled && amount > 0f && intensity > 0f && !broken;
    }

    @Override
    public void apply(PostContext context, Texture input, PostBuffer output) {
        if (!compile()) {
            context.begin(output, null);
            context.draw(input);
            context.end();
            return;
        }
        float s = Math.max(0.125f, Math.min(1f, scale));
        PostBuffer a = context.scratch(0, s);
        PostBuffer b = context.scratch(1, s);
        context.begin(a, bright);
        bright.setUniformf("u_threshold", threshold);
        context.draw(input);
        context.end();
        int n = Math.max(1, Math.min(8, iterations));
        for (int i = 0; i < n; i++) {
            float r = radius * (1f + i);   // widening steps reach further for the same cost
            context.begin(b, blur);
            blur.setUniformf("u_dir", r / a.width(), 0f);
            context.draw(a.texture());
            context.end();
            context.begin(a, blur);
            blur.setUniformf("u_dir", 0f, r / a.height());
            context.draw(b.texture());
            context.end();
        }
        context.begin(output, null);
        context.draw(input);
        float k = intensity * amount;
        context.batch().setColor(k, k, k, 1f);
        context.drawAdditive(a.texture());
        context.batch().setColor(1f, 1f, 1f, 1f);
        context.end();
    }

    private boolean compile() {
        if (bright == null && !broken) {
            bright = ShaderEffect.compile("Bloom", PostShaders.BRIGHT);
            blur = bright == null ? null : ShaderEffect.compile("Bloom blur", PostShaders.BLUR);
            broken = bright == null || blur == null;
        }
        return !broken;
    }

    @Override
    public boolean read(JsonValue v) {
        switch (v.name) {
            case "enabled" -> enabled = v.asBoolean();
            case "amount" -> amount = v.asFloat();
            case "threshold" -> threshold = v.asFloat();
            case "intensity" -> intensity = v.asFloat();
            case "radius" -> radius = v.asFloat();
            case "iterations" -> iterations = v.asInt();
            case "scale" -> scale = v.asFloat();
            case "stage" -> stage = PostStage.valueOf(v.asString());
            default -> {
                return false;
            }
        }
        return true;
    }

    @Override
    public void dispose() {
        if (bright != null) {
            bright.dispose();
            bright = null;
        }
        if (blur != null) {
            blur.dispose();
            blur = null;
        }
    }
}
