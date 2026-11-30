package dev.ember2d.demo.stress;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.box2d.RigidBody;
import dev.ember2d.core.Phase;
import dev.ember2d.core.internal.TimeState;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.event.internal.DefaultEventBus;
import dev.ember2d.render.Sprite;
import org.junit.jupiter.api.Test;

/**
 * The loads headless (F-037): crates poured into the arena with real Box2D, the swarm's drift and the ECS load, each
 * stepped with fixed steps. Nothing escapes the view or falls through the floor.
 */
class PartsSmokeTest {

    static {
        com.badlogic.gdx.utils.GdxNativesLoader.load();
    }

    static final float DT = 1f / 60f;
    static final Rectangle VIEW = new Rectangle(0f, 0f, 40f, 20.75f);

    final World world = new World(false);
    final TimeState time = new TimeState(DT);

    void step(int steps, Part part) {
        for (int i = 0; i < steps; i++) {
            if (part != null) {
                part.update(DT);
            }
            world.runPhase(Phase.FIXED, time);
        }
    }

    @Test
    void aThousandCratesPourInAndStayInTheArena() {
        CratesPart crates = new CratesPart();
        crates.setUp(world, new DefaultEventBus(false), time, VIEW, new TextureRegion(), new TextureRegion());
        try {
            crates.add(1000);
            step(600, crates);   // 200 a frame pour in over 5 frames, then 10 s to settle
            assertThat(crates.count()).isEqualTo(1000);
            assertThat(crates.physics().bodyCount()).as("bodies and the three walls").isEqualTo(1003);
            IntArray all = world.family(RigidBody.class, Sprite.class).entities();
            int inside = 0;
            for (int i = 0; i < all.size; i++) {
                Transform t = world.get(all.get(i), Transform.class);
                if (t.position.x > VIEW.x && t.position.x < VIEW.x + VIEW.width && t.position.y > VIEW.y - 0.1f) {
                    inside++;
                }
            }
            assertThat(inside).as("none fell through the floor or out of the walls").isEqualTo(1000);
            crates.remove(400);
            step(1, crates);
            assertThat(crates.count()).isEqualTo(600);
            assertThat(crates.physics().bodyCount()).isEqualTo(603);
        } finally {
            crates.dispose();
        }
    }

    @Test
    void theEcsLoadMovesBouncesAndPulses() {
        EcsPart ecs = new EcsPart();
        ecs.setUp(world, VIEW);
        ecs.add(10000);
        step(300, ecs);   // 5 s
        assertThat(ecs.count()).isEqualTo(10000);
        assertThat(ecs.pulses()).as("one pulse a second each").isBetween(40000L, 50000L);
        IntArray all = world.family(Transform.class, Drift.class).entities();
        for (int i = 0; i < all.size; i++) {
            Transform t = world.get(all.get(i), Transform.class);
            assertThat(t.position.x).isBetween(VIEW.x - 0.1f, VIEW.x + VIEW.width + 0.1f);
            assertThat(t.position.y).isBetween(VIEW.y - 0.1f, VIEW.y + VIEW.height + 0.1f);
        }
        ecs.remove(2500);
        assertThat(ecs.count()).isEqualTo(7500);
    }

    @Test
    void theSwarmDriftsAndBouncesInsideTheView() {
        world.addSystem(new SwarmPart.DriftSystem(world, VIEW));
        for (int i = 0; i < 1000; i++) {
            int e = world.create();
            world.add(e, new Transform()).teleport(VIEW.x + (i % 40) + 0.5f, VIEW.y + (i / 40) * 0.5f + 0.2f);
            world.add(e, new Sprite()).flipX = i % 2 != 0;
            Drift d = world.add(e, new Drift());
            d.vx = (i % 2 == 0 ? 1 : -1) * 4f;
            d.vy = (i % 3 == 0 ? 1 : -1) * 3f;
            d.spin = 90f;
        }
        step(600, null);
        IntArray all = world.family(Transform.class, Drift.class).entities();
        for (int i = 0; i < all.size; i++) {
            Transform t = world.get(all.get(i), Transform.class);
            assertThat(t.position.x).isBetween(VIEW.x - 0.1f, VIEW.x + VIEW.width + 0.1f);
            assertThat(t.position.y).isBetween(VIEW.y - 0.1f, VIEW.y + VIEW.height + 0.1f);
            assertThat(world.get(all.get(i), Sprite.class).flipX).as("faces its direction")
                    .isEqualTo(world.get(all.get(i), Drift.class).vx < 0f);
        }
    }
}
