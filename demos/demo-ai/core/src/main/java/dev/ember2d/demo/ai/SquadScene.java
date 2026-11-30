package dev.ember2d.demo.ai;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.MapObject;
import com.badlogic.gdx.math.Interpolation;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.app.EngineContext;
import dev.ember2d.app.Scene;
import dev.ember2d.app.Transition;
import dev.ember2d.audio.Audio;
import dev.ember2d.camera.CameraFollow;
import dev.ember2d.camera.CameraFollowSystem;
import dev.ember2d.core.Log;
import dev.ember2d.data.MapSpawner;
import dev.ember2d.ecs.Family;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.input.Input;
import dev.ember2d.kit.ai.Brain;
import dev.ember2d.kit.ai.debug.AiDebugPanel;
import dev.ember2d.kit.ai.debug.AiDebugSystem;
import dev.ember2d.kit.ai.utility.Choice;
import dev.ember2d.kit.bullets.BulletRenderer;
import dev.ember2d.kit.common.Damaged;
import dev.ember2d.kit.common.Died;
import dev.ember2d.kit.common.Health;
import dev.ember2d.kit.common.HitFlashSystem;
import dev.ember2d.kit.topdown.shooter.Aim;
import dev.ember2d.kit.topdown.shooter.AimSystem;
import dev.ember2d.kit.topdown.shooter.ShotEvents;
import dev.ember2d.kit.topdown.shooter.Thrown;
import dev.ember2d.kit.topdown.shooter.Weapon;
import dev.ember2d.particles.Particles;
import dev.ember2d.render.RenderLayer;
import dev.ember2d.render.SortMode;
import dev.ember2d.render.Sprite;
import dev.ember2d.render.SpriteRenderSystem;
import dev.ember2d.render.Text;
import dev.ember2d.render.TextAlign;
import dev.ember2d.render.TextRenderer;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.tilemap.TileMapRenderer;
import dev.ember2d.ui.Ui;
import dev.ember2d.ui.UiSkins;

/**
 * The squad room (F-038, I-1050): four soldiers with a medkit and a grenade each against the player, in a room with
 * crates. Everything they do comes from the soldier option set and trees in {@code assets/ai}: they scatter to cover
 * when the player fires, take turns shooting (two at a time), flank, reload in cover, throw a grenade at a player who
 * camps behind a crate, back off at close range, heal when hurt and out of sight, dodge grenades and flee to the exit
 * when they are the last one and hurt. A label over each soldier names its current option; "AI view" (V, or F3 in dev
 * builds) shows the scores, the running tree, sight cones and cover targets, and the dev tools have an AI panel.
 */
final class SquadScene extends Scene {

    static final Log LOG = Log.get("ai-demo");
    private static final Color SHADOW = new Color(0f, 0f, 0f, 0.45f);

    private World world;
    private Input input;
    private Audio audio;
    private SquadRoom room;
    private AiDebugPanel panel;
    private int player;
    private Family soldiers;
    private Family grenades;
    private Particles particles;
    private Label status;
    private Label note;
    private float noteTime;
    private boolean over;
    private int killed;
    private final IntArray flying = new IntArray();
    private Autopilot autopilot;
    private final boolean watch;
    private float overTime;

    SquadScene() {
        this(Boolean.getBoolean("demo.ai.watch"));
    }

    /** @param watch start with the player on autopilot ("Watch") */
    SquadScene(boolean watch) {
        this.watch = watch;
    }
    private final Vector2 exit = new Vector2();

    @Override
    protected void enter(EngineContext context) {
        world = world();
        input = context.input();
        audio = context.audio();
        context.renderer().setLayers(new RenderLayer("floor", SortMode.NONE), new RenderLayer("world", SortMode.Y_SORT),
                new RenderLayer("fx", SortMode.NONE), new RenderLayer("bullets", SortMode.NONE),
                new RenderLayer("labels", SortMode.NONE));
        float ppu = context.renderer().pixelsPerUnit();
        TileMap map = TileMap.load(context.assets(), "map.squad", ppu);
        Rectangle bounds = map.bounds(new Rectangle());
        exitMarker(map, ppu);

        room = new SquadRoom(world, context.assets(), context.events(), context.time(), map.collision(), input,
                exit.x, exit.y);
        world.addSystem(new AimSystem(world, input));
        world.addSystem(new HitFlashSystem(world, context.events()));
        world.addSystem(new CameraFollowSystem(world, context.renderer().camera(), context.time()));
        SpriteRenderSystem sprites = new SpriteRenderSystem(world, context.renderer(), context.assets(), context.time());
        world.addSystem(sprites);
        new TileMapRenderer(map, context.renderer(), context.time()).attachTo(sprites);
        sprites.addLayerContent(new BulletRenderer(room.bulletWorld, context.assets(), "bullets", ppu));
        particles = new Particles(context.assets(), ppu, "fx");
        sprites.addLayerContent(particles);
        new TextRenderer(world, context.renderer(), context.assets(), context.time()).attachTo(sprites);
        world.addSystem(new AiDebugSystem(world, context.debug()));
        panel = new AiDebugPanel(world, room.utility);
        context.debug().addPanel(panel);
        if (Boolean.getBoolean("demo.ai.view")) {
            context.debug().setVisible(true);   // desktop runs: -Ddemo.ai.view=true starts with the AI view
        }

        IntArray spawned = new MapSpawner(context.prefabs()).spawn(world, map);
        for (int i = 0; i < spawned.size; i++) {
            int e = spawned.get(i);
            if (world.has(e, Brain.class)) {
                room.soldier(e);
                Text label = world.add(e, new Text());
                label.font = "font.pixel";
                label.align = TextAlign.CENTER;
                label.layer = "labels";
                label.offset.set(0f, 1.5f);
                label.color.set(1f, 0.9f, 0.6f, 1f);
            }
        }
        player = world.findByName("player");
        boolean touch = Gdx.app != null && Gdx.app.getType() == Application.ApplicationType.Android;
        world.get(player, Aim.class).mouse = !touch;
        world.get(world.findByName("camera"), CameraFollow.class).bounds = bounds;
        soldiers = world.family(Brain.class);
        grenades = world.family(Thrown.class);
        autopilot = new Autopilot(world, room, player);
        autopilot.set(watch);
        wireEvents(context);
        buildUi(context);
        LOG.info("Squad room ready: " + soldiers.size() + " soldiers, " + room.cover.size() + " cover points");
    }

    /** The exit marker sits on the map's "markers" layer, which the spawner skips (spawn = false). */
    private void exitMarker(TileMap map, float ppu) {
        MapLayer markers = map.tiled().getLayers().get("markers");
        for (MapObject o : markers.getObjects()) {
            if ("exit".equals(o.getName())) {
                exit.set(o.getProperties().get("x", Float.class) / ppu, o.getProperties().get("y", Float.class) / ppu);
            }
        }
    }

    private void wireEvents(EngineContext context) {
        context.events().on(ShotEvents.Fired.class, e -> audio.playVaried("sfx.shoot", 0.1f));
        context.events().on(ShotEvents.ReloadStarted.class, e -> {
            if (e.entity == player) {
                audio.play("sfx.reload");
            }
        });
        context.events().on(ShotEvents.Thrown.class, e -> {
            audio.play("sfx.pin");
            Sprite shadow = world.add(e.entity, new Sprite());
            shadow.regionId = "atlas.ai/orb.blue";
            shadow.origin.set(4f, 4f);
            shadow.tint.set(SHADOW);
            shadow.layer = "fx";
            int ball = world.create();
            world.add(ball, new Transform());
            Sprite s = world.add(ball, new Sprite());
            s.regionId = "atlas.ai/orb.green";
            s.origin.set(4f, 4f);
            s.layer = "fx";
            flying.add(e.entity);
            flying.add(ball);
            show("Grenade!");
        });
        context.events().on(ShotEvents.Exploded.class, e -> {
            audio.play("sfx.boom");
            context.renderer().camera().addTrauma(0.6f);
            for (int i = 0; i < 3; i++) {
                particles.spawn("fx.hit", e.x + (i - 1) * 0.5f, e.y + (i % 2) * 0.4f);
            }
            int flash = world.create();
            Transform t = world.add(flash, new Transform());
            t.teleport(e.x, e.y);
            Sprite s = world.add(flash, new Sprite());
            s.regionId = "atlas.ai/orb.red";
            s.origin.set(4f, 4f);
            s.layer = "fx";
            tweens().to(() -> t.scale.x, v -> t.scale.set(v, v), e.radius * 4f, 0.25f, Interpolation.pow2Out);
            tweens().to(() -> s.tint.a, a -> s.tint.a = a, 0f, 0.35f, Interpolation.linear)
                    .then(() -> world.destroy(flash));
        });
        context.events().on(Damaged.class, e -> {
            if (e.target() == player) {
                audio.play("sfx.hurt");
                context.renderer().camera().addTrauma(0.3f);
            } else {
                audio.playVaried("sfx.hit", 0.15f);
                Transform t = world.get(e.target(), Transform.class);
                if (t != null) {
                    particles.spawn("fx.hit", t.position.x, t.position.y + 0.45f);
                }
            }
        });
        context.events().on(Died.class, e -> {
            if (e.entity() == player) {
                over = true;
                show("You're down. N or New round to try again");
            } else if (world.has(e.entity(), Brain.class)) {
                killed++;
                audio.play("sfx.kill");
            }
        });
    }

    private void buildUi(EngineContext context) {
        Ui ui = ui();
        ui.setSkin(UiSkins.pixel(context.assets().get("font.pixel", BitmapFont.class)), true);
        Table top = new Table();
        status = new Label("", ui.skin());
        note = new Label("", ui.skin());
        top.add(status).left().row();
        top.add(note).left();
        ui.root().top().left().pad(4f);
        ui.root().add(top).expand().top().left().row();
        Table buttons = new Table();
        button(buttons, "Watch", this::toggleWatch);
        button(buttons, "AI view", this::toggleView);
        button(buttons, "New round", this::restart);
        button(buttons, "Menu", () -> context().scenes().replace(new MenuScene(), Transition.fade(0.3f)));
        ui.root().add(buttons).bottom().right();
        boolean desktop = Gdx.app.getType() == Application.ApplicationType.Desktop;
        show(desktop ? "WASD move, mouse fires, R reload, T watch, V AI view, N new round"
                : "Left stick moves, right stick aims and fires; Watch plays by itself");
        noteTime = 8f;
    }

    private void button(Table table, String text, Runnable action) {
        TextButton b = new TextButton(text, ui().skin());
        b.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, com.badlogic.gdx.scenes.scene2d.Actor actor) {
                action.run();
            }
        });
        table.add(b).pad(1f).height(14f);
    }

    private void show(String text) {
        note.setText(text);
        noteTime = 3f;
    }

    private void toggleView() {
        context().debug().toggle();
    }

    private void toggleWatch() {
        autopilot.set(!autopilot.isOn());
        show(autopilot.isOn() ? "Watching: the player plays itself" : "Your turn");
    }

    private void restart() {
        context().scenes().replace(new SquadScene(autopilot.isOn()), Transition.fade(0.3f));
    }

    @Override
    protected void update(float delta) {
        if (input.justPressed("quit")) {
            context().scenes().replace(new MenuScene(), Transition.fade(0.3f));
            return;
        }
        if (input.justPressed("restart")) {
            restart();
        }
        if (input.justPressed("aiview")) {
            toggleView();
        }
        if (input.justPressed("watch")) {
            toggleWatch();
        }
        autopilot.update(delta);
        if (over && autopilot.isOn() && (overTime += delta) > 4f) {
            restart();   // watching: the next round starts by itself
            overTime = -100f;
        }
        particles.update(delta);
        flyGrenades();
        IntArray list = soldiers.entities();
        for (int i = 0; i < list.size; i++) {
            int e = list.get(i);
            Choice c = world.get(e, Choice.class);
            Text label = world.get(e, Text.class);
            if (label != null) {
                label.text = c == null || c.current() == null ? "" : c.current();
            }
        }
        if (!over && list.size == 0 && grenades.size() == 0) {
            over = true;
            show("Room clear: " + killed + " down, " + room.escaped + " escaped. N for a new round");
        }
        noteTime -= delta;
        if (noteTime <= 0f && !over) {
            note.setText("");
        }
        Health h = world.get(player, Health.class);
        Weapon w = world.get(player, Weapon.class);
        status.setText("HP " + Math.max(0, h.current < 0 ? h.max : h.current) + "   "
                + (w.reloading ? "Reloading" : "Ammo " + Math.max(0, w.ammo)) + "   Soldiers " + list.size);
    }

    /** Grenades: the ball rises and falls over its shadow; both go when it explodes. */
    private void flyGrenades() {
        for (int i = flying.size - 2; i >= 0; i -= 2) {
            int g = flying.get(i);
            int ball = flying.get(i + 1);
            if (!world.isAlive(g)) {
                world.destroy(ball);
                flying.removeRange(i, i + 1);
                continue;
            }
            Vector2 p = world.get(g, Transform.class).position;
            float height = world.get(g, Thrown.class).height;
            world.get(ball, Transform.class).teleport(p.x, p.y + height + 0.2f);
        }
    }

    @Override
    protected String assetGroup() {
        return "squad";
    }

    @Override
    protected void exit() {
        context().debug().removePanel(panel);
        room.dispose();
    }
}
