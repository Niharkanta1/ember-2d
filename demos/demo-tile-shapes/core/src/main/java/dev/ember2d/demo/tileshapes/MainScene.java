package dev.ember2d.demo.tileshapes;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.app.EngineContext;
import dev.ember2d.app.Scene;
import dev.ember2d.box2d.Box2dDebugSystem;
import dev.ember2d.box2d.Box2dSystem;
import dev.ember2d.box2d.OccludersFromRigidBodies;
import dev.ember2d.box2d.RigidBody;
import dev.ember2d.core.Log;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.input.Input;
import dev.ember2d.light.Light;
import dev.ember2d.light.Lighting;
import dev.ember2d.light.LightingSettings;
import dev.ember2d.render.RenderLayer;
import dev.ember2d.render.Renderer;
import dev.ember2d.render.SortMode;
import dev.ember2d.render.Sprite;
import dev.ember2d.render.SpriteRenderSystem;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.TileMapRenderer;
import dev.ember2d.ui.Ui;
import dev.ember2d.ui.UiSkins;

/**
 * One room whose slopes, half blocks, rock, pillars and plank get their shapes from the tileset (F-067):
 * <ul>
 *   <li>crates fall every second and tumble down the slopes in Box2D (Space drops one under the lamp);</li>
 *   <li>the lamp casts thin shadows from the pillars, and the crates' shadows move with them;</li>
 *   <li>the lamp flies a path planned on a grid four times finer than the tiles, round the pillars and over the rock;
 *       click or tap to send it somewhere; N shows the nav cells blocked by shapes; F3 shows the Box2D bodies.</li>
 * </ul>
 */
final class MainScene extends Scene {

    private static final Log LOG = Log.get("demo");
    private static final int MAX_CRATES = 14;
    private static final int DOTS = 64;
    private static final float CRATE_EVERY = 1f;

    private Input input;
    private Room room;
    private Box2dSystem physics;
    private Lighting lighting;
    private final Seeker seeker = new Seeker(4f);
    private final FloatArray plan = new FloatArray();
    private final IntArray crates = new IntArray();
    private final IntArray dots = new IntArray();
    private final IntArray marks = new IntArray();
    private final Vector2 pointer = new Vector2();
    private TextureRegion crateRegion;
    private int lamp;
    private int waypoint;
    private float crateTimer;
    private boolean showNav;

    @Override
    protected String assetGroup() {
        return "room";
    }

    @Override
    protected void enter(EngineContext context) {
        input = context.input();
        World world = world();
        Renderer r = context.renderer();
        r.setLayers(new RenderLayer("background", SortMode.NONE), new RenderLayer("world", SortMode.Z),
                new RenderLayer("lighting", SortMode.NONE), new RenderLayer("overlay", SortMode.NONE));
        TileMap map = TileMap.load(context.assets(), Room.MAP, r.pixelsPerUnit());
        room = new Room(map);
        r.camera().position.set(map.worldWidth() / 2f, map.worldHeight() / 2f);

        // The demo's sprites sit in the tileset image's second row.
        Texture sheet = map.tiled().getTileSets().getTile(1).getTextureRegion().getTexture();
        crateRegion = new TextureRegion(sheet, 0, 16, 10, 10);
        TextureRegion lampRegion = new TextureRegion(sheet, 16, 16, 8, 8);
        TextureRegion markRegion = new TextureRegion(sheet, 32, 16, 4, 4);   // one nav cell: 4 px
        TextureRegion dotRegion = new TextureRegion(sheet, 48, 16, 4, 4);

        physics = new Box2dSystem(world, context.events(), context.time(), 0f, -20f);
        int fixtures = room.physics(physics);
        world.addSystem(physics);
        SpriteRenderSystem sprites = new SpriteRenderSystem(world, r, context.assets(), context.time());
        world.addSystem(sprites);
        new TileMapRenderer(map, r, context.time()).attachTo(sprites);
        world.addSystem(new Box2dDebugSystem(world, physics, context.debug()));

        lighting = new Lighting(world, r, context.time(), new LightingSettings());
        lighting.environment().ambient.set(0.30f, 0.28f, 0.42f, 1f);
        lighting.environment().sun.enabled = false;
        int outlines = room.occluders(lighting.occluders());
        world.addSystem(new OccludersFromRigidBodies(world, ~0, 1));   // the crates
        lighting.attach(sprites);

        lamp = world.create();
        seeker.position.set(Room.WAYPOINTS[0], Room.WAYPOINTS[1]);
        world.add(lamp, new Transform()).teleport(seeker.position.x, seeker.position.y);
        Sprite lampSprite = world.add(lamp, new Sprite());
        lampSprite.region = lampRegion;
        lampSprite.origin.set(4f, 4f);
        lampSprite.layer = "overlay";
        Light light = world.add(lamp, new Light());
        light.color.set(1f, 0.85f, 0.55f, 1f);
        light.radius = 8f;
        light.sourceRadius = 0.15f;

        for (int i = 0; i < DOTS; i++) {
            dots.add(overlay(world, dotRegion, 2f, 2f));
        }
        float cell = room.nav.cellWidth();
        for (int y = 0; y < room.nav.height(); y++) {
            for (int x = 0; x < room.nav.width(); x++) {
                if (room.shapeBlocked(x, y)) {
                    int m = overlay(world, markRegion, 0f, 0f);
                    world.get(m, Transform.class).teleport(x * cell, y * room.nav.cellHeight());
                    marks.add(m);
                }
            }
        }
        flyTo(Room.WAYPOINTS[2], Room.WAYPOINTS[3]);
        waypoint = 1;

        Ui ui = ui();
        ui.setSkin(UiSkins.pixel(context.assets().get("font.pixel", BitmapFont.class)), true);
        ui.root().bottom();
        boolean android = Gdx.app.getType() == Application.ApplicationType.Android;
        String hint = android ? "Tap: send the lamp" : "Click: lamp  Space: crate  N: nav";
        ui.root().add(new Label(hint, ui.skin())).padBottom(4f);
        LOG.info("Tile shapes room: " + map.shapes().size() + " shapes, " + fixtures + " Box2D fixtures, " + outlines
                + " occluder outlines, nav grid " + room.nav.width() + "x" + room.nav.height());
    }

    private int overlay(World world, TextureRegion region, float originX, float originY) {
        int e = world.create();
        world.add(e, new Transform());
        Sprite s = world.add(e, new Sprite());
        s.region = region;
        s.origin.set(originX, originY);
        s.layer = "overlay";
        s.visible = false;
        return e;
    }

    /** Plans a flight from the lamp to (x, y) on the nav grid; false when (x, y) is blocked or unreachable. */
    private boolean flyTo(float x, float y) {
        if (!room.planner.find(seeker.position.x, seeker.position.y, x, y, plan)) {
            return false;
        }
        seeker.follow(plan);
        return true;
    }

    @Override
    protected void update(float delta) {
        if (input.justPressed("quit")) {
            Gdx.app.exit();
        }
        if (input.justPressed("nav")) {
            showNav = !showNav;
            for (int i = 0; i < marks.size; i++) {
                world().get(marks.get(i), Sprite.class).visible = showNav;
            }
        }
        if (input.pointerJustDown(0)) {
            input.pointerWorld(0, pointer);
            flyTo(pointer.x, pointer.y);
        }
        if (input.justPressed("drop")) {
            crate(seeker.position.x, seeker.position.y - 0.6f);
        }
        crateTimer += delta;
        if (crateTimer >= CRATE_EVERY) {
            crateTimer -= CRATE_EVERY;
            crate(MathUtils.random(1.5f, 18.5f), 9.3f);
        }
        if (seeker.update(delta)) {
            waypoint = (waypoint + 1) % (Room.WAYPOINTS.length / 2);
            flyTo(Room.WAYPOINTS[waypoint * 2], Room.WAYPOINTS[waypoint * 2 + 1]);
        }
        world().get(lamp, Transform.class).teleport(seeker.position.x, seeker.position.y);
        showPath();
    }

    private void crate(float x, float y) {
        World world = world();
        if (crates.size >= MAX_CRATES) {
            world.destroy(crates.removeIndex(0));
        }
        int e = world.create();
        world.add(e, new Transform()).teleport(x, y);
        Sprite s = world.add(e, new Sprite());
        s.region = crateRegion;
        s.origin.set(5f, 5f);
        RigidBody body = world.add(e, new RigidBody());
        body.width = 10f / 16f;
        body.height = 10f / 16f;
        body.friction = 0.5f;
        body.angularVelocity = MathUtils.random(-90f, 90f);   // degrees per second
        crates.add(e);
    }

    private void showPath() {
        int shown = 0;
        float px = seeker.position.x;
        float py = seeker.position.y;
        for (int i = seeker.next(); i * 2 < seeker.path.size && shown < dots.size; i++) {
            float x = seeker.path.get(i * 2);
            float y = seeker.path.get(i * 2 + 1);
            int steps = Math.max(1, Math.round(Vector2.dst(px, py, x, y) / 0.35f));
            for (int k = 1; k <= steps && shown < dots.size; k++) {
                float t = k / (float) steps;
                world().get(dots.get(shown), Transform.class).teleport(px + (x - px) * t, py + (y - py) * t);
                world().get(dots.get(shown), Sprite.class).visible = true;
                shown++;
            }
            px = x;
            py = y;
        }
        for (int i = shown; i < dots.size; i++) {
            world().get(dots.get(i), Sprite.class).visible = false;
        }
    }

    @Override
    protected void exit() {
        lighting.dispose();
        physics.dispose();
    }
}
