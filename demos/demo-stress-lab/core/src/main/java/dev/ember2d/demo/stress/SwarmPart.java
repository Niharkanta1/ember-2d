package dev.ember2d.demo.stress;

import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.animation.AnimationLibrary;
import dev.ember2d.animation.AnimationSystem;
import dev.ember2d.animation.Animator;
import dev.ember2d.app.EngineContext;
import dev.ember2d.core.Phase;
import dev.ember2d.ecs.EntitySystem;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.render.LayerContent;
import dev.ember2d.render.MaterialLibrary;
import dev.ember2d.render.Sprite;
import dev.ember2d.render.SpriteRenderSystem;
import java.util.Random;

/**
 * Animated sprites running and bouncing around the view (F-037, scene 3). Options: Y-sort, rotation and scale, five
 * textures instead of one, a material on every sprite, and the raw libGDX baseline (the same sprites moved, animated
 * and drawn from plain arrays with the batch, no ECS).
 */
final class SwarmPart implements Part {

    static final String[] KINDS = {"frog", "pig", "bunny", "chicken", "mushroom"};
    static final int[] FRAMES = {12, 12, 12, 14, 16};
    static final int[][] SIZES = {{32, 32}, {36, 30}, {34, 44}, {32, 34}, {32, 32}};
    static final float FRAME_TIME = 0.05f;

    private World world;
    private Rectangle view;
    private float ppu;
    private final IntArray entities = new IntArray();
    private final Random random = new Random(1000);
    private boolean ySort;
    private boolean spin;
    private boolean mixed;
    private boolean material;
    private boolean raw;
    private DriftSystem drift;
    private AnimationSystem animation;
    private TextureRegion[][] frames;
    // the raw baseline: plain arrays
    private float[] rx = new float[1024];
    private float[] ry = new float[1024];
    private float[] rvx = new float[1024];
    private float[] rvy = new float[1024];
    private float[] rt = new float[1024];
    private int[] rk = new int[1024];
    private int rawCount;

    @Override
    public String unit() {
        return "sprites";
    }

    @Override
    public void setUp(EngineContext context, World world, SpriteRenderSystem sprites, Rectangle view) {
        this.world = world;
        this.view = view;
        this.ppu = context.renderer().pixelsPerUnit();
        drift = new DriftSystem(world, view);
        world.addSystem(drift);
        AnimationLibrary clips = new AnimationLibrary(context.assets());
        animation = new AnimationSystem(world, clips, context.events());
        world.addSystem(animation);
        frames = new TextureRegion[KINDS.length][];
        for (int k = 0; k < KINDS.length; k++) {
            Texture t = context.assets().get("tex.swarm_" + KINDS[k], Texture.class);
            frames[k] = new TextureRegion[FRAMES[k]];
            for (int f = 0; f < FRAMES[k]; f++) {
                frames[k][f] = new TextureRegion(t, f * SIZES[k][0], 0, SIZES[k][0], SIZES[k][1]);
            }
        }
        sprites.addLayerContent(new RawDraw());
    }

    @Override
    public int count() {
        return raw ? rawCount : entities.size;
    }

    @Override
    public void add(int n) {
        for (int i = 0; i < n; i++) {
            int kind = mixed ? random.nextInt(KINDS.length) : 0;
            float x = view.x + random.nextFloat() * view.width;
            float y = view.y + random.nextFloat() * view.height;
            float angle = random.nextFloat() * MathUtils.PI2;
            float speed = 1.5f + random.nextFloat() * 3f;
            if (raw) {
                addRaw(kind, x, y, MathUtils.cos(angle) * speed, MathUtils.sin(angle) * speed);
            } else {
                addEntity(kind, x, y, MathUtils.cos(angle) * speed, MathUtils.sin(angle) * speed);
            }
        }
    }

    private void addEntity(int kind, float x, float y, float vx, float vy) {
        int e = world.create();
        Transform t = world.add(e, new Transform());
        t.teleport(x, y);
        Sprite s = world.add(e, new Sprite());
        s.layer = ySort ? "sorted" : "world";
        s.origin.set(SIZES[kind][0] / 2f, 0f);
        s.flipX = vx < 0f;
        if (material) {
            s.materialId = MaterialLibrary.DISSOLVE;
        }
        Animator a = world.add(e, new Animator());
        a.clipSet = "anim.swarm";
        a.clip = KINDS[kind];
        a.speed = 0.8f + random.nextFloat() * 0.4f;
        Drift d = world.add(e, new Drift());
        d.vx = vx;
        d.vy = vy;
        d.spin = spin ? 60f + random.nextFloat() * 120f : 0f;
        if (spin) {
            float sc = 0.6f + random.nextFloat() * 0.8f;
            t.scale.set(sc, sc);
        }
        entities.add(e);
    }

    private void addRaw(int kind, float x, float y, float vx, float vy) {
        if (rawCount == rx.length) {
            int n = rx.length * 2;
            rx = java.util.Arrays.copyOf(rx, n);
            ry = java.util.Arrays.copyOf(ry, n);
            rvx = java.util.Arrays.copyOf(rvx, n);
            rvy = java.util.Arrays.copyOf(rvy, n);
            rt = java.util.Arrays.copyOf(rt, n);
            rk = java.util.Arrays.copyOf(rk, n);
        }
        rx[rawCount] = x;
        ry[rawCount] = y;
        rvx[rawCount] = vx;
        rvy[rawCount] = vy;
        rt[rawCount] = random.nextFloat();
        rk[rawCount] = kind;
        rawCount++;
    }

    @Override
    public void remove(int n) {
        if (raw) {
            rawCount = Math.max(0, rawCount - n);
            return;
        }
        for (int i = 0; i < n && entities.size > 0; i++) {
            world.destroy(entities.pop());
        }
    }

    @Override
    public int step() {
        return 500;
    }

    @Override
    public float rampRate() {
        return 1000f;
    }

    /** The raw baseline moves and animates in the frame, as the ECS path does across its systems. */
    @Override
    public void update(float delta) {
        if (!raw) {
            return;
        }
        float x0 = view.x;
        float y0 = view.y;
        float x1 = view.x + view.width;
        float y1 = view.y + view.height;
        for (int i = 0; i < rawCount; i++) {
            rx[i] += rvx[i] * delta;
            ry[i] += rvy[i] * delta;
            if (rx[i] < x0 && rvx[i] < 0f || rx[i] > x1 && rvx[i] > 0f) {
                rvx[i] = -rvx[i];
            }
            if (ry[i] < y0 && rvy[i] < 0f || ry[i] > y1 && rvy[i] > 0f) {
                rvy[i] = -rvy[i];
            }
            rt[i] += delta;
        }
    }

    /** Draws the raw baseline in the world layer: one batch draw per sprite, as the ECS path does. */
    private final class RawDraw implements LayerContent {
        @Override
        public void drawLayer(String layer, Batch batch) {
            if (!raw || !layer.equals("world")) {
                return;
            }
            for (int i = 0; i < rawCount; i++) {
                int k = rk[i];
                TextureRegion[] f = frames[k];
                TextureRegion region = f[(int) (rt[i] / FRAME_TIME) % f.length];
                float w = SIZES[k][0] / ppu;
                float h = SIZES[k][1] / ppu;
                float x = rx[i] - w / 2f;
                if (rvx[i] < 0f) {
                    batch.draw(region, x + w, ry[i], -w, h);
                } else {
                    batch.draw(region, x, ry[i], w, h);
                }
            }
        }
    }

    @Override
    public void stats(StringBuilder out) {
        out.append(raw ? "raw libGDX: arrays + SpriteBatch, no ECS" : "ECS: Transform, Sprite, Animator, Drift");
    }

    @Override
    public String[] options() {
        return new String[] {"Y-sort", "spin+scale", "5 textures", "material", "raw libGDX"};
    }

    @Override
    public boolean option(int index) {
        return switch (index) {
            case 0 -> ySort;
            case 1 -> spin;
            case 2 -> mixed;
            case 3 -> material;
            default -> raw;
        };
    }

    /** Options rebuild the swarm with the same count, so each comparison is like for like. */
    @Override
    public void toggle(int index) {
        int n = count();
        clear();
        switch (index) {
            case 0 -> ySort = !ySort;
            case 1 -> spin = !spin;
            case 2 -> mixed = !mixed;
            case 3 -> material = !material;
            default -> raw = !raw;
        }
        drift.enabled = !raw;
        animation.enabled = !raw;
        random.setSeed(1000);
        add(n);
    }

    private void clear() {
        for (int i = 0; i < entities.size; i++) {
            world.destroy(entities.get(i));
        }
        entities.clear();
        rawCount = 0;
    }

    /** Moves, bounces and spins entities with a {@link Drift} (FIXED). */
    static final class DriftSystem extends EntitySystem {
        private final Rectangle view;

        DriftSystem(World world, Rectangle view) {
            super(Phase.FIXED, world.family(Transform.class, Drift.class, Sprite.class));
            this.view = view;
        }

        @Override
        protected void process(int entity, float delta) {
            Transform t = world().get(entity, Transform.class);
            Drift d = world().get(entity, Drift.class);
            t.position.x += d.vx * delta;
            t.position.y += d.vy * delta;
            if (t.position.x < view.x && d.vx < 0f || t.position.x > view.x + view.width && d.vx > 0f) {
                d.vx = -d.vx;
                world().get(entity, Sprite.class).flipX = d.vx < 0f;
            }
            if (t.position.y < view.y && d.vy < 0f || t.position.y > view.y + view.height && d.vy > 0f) {
                d.vy = -d.vy;
            }
            if (d.spin != 0f) {
                t.rotation += d.spin * delta;
            }
        }
    }
}
