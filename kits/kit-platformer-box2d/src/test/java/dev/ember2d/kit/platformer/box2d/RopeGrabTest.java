package dev.ember2d.kit.platformer.box2d;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.assets.Assets;
import dev.ember2d.box2d.Box2dChains;
import dev.ember2d.box2d.Box2dKit;
import dev.ember2d.box2d.RevoluteJoint;
import dev.ember2d.box2d.RigidBody;
import dev.ember2d.data.ComponentRegistry;
import dev.ember2d.data.PrefabLibrary;
import dev.ember2d.ecs.World;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Grabbing a rope, swinging and jumping off (F-032, F-033, I-830). */
class RopeGrabTest extends Box2dMotorTest {

    final Map<String, JsonValue> files = new HashMap<>();
    final PrefabLibrary prefabs;

    RopeGrabTest() {
        ComponentRegistry registry = new ComponentRegistry();
        Box2dKit.register(registry);
        PlatformerBox2dKit.register(registry);
        Assets assets = (Assets) Proxy.newProxyInstance(Assets.class.getClassLoader(), new Class<?>[] {Assets.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "get" -> files.get((String) args[0]);
                    case "contains", "isLoaded" -> files.containsKey((String) args[0]);
                    case "path" -> "prefabs/" + args[0] + ".json";
                    default -> method.getReturnType() == boolean.class ? false
                            : method.getReturnType() == int.class ? 0 : null;
                });
        prefabs = new PrefabLibrary(registry, assets, events);
        // rope links collide only with the world (category 1), not with the hero (category 2)
        files.put("link", new JsonReader().parse("{ \"version\": 1, \"components\": { \"RigidBody\": {"
                + " \"width\": 0.5, \"height\": 0.1, \"density\": 1, \"category\": 4, \"mask\": 1 },"
                + " \"Grabbable\": {} } }"));
    }

    @Test
    void theHeroGrabsARopeSwingsAndJumpsOff() {
        floor(-20f, 40f);
        int[] rope = Box2dChains.rope(world, prefabs, World.NONE, 5f, 9f, World.NONE, 5f, 4f, 8, "link", 1f);
        int hero = hero(3f, H / 2f);
        world.get(hero, RigidBody.class).category = 2;
        world.add(hero, new RopeGrab());
        ticks(5);
        // run right and jump into the rope, holding up
        script.moveX = 1f;
        script.moveY = 1f;
        script.jump = true;
        RopeGrab grab = world.get(hero, RopeGrab.class);
        for (int i = 0; i < 60 && !grab.hanging(); i++) {
            tick();
        }
        assertThat(grab.hanging()).isTrue();
        assertThat(grab.held()).isIn((Object[]) java.util.Arrays.stream(rope).boxed().toArray(Integer[]::new));
        script.jump = false;
        script.moveY = 0f;
        ticks(3);
        assertThat(world.get(hero, RevoluteJoint.class).isMade()).isTrue();
        assertThat(motor.isHanging(hero)).isTrue();

        // pump the swing: left and right with the motion, the swing grows
        float minX = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE;
        for (int i = 0; i < 360; i++) {
            float vx = world.get(hero, RigidBody.class).velocity(new com.badlogic.gdx.math.Vector2()).x;
            script.moveX = Math.signum(vx);
            tick();
            if (i > 240) {
                minX = Math.min(minX, pos(hero).x);
                maxX = Math.max(maxX, pos(hero).x);
            }
        }
        assertThat(maxX - minX).as("swing width").isGreaterThan(3f);
        assertThat(body(hero).locked).isTrue();

        // jump off at the right end of a swing, moving right
        while (world.get(hero, RigidBody.class).velocity(new com.badlogic.gdx.math.Vector2()).x <= 2f) {
            script.moveX = Math.signum(world.get(hero, RigidBody.class)
                    .velocity(new com.badlogic.gdx.math.Vector2()).x);
            tick();
        }
        script.moveX = 1f;
        script.jump = true;
        tick();
        script.jump = false;
        assertThat(grab.hanging()).isFalse();
        assertThat(motor.isHanging(hero)).isFalse();
        assertThat(world.has(hero, RevoluteJoint.class)).isFalse();
        assertThat(body(hero).vx).isGreaterThan(2f);   // keeps the swing's speed
        float releaseX = pos(hero).x;
        script.moveX = 1f;   // holding the direction: no air braking
        ticks(180);
        assertThat(body(hero).grounded()).isTrue();
        assertThat(pos(hero).x).isGreaterThan(releaseX + 1f);
        assertThat(world.get(hero, RigidBody.class).gravityScale).isZero();
    }
}
