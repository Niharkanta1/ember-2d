package dev.ember2d.demo.scenesettings;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import dev.ember2d.app.EngineContext;
import dev.ember2d.app.Scene;
import dev.ember2d.camera.CameraFollow;
import dev.ember2d.camera.CameraFollowSystem;
import dev.ember2d.ecs.World;
import dev.ember2d.input.Input;
import dev.ember2d.render.SpriteRenderSystem;
import dev.ember2d.render.TextRenderer;
import dev.ember2d.scene.LoadedScene;
import dev.ember2d.scene.SceneLoader;
import dev.ember2d.ui.Ui;
import dev.ember2d.ui.UiSkins;

/**
 * Loads {@code scenes/main.scene.json} with {@link SceneLoader} (F-046). The file's settings choose the map
 * ({@code map.level1}: a sky image layer and a hills layer with Tiled parallax, the ground, two flags placed as
 * prefab objects), the camera start and its bounds ({@code "map"}), and the music; its entities add the player and a
 * sign. Arrows/A-D or the touch joystick walk the player; the camera follows and stops at the map's edges.
 */
final class MainScene extends Scene {

    private Input input;

    /** The map's asset group (asset tools put each map in a group named after it); the editor shows this line. */
    @Override
    protected String assetGroup() {
        return "level1";
    }

    @Override
    protected void enter(EngineContext context) {
        input = context.input();
        World world = world();
        SpriteRenderSystem sprites = new SpriteRenderSystem(world, context.renderer(), context.assets(), context.time());
        world.addSystem(sprites);
        new TextRenderer(world, context.renderer(), context.assets(), context.time()).attachTo(sprites);

        // A follower that exists before loading gets the scene's camera bounds from SceneLoader.
        int camera = world.create();
        CameraFollow follow = world.add(camera, new CameraFollow());
        follow.smoothing = 6f;

        LoadedScene level = new SceneLoader(context.assets(), context.prefabs(), context.renderer(), context.audio(),
                context.time()).load(world, "scene.main", sprites);

        follow.target = world.ref(world.findByName("Player"));
        float width = level.map().worldWidth();
        world.addSystem(new WalkerSystem(world, input, 0.5f, width - 0.5f));
        world.addSystem(new CameraFollowSystem(world, context.renderer().camera(), context.time()));

        Ui ui = ui();
        ui.setSkin(UiSkins.pixel(context.assets().get("font.pixel", BitmapFont.class)), true);   // before any widget
        ui.root().top().left().pad(6f);
        String settings = level.settings().map() + "  " + level.mapEntities().size + " flags  v"
                + DemoSceneSettingsGame.version() + "\nbounds "
                + (level.settings().cameraBoundsFromMap() ? "map" : "-") + " " + level.settings().music();
        ui.root().add(new Label(settings, ui.skin())).left().row();
        boolean android = Gdx.app.getType() == Application.ApplicationType.Android;
        String hint = android ? "Joystick: walk  Back: quit" : "Arrows: walk  Esc: quit";
        ui.root().add(new Label(hint, ui.skin())).left().padTop(2f).row();
    }

    @Override
    protected void update(float delta) {
        if (input.justPressed("quit")) {
            Gdx.app.exit();
        }
    }
}
