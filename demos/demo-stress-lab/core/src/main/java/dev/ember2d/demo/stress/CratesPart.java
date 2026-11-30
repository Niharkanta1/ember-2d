package dev.ember2d.demo.stress;

import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.app.EngineContext;
import dev.ember2d.core.Time;
import dev.ember2d.box2d.BodyShape;
import dev.ember2d.box2d.BodyType;
import dev.ember2d.box2d.Box2dSystem;
import dev.ember2d.box2d.RigidBody;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.event.EventBus;
import dev.ember2d.render.Sprite;
import dev.ember2d.render.SpriteRenderSystem;
import java.util.Random;

/** Box2D crates and balls raining into a walled arena (F-037, scene 1 and 2). */
final class CratesPart implements Part {

    static final float SIZE = 0.5f;   // 8 pixels at 16 pixels per unit

    private Box2dSystem physics;
    private World world;
    private Rectangle view;
    private TextureRegion crate;
    private TextureRegion ball;
    private final IntArray bodies = new IntArray();
    private final Random random = new Random(37);
    private boolean balls = true;
    private boolean sleeping = true;
    private int queued;

    @Override
    public String unit() {
        return "bodies";
    }

    Box2dSystem physics() {
        return physics;
    }

    @Override
    public void setUp(EngineContext context, World world, SpriteRenderSystem sprites, Rectangle view) {
        setUp(world, context.events(), context.time(), view,
                new TextureRegion(context.assets().get("tex.props_crate", Texture.class)),
                new TextureRegion(context.assets().get("tex.props_spiked-ball", Texture.class)));
    }

    /** Without the renderer and assets, for the headless smoke test (regions may be empty). */
    void setUp(World world, EventBus events, Time time, Rectangle view, TextureRegion crate, TextureRegion ball) {
        this.world = world;
        this.view = view;
        this.crate = crate;
        this.ball = ball;
        physics = new Box2dSystem(world, events, time, 0f, -20f);
        world.addSystem(physics);
        wall(view.x + view.width / 2f, view.y - 0.5f, view.width + 2f, 1f);                 // floor
        wall(view.x - 0.5f, view.y + view.height, 1f, view.height * 3f);                    // left
        wall(view.x + view.width + 0.5f, view.y + view.height, 1f, view.height * 3f);       // right
    }

    private void wall(float x, float y, float w, float h) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, y);
        RigidBody rb = world.add(e, new RigidBody());
        rb.type = BodyType.STATIC;
        rb.width = w;
        rb.height = h;
    }

    @Override
    public int count() {
        return bodies.size;
    }

    @Override
    public void add(int n) {
        queued += n;
    }

    /** Spawns the queued bodies from the top, at most 200 a frame, so a big press pours in instead of exploding. */
    @Override
    public void update(float delta) {
        int n = Math.min(queued, 200);
        queued -= n;
        for (int i = 0; i < n; i++) {
            spawn();
        }
        keepAwake();
    }

    private void spawn() {
        boolean round = balls && random.nextInt(3) == 0;
        int e = world.create();
        Transform t = world.add(e, new Transform());
        float x = view.x + SIZE + random.nextFloat() * (view.width - 2 * SIZE);
        float y = view.y + view.height + 1f + random.nextFloat() * 4f;
        t.teleport(x, y);
        t.rotation = random.nextFloat() * 360f;
        t.previousRotation = t.rotation;
        Sprite s = world.add(e, new Sprite());
        TextureRegion region = round ? ball : crate;
        s.region = region;
        s.z = round ? 1f : 0f;   // one z per texture: sprites batch per texture instead of switching every sprite
        s.origin.set(14f, round ? 14f : 12f);   // crate.png is 28 x 24, spiked-ball.png 28 x 28
        float scale = SIZE * 16f / (round ? 28f : 24f);
        t.scale.set(scale, scale);
        RigidBody rb = world.add(e, new RigidBody());
        if (round) {
            rb.shape = BodyShape.CIRCLE;
            rb.radius = SIZE / 2f;
        } else {
            rb.width = SIZE;
            rb.height = SIZE;
        }
        rb.friction = 0.5f;
        rb.velocityY = -4f;
        bodies.add(e);
    }

    @Override
    public void remove(int n) {
        queued = Math.max(0, queued - n);
        for (int i = 0; i < n && bodies.size > 0; i++) {
            world.destroy(bodies.pop());
        }
    }

    @Override
    public int step() {
        return 100;
    }

    @Override
    public float rampRate() {
        return 120f;
    }

    @Override
    public void stats(StringBuilder out) {
        int awake = 0;
        for (int i = 0; i < bodies.size; i++) {
            RigidBody rb = world.get(bodies.get(i), RigidBody.class);
            if (rb != null && rb.isAwake()) {
                awake++;
            }
        }
        out.append("awake ").append(awake).append("   falling in ").append(queued);
    }

    @Override
    public String[] options() {
        return new String[] {"balls", "sleeping"};
    }

    @Override
    public boolean option(int index) {
        return index == 0 ? balls : sleeping;
    }

    @Override
    public void toggle(int index) {
        if (index == 0) {
            balls = !balls;
        } else {
            sleeping = !sleeping;
        }
    }

    /** With sleeping off, a resting body gets a tiny impulse, which wakes it (the worst case: nothing ever rests). */
    private void keepAwake() {
        if (sleeping) {
            return;
        }
        for (int i = 0; i < bodies.size; i++) {
            RigidBody rb = world.get(bodies.get(i), RigidBody.class);
            if (rb != null && !rb.isAwake()) {
                rb.applyImpulse(0f, 0.0001f);
            }
        }
    }

    @Override
    public void dispose() {
        physics.dispose();
    }
}
