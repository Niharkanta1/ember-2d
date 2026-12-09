package dev.ember2d.demo.scenes;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.app.EngineContext;
import dev.ember2d.app.Scene;
import dev.ember2d.app.Transition;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.input.Input;
import dev.ember2d.render.Sprite;
import dev.ember2d.render.SpriteRenderSystem;
import dev.ember2d.render.TextRenderer;
import dev.ember2d.scene.SceneLoader;
import dev.ember2d.ui.Ui;
import dev.ember2d.ui.UiSkins;

/**
 * Shows one scene file (F-070): {@code scene.town}, {@code scene.forest} or {@code scene.cave}, each made in the
 * editor. The file's {@link Area} entity names the area and colours the ground; the entity tagged {@code player}
 * walks (arrow keys, WASD, a stick, or hold a finger where it should go); walking into a {@link Door} replaces this
 * scene with a new {@code AreaScene} for the door's target, with a fade. {@code config.sceneForFile} is
 * {@code AreaScene::new}, so the editor's Play This Scene starts at any of the three files.
 */
final class AreaScene extends Scene {

    /** The scene file the game starts with. */
    static final String FIRST = "scene.town";
    /** Walking speed in world units per second. */
    static final float SPEED = 5f;
    /** How close the player must come to a door's centre to go through it. */
    static final float DOOR_REACH = 0.9f;

    private final String sceneId;
    private final Vector2 move = new Vector2();
    private final Vector2 pointer = new Vector2();
    private Input input;
    private int player;
    private boolean moved;
    private boolean leaving;

    /** @param sceneId the manifest ID of the scene file to show */
    AreaScene(String sceneId) {
        this.sceneId = sceneId;
    }

    /** The scene file this scene shows. */
    String sceneId() {
        return sceneId;
    }

    @Override
    protected void enter(EngineContext context) {
        input = context.input();
        player = -1;
        moved = false;
        leaving = false;
        World world = world();
        SpriteRenderSystem sprites = new SpriteRenderSystem(world, context.renderer(), context.assets(), context.time());
        world.addSystem(sprites);
        new TextRenderer(world, context.renderer(), context.assets(), context.time()).attachTo(sprites);

        String title = sceneId + " is not in the manifest";
        if (context.assets().contains(sceneId)) {
            new SceneLoader(context.assets(), context.prefabs(), context.renderer(), context.audio(), context.time())
                    .load(world, sceneId, sprites);
            IntArray players = new IntArray();
            world.findByTag("player", players);
            player = players.isEmpty() ? -1 : players.first();
            IntArray areas = world.family(Area.class).entities();
            if (!areas.isEmpty()) {
                Area area = world.get(areas.first(), Area.class);
                title = area.title;
                addGround(world, context, area);
            }
        }

        Ui ui = ui();
        ui.setSkin(UiSkins.pixel(context.assets().get("font.pixel", BitmapFont.class)), true);   // before any widget
        ui.root().top().left().pad(8f);
        ui.root().add(new Label(title + "  (" + sceneId + ")", ui.skin())).left().row();
        boolean android = Gdx.app.getType() == Application.ApplicationType.Android;
        String hint = (android ? "Hold to walk   Back" : "Arrows/WASD to walk   Esc") + " to quit   v"
                + DemoScenesGame.version();
        ui.root().add(new Label(hint, ui.skin())).left().padTop(4f).row();
    }

    /** A tinted tile behind everything, as large as the view: the area's ground colour. */
    private static void addGround(World world, EngineContext context, Area area) {
        OrthographicCamera camera = context.renderer().worldCamera();
        float ppu = context.renderer().pixelsPerUnit();
        int ground = world.create();
        Transform transform = world.add(ground, new Transform());
        transform.teleport(camera.position.x, camera.position.y);
        transform.scale.set(camera.viewportWidth * camera.zoom * ppu / 16f + 1f,
                camera.viewportHeight * camera.zoom * ppu / 16f + 1f);
        Sprite sprite = world.add(ground, new Sprite());
        sprite.regionId = "tex.tile";
        sprite.tint.set(area.color);
        sprite.z = -100f;
        sprite.origin.set(8f, 8f);   // the 16x16 tile's centre, in region pixels
    }

    @Override
    protected void update(float delta) {
        if (input.justPressed("quit")) {
            Gdx.app.exit();
        }
        if (leaving || player < 0 || !world().isAlive(player)) {
            return;
        }
        Transform transform = world().get(player, Transform.class);
        input.axis2("move", move);
        if (input.pointerDown(0)) {
            input.pointerWorld(0, pointer).sub(transform.position);
            move.set(pointer.len() > 0.2f ? pointer.nor() : pointer.setZero());
        }
        if (move.len2() > 1f) {
            move.nor();
        }
        if (!move.isZero()) {
            transform.position.mulAdd(move, SPEED * delta);
            moved = true;
        }
        String target = moved ? doorAt(world(), transform.position) : null;
        if (target != null) {
            leaving = true;
            context().scenes().replace(new AreaScene(target), Transition.fade(0.3f));
        }
    }

    /** The target of the door within reach of {@code position}, or null. */
    static String doorAt(World world, Vector2 position) {
        IntArray doors = world.family(Door.class, Transform.class).entities();
        for (int i = 0; i < doors.size; i++) {
            int door = doors.get(i);
            Door d = world.get(door, Door.class);
            if (!d.target.isBlank() && world.get(door, Transform.class).position.dst(position) <= DOOR_REACH) {
                return d.target;
            }
        }
        return null;
    }
}
