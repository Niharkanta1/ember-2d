package dev.ember2d.demo.physics;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.ecs.World;
import dev.ember2d.light.Lighting;
import dev.ember2d.light.LightingEnvironment;
import dev.ember2d.render.post.Bloom;
import dev.ember2d.render.post.ChromaticAberration;
import dev.ember2d.render.post.GodRays;
import dev.ember2d.render.post.PostEffect;
import dev.ember2d.render.post.PostProcessing;
import java.util.ArrayList;
import java.util.List;

/**
 * A level's look from its sidecar ({@code maps/level<N>.json}, F-036): ambient light and sun, post effects (the
 * engine reads them with {@code PostProcessing.addFromJson}), weather and whether the hero carries a lantern.
 */
final class LevelLook {

    final String weather;
    final boolean heroLight;
    /**
     * Whether lamps cast shadows: only where a wall behind catches them (a cave). Outdoors the backdrop is far away,
     * and shadows drawn on it do not match any light.
     */
    final boolean lampShadows;
    private final JsonValue json;

    LevelLook(JsonValue json) {
        this.json = json;
        weather = json.getString("weather", "none");
        heroLight = json.getBoolean("heroLight", false);
        lampShadows = json.getBoolean("lampShadows", false);
    }

    /** Ambient light and the sun. */
    void light(Lighting lighting) {
        LightingEnvironment env = lighting.environment();
        float[] a = json.get("ambient").asFloatArray();
        env.ambient.set(a[0], a[1], a[2], 1f);
        JsonValue sun = json.get("sun");
        env.sun.enabled = sun != null && !sun.isNull();
        if (env.sun.enabled) {
            float[] c = sun.get("color").asFloatArray();
            env.sun.color.set(c[0], c[1], c[2], 1f);
            env.sun.intensity = sun.getFloat("intensity", 0.6f);
            env.sun.angle = sun.getFloat("angle", 225f);
            env.sun.shadowLength = sun.getFloat("shadowLength", 4f);
            env.sun.sourceSpread = sun.getFloat("spread", 0.5f);
            env.sun.castShadows = sun.getBoolean("shadows", false);   // off: side-view shadows would cross the sky
        }
    }

    /**
     * The post chain at a quality: {@code Quality.OFF} adds nothing; {@code LOW} drops light shafts and aberration and
     * lightens bloom. God rays named {@code "follow": "<entity name>"} follow that entity.
     */
    List<PostEffect> post(PostProcessing post, World world, int quality) {
        List<PostEffect> added = new ArrayList<>();
        if (quality == Quality.OFF || json.get("post") == null) {
            return added;
        }
        JsonValue list = json.get("post");
        int before = post.effects().size();
        post.addFromJson(list);
        int i = 0;
        for (JsonValue item = list.child; item != null; item = item.next) {
            if (!item.getString("type", "").matches("Bloom|ColorGrade|Vignette|GodRays|ChromaticAberration|FilmGrain")) {
                continue;
            }
            PostEffect e = post.effects().get(before + i++);
            if (e instanceof GodRays rays && item.has("follow")) {
                int target = world.findByName(item.getString("follow"));
                if (target != World.NONE) {
                    rays.follow(world, target);
                }
            }
            added.add(e);
        }
        if (quality == Quality.LOW) {
            for (PostEffect e : added) {
                if (e instanceof GodRays rays) {
                    rays.enabled = false;
                } else if (e instanceof ChromaticAberration ca) {
                    ca.enabled = false;
                } else if (e instanceof Bloom bloom) {
                    bloom.iterations = 2;
                    bloom.scale = 0.25f;
                }
            }
        }
        return added;
    }

    Color background(Color out) {
        float[] b = json.get("background").asFloatArray();
        return out.set(b[0], b[1], b[2], 1f);
    }
}
