package dev.ember2d.render.post;

import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.core.PublicApi;
import dev.ember2d.ecs.EntityRef;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.render.post.internal.PostShaders;

/**
 * Light shafts (F-034): bright pixels are smeared away from a source in the world (a sun, a lamp, a crack of light).
 * The source is {@link #sourceX}/{@link #sourceY} in world units, or an entity's position with {@link #follow}. The
 * rays fade out as the source leaves the view.
 */
@PublicApi
public final class GodRays extends ShaderEffect implements JsonFields {

    public float sourceX;
    public float sourceY;
    /** How far the rays reach (0 to 1 of the way to the source). */
    public float density = 0.85f;
    /** How fast each sample along a ray fades. */
    public float decay = 0.95f;
    public float weight = 0.06f;
    /** Samples per pixel, at most 48. */
    public int samples = 32;
    /** Brightness where pixels start casting rays. */
    public float threshold = 0.6f;

    private World world;
    private EntityRef followed;

    public GodRays() {
        super(PostStage.WORLD, PostShaders.GOD_RAYS);
    }

    /** Follows an entity's {@code Transform}; returns this. */
    public GodRays follow(World world, int entity) {
        this.world = world;
        this.followed = world.ref(entity);
        return this;
    }

    @Override
    protected void uniforms(ShaderProgram s, PostContext context) {
        if (followed != null) {
            int e = followed.entity(world);
            Transform t = e == World.NONE ? null : world.get(e, Transform.class);
            if (t != null) {
                sourceX = t.position.x;
                sourceY = t.position.y;
            }
        }
        OrthographicCamera cam = context.worldCamera();
        float w = cam.viewportWidth * cam.zoom;
        float h = cam.viewportHeight * cam.zoom;
        float u = (sourceX - (cam.position.x - w / 2f)) / w;
        float v = (sourceY - (cam.position.y - h / 2f)) / h;
        float outside = Math.max(Math.max(-u, u - 1f), Math.max(-v, v - 1f));
        float fade = outside <= 0f ? 1f : Math.max(0f, 1f - outside / 0.3f);
        s.setUniformf("u_source", u, v);
        s.setUniformf("u_density", density);
        s.setUniformf("u_decay", decay);
        s.setUniformf("u_weight", weight);
        s.setUniformf("u_threshold", threshold);
        s.setUniformf("u_strength", amount * fade);
        s.setUniformf("u_samples", Math.max(1, Math.min(48, samples)));
    }

    @Override
    public boolean read(JsonValue v) {
        switch (v.name) {
            case "enabled" -> enabled = v.asBoolean();
            case "amount" -> amount = v.asFloat();
            case "sourceX" -> sourceX = v.asFloat();
            case "sourceY" -> sourceY = v.asFloat();
            case "density" -> density = v.asFloat();
            case "decay" -> decay = v.asFloat();
            case "weight" -> weight = v.asFloat();
            case "samples" -> samples = v.asInt();
            case "threshold" -> threshold = v.asFloat();
            default -> {
                return false;
            }
        }
        return true;
    }
}
