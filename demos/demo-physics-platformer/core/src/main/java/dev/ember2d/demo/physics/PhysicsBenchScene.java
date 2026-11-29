package dev.ember2d.demo.physics;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.Rectangle;
import dev.ember2d.app.EngineContext;
import dev.ember2d.app.Scene;
import dev.ember2d.box2d.BodyShape;
import dev.ember2d.box2d.Box2dDebugSystem;
import dev.ember2d.box2d.Box2dSystem;
import dev.ember2d.box2d.OccludersFromRigidBodies;
import dev.ember2d.box2d.RigidBody;
import dev.ember2d.camera.CameraFollow;
import dev.ember2d.camera.CameraFollowSystem;
import dev.ember2d.collision.TileGrid;
import dev.ember2d.core.Log;
import dev.ember2d.core.Phase;
import dev.ember2d.ecs.EntitySystem;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.kit.platformer.PlatformerSystem;
import dev.ember2d.kit.platformer.box2d.Box2dMotor;
import dev.ember2d.light.Light;
import dev.ember2d.light.Lighting;
import dev.ember2d.light.LightingSettings;
import dev.ember2d.light.Occluders;
import dev.ember2d.render.LayerContent;
import dev.ember2d.render.RenderLayer;
import dev.ember2d.render.SortMode;
import dev.ember2d.render.Sprite;
import dev.ember2d.render.SpriteRenderSystem;

/**
 * The S-06 physics bench (F-032, F-036), kept from the spike: a walled tile arena with {@code bench.bodies} dynamic
 * bodies (default 200; boxes and spiked balls), the hero on the Box2D motor (playable), and with {@code bench.lights}
 * 1 (default) dusk lighting with two shadowed lamps and the level's post effects at the saved quality. Every two
 * seconds it logs the average cost of a fixed step's physics (motor and Box2D) and the awake bodies, under the
 * category {@code bench}. Started from the main menu (Bench) or with {@code -Dbench.physics=1}.
 */
final class PhysicsBenchScene extends Scene {

    private static final Log LOG = Log.get("bench");
    private static final int W = 80;
    private static final int H = 30;

    private Box2dSystem physics;
    private Lighting lighting;
    private Texture tile;
    private long nanos;
    private int steps;
    private float logTimer;

    static boolean requested() {
        return System.getProperty("bench.physics") != null;
    }

    static int prop(String name, int def) {
        String v = System.getProperty("bench." + name);
        return v == null ? def : Integer.parseInt(v.trim());
    }

    /** Level 1's group: the bench borrows its look (post effects). */
    @Override
    protected String assetGroup() {
        return "level1";
    }

    private FrameLog frames;

    @Override
    protected void enter(EngineContext context) {
        frames = new FrameLog("bench");
        World world = world();
        context.renderer().setLayers(new RenderLayer("world", SortMode.Z), new RenderLayer("lighting", SortMode.NONE));
        TileGrid grid = new TileGrid(W, H, 1f, 1f);
        for (int x = 0; x < W; x++) {
            grid.setSolid(x, 0, true);
        }
        for (int y = 0; y < H; y++) {
            grid.setSolid(0, y, true);
            grid.setSolid(W - 1, y, true);
        }
        physics = new Box2dSystem(world, context.events(), context.time(), 0f, -20f);
        physics.addTileGrid(grid);
        Box2dMotor motor = new Box2dMotor(physics);
        world.addSystem(new Stopwatch(world, true));
        world.addSystem(new PlatformerSystem(world, motor, context.input(), context.events()));
        world.addSystem(physics);
        world.addSystem(new Stopwatch(world, false) { });   // a class of its own: one system per class
        world.addSystem(new CameraFollowSystem(world, context.renderer().camera(), context.time()));
        SpriteRenderSystem sprites = new SpriteRenderSystem(world, context.renderer(), context.assets(),
                context.time());
        world.addSystem(sprites);
        world.addSystem(new Box2dDebugSystem(world, physics, context.debug()));

        Pixmap p = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
        p.setColor(Color.WHITE);
        p.fill();
        tile = new Texture(p);
        p.dispose();
        TextureRegion white = new TextureRegion(tile);
        sprites.addLayerContent(new LayerContent() {
            @Override
            public void drawLayer(String layer, Batch batch) {
                if (layer.equals("world")) {
                    batch.setColor(0.35f, 0.3f, 0.32f, 1f);
                    batch.draw(white, 0f, 0f, W, 1f);
                    batch.draw(white, 0f, 0f, 1f, H);
                    batch.draw(white, W - 1f, 0f, 1f, H);
                    batch.setColor(Color.WHITE);
                }
            }
        });

        int bodies = prop("bodies", 200);
        for (int i = 0; i < bodies; i++) {
            boolean ball = i % 3 == 0;
            int e = world.create();
            world.add(e, new Transform()).teleport(2f + (i % 40) * 1.8f, 2f + (i / 40) * 1.5f);
            Sprite s = world.add(e, new Sprite());
            s.regionId = ball ? "tex.props_spiked-ball" : "tex.props_crate";
            s.origin.set(14f, ball ? 14f : 12f);
            RigidBody rb = world.add(e, new RigidBody());
            rb.shape = ball ? BodyShape.CIRCLE : BodyShape.BOX;
            rb.width = 1.25f;
            rb.height = 1.25f;
            rb.radius = 0.8f;
        }
        int hero = context.prefabs().spawn(world, "player", 40f, 12f);
        int camera = world.create();
        CameraFollow follow = world.add(camera, new CameraFollow());
        follow.target = world.ref(hero);
        follow.bounds = new Rectangle(0f, 0f, W, H);

        if (prop("lights", 1) == 1) {
            lighting = new Lighting(world, context.renderer(), context.time(), new LightingSettings());
            lighting.environment().ambient.set(0.35f, 0.3f, 0.45f, 1f);
            Occluders.fromTileGrid(lighting.occluders(), grid, 1);
            world.addSystem(new OccludersFromRigidBodies(world, ~0, 1));
            lamp(world, W * 0.3f, H - 4f, new Color(1f, 0.8f, 0.55f, 1f));
            lamp(world, W * 0.7f, H - 4f, new Color(0.65f, 0.8f, 1f, 1f));
            lighting.attach(sprites);
            new LevelLook(context.assets().get("look.level1", com.badlogic.gdx.utils.JsonValue.class))
                    .post(context.renderer().post(), world, Quality.post(context.saves().global()));
        }
        LOG.info("physics bench: " + bodies + " bodies, lights " + (lighting != null));
    }

    private static void lamp(World world, float x, float y, Color color) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, y);
        Light l = world.add(e, new Light());
        l.color.set(color);
        l.radius = 30f;
        l.castShadows = true;
    }

    /** Times the motor and the Box2D step: started before the platformer system, stopped after the physics. */
    private class Stopwatch extends EntitySystem {
        private final boolean start;

        Stopwatch(World world, boolean start) {
            super(Phase.FIXED, world.family(Stopwatch.class));
            this.start = start;
        }

        @Override
        protected void begin() {
            if (start) {
                stopwatchStart = System.nanoTime();
            } else {
                nanos += System.nanoTime() - stopwatchStart;
                steps++;
            }
        }

        @Override
        protected void process(int entity, float delta) {
        }
    }

    private long stopwatchStart;

    @Override
    protected void update(float delta) {
        frames.frame();
        logTimer += delta;
        if (logTimer >= 2f && steps > 0) {
            int awake = 0;
            com.badlogic.gdx.utils.IntArray list = world().family(RigidBody.class).entities();
            for (int i = 0; i < list.size; i++) {
                if (world().get(list.get(i), RigidBody.class).isAwake()) {
                    awake++;
                }
            }
            LOG.info(String.format(java.util.Locale.ROOT, "physics %.3f ms per step (%d steps), %d bodies awake",
                    nanos / 1e6 / steps, steps, awake));
            logTimer = 0f;
            nanos = 0L;
            steps = 0;
        }
    }

    @Override
    protected void exit() {
        context().renderer().post().clear();
        if (lighting != null) {
            lighting.dispose();
        }
        physics.dispose();
        tile.dispose();
    }
}
