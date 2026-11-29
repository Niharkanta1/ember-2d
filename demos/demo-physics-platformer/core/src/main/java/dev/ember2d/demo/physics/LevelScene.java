package dev.ember2d.demo.physics;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember2d.animation.AnimationLibrary;
import dev.ember2d.animation.AnimationSystem;
import dev.ember2d.animation.AsmLibrary;
import dev.ember2d.animation.AsmSystem;
import dev.ember2d.app.EngineContext;
import dev.ember2d.app.Scene;
import dev.ember2d.app.Transition;
import dev.ember2d.audio.Audio;
import dev.ember2d.box2d.BodyBroken;
import dev.ember2d.box2d.Box2dDebugSystem;
import dev.ember2d.box2d.Box2dSystem;
import dev.ember2d.box2d.EnteredWater;
import dev.ember2d.box2d.OccludersFromRigidBodies;
import dev.ember2d.camera.CameraFollow;
import dev.ember2d.camera.CameraFollowSystem;
import dev.ember2d.collision.Collision;
import dev.ember2d.collision.CollisionDebugSystem;
import dev.ember2d.collision.CollisionSystem;
import dev.ember2d.core.Log;
import dev.ember2d.data.MapSpawner;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.input.Input;
import dev.ember2d.kit.platformer.Jumped;
import dev.ember2d.kit.platformer.PatrollerSystem;
import dev.ember2d.kit.platformer.PlatformerBody;
import dev.ember2d.kit.platformer.PlatformerSystem;
import dev.ember2d.kit.platformer.box2d.Box2dMotor;
import dev.ember2d.kit.platformer.box2d.RopeGrabSystem;
import dev.ember2d.light.Light;
import dev.ember2d.light.Lighting;
import dev.ember2d.light.LightingSettings;
import dev.ember2d.light.Occluders;
import dev.ember2d.render.RenderLayer;
import dev.ember2d.render.Renderer;
import dev.ember2d.render.SortMode;
import dev.ember2d.render.Sprite;
import dev.ember2d.render.SpriteRenderSystem;
import dev.ember2d.render.TextRenderer;
import dev.ember2d.render.WaterReflection;
import dev.ember2d.render.post.ChromaticAberration;
import dev.ember2d.render.post.ColorGrade;
import dev.ember2d.save.SaveData;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.TileMapRenderer;
import dev.ember2d.ui.ConfirmDialog;
import dev.ember2d.ui.HudCounter;
import dev.ember2d.ui.MenuList;
import dev.ember2d.ui.Ui;

/**
 * A level of the physics platformer demo (F-036), edited in Tiled ({@code maps/level<N>.tmx}) with a sidecar for its
 * look ({@code maps/level<N>.json}).
 * <ul>
 *   <li>The hero is the platformer kit on Box2D (F-032): it pushes crates (slower when heavy), rides lifts, tips
 *       seesaws, crosses rope bridges, grabs ropes (hold up in the air) and swims.</li>
 *   <li>Physics props (F-033) come from map objects: crates, seesaws, rope bridges and chain lamps, water that floats
 *       light crates, boards a heavy crate breaks, a door held open by weight on its plate, spiked balls rolling down
 *       a ramp. Pigs keep the kinematic motor; a falling crate crushes them.</li>
 *   <li>Looks: lighting with a sun, the hero's lantern and swinging lamps (F-031), post-processing (F-034), wind in the
 *       grass, dissolving pigs, scrolling waterfalls and water that mirrors the cave (F-035), rain and lightning.</li>
 *   <li>Pause, results, settings (with post quality and lights), touch controls and saves as in the platformer demo.
 *       F1 opens the dev tools (Lighting and Post panels), F3 shows the bodies and colliders.</li>
 * </ul>
 */
final class LevelScene extends Scene {

    private static final Log LOG = Log.get("demo");

    private Input input;
    private int player;
    private int lantern = World.NONE;
    private LevelSystem level;
    private Box2dSystem physics;
    private Lighting lighting;
    private WaterReflection reflection;
    private WeatherSystem weather;
    private Texture pixelTexture;
    private HudCounter time;
    private HudCounter deaths;
    private HudCounter fruit;
    private Label hint;
    private Table pausePanel;
    private final Levels.Level info;
    private boolean paused;

    /** Level {@code number}, 1 to {@link Levels#count()}. */
    LevelScene(int number) {
        this.info = Levels.get(number);
    }

    @Override
    protected String assetGroup() {
        return info.group();
    }

    private FrameLog frames;

    @Override
    protected void enter(EngineContext context) {
        frames = new FrameLog(info.title());
        World world = world();
        input = context.input();
        Renderer r = context.renderer();
        r.setLayers(new RenderLayer("background", SortMode.NONE), new RenderLayer("world", SortMode.Z),
                new RenderLayer("water", SortMode.NONE), new RenderLayer("lighting", SortMode.NONE),
                new RenderLayer("foreground", SortMode.NONE));
        TileMap map = TileMap.load(context.assets(), info.mapId(), r.pixelsPerUnit());
        LevelLook look = new LevelLook(context.assets().get(info.lookId(), JsonValue.class));
        Pixmap white = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
        white.setColor(Color.WHITE);
        white.fill();
        pixelTexture = new Texture(white);
        white.dispose();
        TextureRegion pixel = new TextureRegion(pixelTexture);
        context.assets().get("tex.props_waterfall", Texture.class)
                .setWrap(Texture.TextureWrap.Repeat, Texture.TextureWrap.Repeat);   // material.scroll needs it

        // Two worlds share the tiles: Box2D for the hero and the props, kinematic collision for pigs and triggers.
        Collision collision = new Collision(world, context.events());
        collision.addTileGrid(map.collision(), 0);
        physics = new Box2dSystem(world, context.events(), context.time(), 0f, -20f);
        physics.addTileGrid(map.collision());
        physics.setPrefabs(context.prefabs());

        new MapSpawner(context.prefabs()).spawn(world, map);
        LevelProps.bounds(world, map.bounds(new Rectangle()));
        player = world.findByName("player");
        String at = System.getProperty("demo.at");   // dev runs: start further in (-Ddemo.at=60, in tiles)
        if (at != null) {
            float x = Float.parseFloat(at.trim());
            world.get(player, Transform.class).teleport(x, world.get(player, Transform.class).position.y + 4f);
        }
        world.get(world.findByName("camera"), CameraFollow.class).bounds = map.bounds(new Rectangle());
        LevelProps.ropes(world, context.prefabs());
        IntArray water = LevelProps.water(world, pixel, r.pixelsPerUnit());
        LevelProps.windInTheGrass(world);

        Box2dMotor motor = new Box2dMotor(physics);
        world.addSystem(new PropsSystem(world, physics, context.prefabs(), context.time()));   // lift velocities first
        world.addSystem(new PatrollerSystem(world, collision));
        world.addSystem(new RopeGrabSystem(world, motor, input));
        world.addSystem(new PlatformerSystem(world, motor, input, context.events()));
        world.addSystem(physics);                                       // the step, after every velocity is set
        world.addSystem(new CollisionSystem(world, collision));
        level = new LevelSystem(world, collision, physics, context.events());
        world.addSystem(level);
        world.addSystem(new CameraFollowSystem(world, r.camera(), context.time()));
        AnimationLibrary clips = new AnimationLibrary(context.assets());
        world.addSystem(new AsmSystem(world, new AsmLibrary(context.assets(), clips), context.events()));
        world.addSystem(new AnimationSystem(world, clips, context.events()));
        SpriteRenderSystem sprites = new SpriteRenderSystem(world, r, context.assets(), context.time());
        world.addSystem(sprites);
        new TileMapRenderer(map, r, context.time()).attachTo(sprites);
        new TextRenderer(world, r, context.assets(), context.time()).attachTo(sprites);
        world.addSystem(new Box2dDebugSystem(world, physics, context.debug()));
        world.addSystem(new CollisionDebugSystem(world, collision, context.debug(), r));

        SaveData global = context.saves().global();
        light(context, world, map, sprites, look, global);
        if (water.size > 0) {
            float top = 0f;
            for (int i = 0; i < water.size; i++) {
                Water w = world.get(water.get(i), Water.class);
                top = Math.max(top, world.get(water.get(i), Transform.class).position.y + w.height);
            }
            reflection = new WaterReflection(r, sprites, "water", top, 0.5f);
            r.addPass(reflection);
        }
        look.post(r.post(), world, Quality.post(global));
        if (!look.weather.equals("none")) {
            weather = new WeatherSystem(r, context.time(), lighting, context.audio(), look.weather, "foreground",
                    pixel);
            weather.effects(r.post().find(ColorGrade.class), r.post().find(ChromaticAberration.class));
            sprites.addLayerContent(weather);
        }
        sounds(context);
        hud(context);
        LOG.info(info.title() + ": " + map.width() + "x" + map.height() + " tiles, post "
                + Quality.label(Quality.post(global)) + ", lights " + (Quality.lights(global) ? "on" : "off"));
    }

    /** Lighting (F-031): the sidecar's ambient and sun, tiles and bodies as occluders, the hero's lantern. */
    private void light(EngineContext context, World world, TileMap map, SpriteRenderSystem sprites, LevelLook look,
            SaveData global) {
        lighting = new Lighting(world, context.renderer(), context.time(), new LightingSettings());
        look.light(lighting);
        lighting.environment().enabled = Quality.lights(global);
        Occluders.fromTileGrid(lighting.occluders(), map.collision(), 1);
        world.addSystem(new OccludersFromRigidBodies(world, ~LevelProps.BOUNDS, 1));
        if (!look.lampShadows) {
            com.badlogic.gdx.utils.IntArray lights = world.family(Light.class).entities();
            for (int i = 0; i < lights.size; i++) {
                world.get(lights.get(i), Light.class).castShadows = false;
            }
        }
        if (look.heroLight) {
            lantern = world.create();
            world.add(lantern, new Transform());
            Light l = world.add(lantern, new Light());
            l.color.set(1f, 0.82f, 0.55f, 1f);
            l.radius = 6f;
            l.intensity = 1f;
            l.sourceRadius = 0.2f;
            l.castShadows = look.lampShadows;
        }
        lighting.attach(sprites);
    }

    private void sounds(EngineContext context) {
        Audio audio = context.audio();
        audio.playMusic("music.level", 0.5f);
        World world = world();
        context.events().on(Jumped.class, e -> audio.playVaried("sfx.jump", 0.06f));
        context.events().on(EnemyStomped.class, e -> audio.play("sfx.stomp"));
        context.events().on(PlayerHurt.class, e -> {
            audio.play("sfx.hurt");
            input.vibrate(40);
            if (weather != null) {
                weather.hit();
            }
        });
        context.events().on(CheckpointReached.class, e -> audio.play("sfx.checkpoint"));
        context.events().on(FruitTaken.class, e -> audio.playVaried(e.key() ? "sfx.checkpoint" : "sfx.pickup", 0.08f));
        context.events().on(BodyBroken.class, e -> audio.playVaried("sfx.break", 0.1f));
        context.events().on(EnteredWater.class, e -> {
            if (world.has(e.entity(), PlatformerBody.class) || world.has(e.entity(), Sprite.class)) {
                audio.playVaried("sfx.splash", 0.12f);
            }
        });
        context.events().on(LevelCompleted.class, e -> {
            LOG.info("Level complete in " + LevelSystem.clock(e.seconds()) + " with " + e.deaths() + " death(s)");
            audio.stopMusic(1f);
            audio.play("sfx.goal");
            showResults(e);
        });
    }

    private void hud(EngineContext context) {
        Ui ui = ui();
        DemoUi.useSkin(ui, context.assets());
        Table hud = new Table(ui.skin());
        time = new HudCounter(ui.skin(), "Time", null);
        deaths = new HudCounter(ui.skin(), "Deaths", null);
        fruit = new HudCounter(ui.skin(), "Fruit", null);
        hud.add(time).left().row();
        hud.add(deaths).left().padTop(2f).row();
        hud.add(fruit).left().padTop(2f);
        ui.root().add(hud).expand().top().left().pad(4f);
        hint = new Label("", ui.skin());
        ui.root().row();
        ui.root().add(hint).expandX().bottom().padBottom(20f);
    }

    // ---- pause menu ----

    private void openPause() {
        if (paused || level.complete()) {
            return;
        }
        paused = true;
        context().time().setPaused(true);
        context().audio().pauseMusic();
        input.pushContext("ui");
        pausePanel = DemoUi.overlay(ui());
        showPauseMenu();
    }

    private void showPauseMenu() {
        Ui ui = ui();
        MenuList menu = new MenuList(ui);
        menu.add("Resume", this::closePause);
        menu.add("Restart level", () -> context().scenes().restart());
        menu.add("Settings", this::showPauseSettings);
        menu.add("Main menu", () -> ConfirmDialog.show(ui, "Quit to the main menu?", "Yes", "No",
                () -> context().scenes().replace(new MenuScene(), Transition.fade(0.5f))));
        menu.onBack(this::closePause);
        DemoUi.show(pausePanel, "Paused", menu);
    }

    private void showPauseSettings() {
        DemoUi.show(pausePanel, "Settings", DemoUi.settings(ui(), context(), this::showPauseMenu,
                this::showPauseSettings, this::applyLook));
    }

    /** Settings changed while playing: lights at once, post quality from the next start of the level. */
    private void applyLook() {
        lighting.environment().enabled = Quality.lights(context().saves().global());
        context().renderer().post().enabled = Quality.post(context().saves().global()) != Quality.OFF;
    }

    private void closePause() {
        if (!paused) {
            return;
        }
        paused = false;
        pausePanel.getParent().remove();
        input.popContext();
        context().time().setPaused(false);
        context().audio().resumeMusic();
    }

    // ---- results ----

    private void showResults(LevelCompleted e) {
        Ui ui = ui();
        input.pushContext("ui");
        Table panel = DemoUi.overlay(ui);
        Progress.load(context().saves()).completed(info.number(), e.seconds());
        MenuList menu = new MenuList(ui);
        boolean last = info.number() == Levels.count();
        if (!last) {
            menu.add("Next level", () -> context().scenes().replace(new LevelScene(info.number() + 1),
                    Transition.fade(0.5f)));
        }
        menu.add("Play again", () -> context().scenes().replace(new LevelScene(info.number()), Transition.fade(0.5f)));
        menu.add("Main menu", () -> context().scenes().replace(new MenuScene(), Transition.fade(0.5f)));
        DemoUi.show(panel, last ? "You finished the demo!" : info.title() + " complete!", menu);
        Table stats = new Table(ui.skin());
        stats.add(new Label("Time   " + LevelSystem.clock(e.seconds()), ui.skin())).left().row();
        stats.add(new Label("Deaths " + e.deaths(), ui.skin())).left().row();
        stats.add(new Label("Fruit  " + level.score(), ui.skin())).left().row();
        SaveData global = context().saves().global();
        float best = global.getFloat(info.bestTimeKey(), Float.MAX_VALUE);
        if (e.seconds() < best) {
            global.set(info.bestTimeKey(), e.seconds());
            context().saves().flush();
            stats.add(new Label(best == Float.MAX_VALUE ? "First clear!" : "New best!", ui.skin(), "title"))
                    .left().padTop(2f);
        } else {
            stats.add(new Label("Best   " + LevelSystem.clock(best), ui.skin())).left();
        }
        panel.row();
        panel.add(stats).padTop(6f);
    }

    @Override
    protected void exit() {
        Renderer r = context().renderer();
        r.post().clear();
        if (reflection != null) {
            r.removePass(reflection);
            reflection.dispose();
        }
        lighting.dispose();
        physics.dispose();
        pixelTexture.dispose();
        while (!"gameplay".equals(input.topContext())) {
            input.popContext();
        }
        if (context().time().paused()) {
            context().time().setPaused(false);
            context().audio().resumeMusic();
        }
    }

    @Override
    protected void update(float delta) {
        frames.frame();
        if ("gameplay".equals(input.topContext()) && (input.justPressed("pause") || input.justPressed("menu"))) {
            openPause();
        }
        if (weather != null) {
            weather.update();
        }
        if (lantern != World.NONE) {
            Transform hero = world().get(player, Transform.class);
            world().get(lantern, Transform.class).position.set(hero.position.x, hero.position.y + 1.1f);
        }
        time.setSeconds(level.levelTime());
        deaths.setValue(level.deaths());
        fruit.setValue(level.score());
        hint.setText(level.noKeyMessage() > 0f ? "Find the golden fruit first"
                : level.swimming() ? "Swimming: jump to stroke up" : "");
    }
}
