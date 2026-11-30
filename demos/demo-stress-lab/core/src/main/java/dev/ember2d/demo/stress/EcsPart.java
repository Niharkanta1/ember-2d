package dev.ember2d.demo.stress;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.app.EngineContext;
import dev.ember2d.core.Phase;
import dev.ember2d.ecs.EntitySystem;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.render.SpriteRenderSystem;
import java.util.Random;

/**
 * Plain entities and three logic systems, nothing drawn (F-037, scene 7): the cost of the ECS itself. Each entity has
 * a Transform, a Drift and a Pulse; the systems move them, bounce them and count pulses.
 */
final class EcsPart implements Part {

    private World world;
    private Rectangle view;
    private final IntArray entities = new IntArray();
    private final Random random = new Random(7);
    private long pulses;

    long pulses() {
        return pulses;
    }

    /** A counter the third system ticks. */
    public static final class Pulse {
        public float phase;
        public int beats;
    }

    @Override
    public String unit() {
        return "entities";
    }

    @Override
    public void setUp(EngineContext context, World world, SpriteRenderSystem sprites, Rectangle view) {
        setUp(world, view);
    }

    /** Without an engine context, for the headless smoke test. */
    void setUp(World world, Rectangle view) {
        this.world = world;
        this.view = view;
        world.addSystem(new Move(world));
        world.addSystem(new Bounce(world));
        world.addSystem(new Beat(world));
    }

    @Override
    public int count() {
        return entities.size;
    }

    @Override
    public void add(int n) {
        for (int i = 0; i < n; i++) {
            int e = world.create();
            world.add(e, new Transform()).teleport(view.x + random.nextFloat() * view.width,
                    view.y + random.nextFloat() * view.height);
            Drift d = world.add(e, new Drift());
            float a = random.nextFloat() * MathUtils.PI2;
            d.vx = MathUtils.cos(a) * 3f;
            d.vy = MathUtils.sin(a) * 3f;
            world.add(e, new Pulse()).phase = random.nextFloat();
            entities.add(e);
        }
    }

    @Override
    public void remove(int n) {
        for (int i = 0; i < n && entities.size > 0; i++) {
            world.destroy(entities.pop());
        }
    }

    @Override
    public int step() {
        return 10000;
    }

    @Override
    public float rampRate() {
        return 20000f;
    }

    @Override
    public void stats(StringBuilder out) {
        out.append("3 systems: move, bounce, pulse   pulses ").append(pulses);
    }

    private final class Move extends EntitySystem {
        Move(World world) {
            super(Phase.FIXED, world.family(Transform.class, Drift.class));
        }

        @Override
        protected void process(int entity, float delta) {
            Transform t = world().get(entity, Transform.class);
            Drift d = world().get(entity, Drift.class);
            t.position.x += d.vx * delta;
            t.position.y += d.vy * delta;
        }
    }

    private final class Bounce extends EntitySystem {
        Bounce(World world) {
            super(Phase.FIXED, world.family(Transform.class, Drift.class));
        }

        @Override
        protected void process(int entity, float delta) {
            Transform t = world().get(entity, Transform.class);
            Drift d = world().get(entity, Drift.class);
            if (t.position.x < view.x && d.vx < 0f || t.position.x > view.x + view.width && d.vx > 0f) {
                d.vx = -d.vx;
            }
            if (t.position.y < view.y && d.vy < 0f || t.position.y > view.y + view.height && d.vy > 0f) {
                d.vy = -d.vy;
            }
        }
    }

    private final class Beat extends EntitySystem {
        Beat(World world) {
            super(Phase.FIXED, world.family(Pulse.class));
        }

        @Override
        protected void process(int entity, float delta) {
            Pulse p = world().get(entity, Pulse.class);
            p.phase += delta;
            if (p.phase >= 1f) {
                p.phase -= 1f;
                p.beats++;
                pulses++;
            }
        }
    }
}
