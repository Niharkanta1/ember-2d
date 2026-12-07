package dev.ember2d.demo.editorfeatures;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.math.Interpolation;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import dev.ember2d.app.EngineContext;
import dev.ember2d.app.Scene;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.input.Input;
import dev.ember2d.render.SpriteRenderSystem;
import dev.ember2d.render.Text;
import dev.ember2d.render.TextAlign;
import dev.ember2d.render.TextRenderer;
import dev.ember2d.scene.SceneLoader;
import dev.ember2d.ui.Ui;
import dev.ember2d.ui.UiSkins;

/**
 * The first scene. When the game has a scene file ({@code scenes/main.scene.json}, saved by the editor) it is loaded
 * with {@link SceneLoader}: its map, camera, music and entities; otherwise the title bobs in the world. Escape (Back
 * on Android) quits. In a dev run ({@code gradlew run} or the editor's Play) saving the scene file restarts this scene.
 */
final class MainScene extends Scene {

    /** Manifest ID of the scene file the editor saves. */
    static final String SCENE = "scene.main";

    private Input input;
    private Text title;

    /**
     * Asset group loaded before {@link #enter}. If the scene file names a map, return the map's group here (the
     * editor's Scene Settings shows it, for example {@code "level1"}).
     */
    @Override
    protected String assetGroup() {
        return null;
    }

    @Override
    protected void enter(EngineContext context) {
        input = context.input();
        World world = world();
        SpriteRenderSystem sprites = new SpriteRenderSystem(world, context.renderer(), context.assets(), context.time());
        world.addSystem(sprites);
        new TextRenderer(world, context.renderer(), context.assets(), context.time()).attachTo(sprites);

        if (context.assets().contains(SCENE)) {
            new SceneLoader(context.assets(), context.prefabs(), context.renderer(), context.audio(), context.time())
                    .load(world, SCENE, sprites);
        } else {
            int entity = world.create();
            Transform transform = world.add(entity, new Transform());
            transform.teleport(context.renderer().camera().position.x, context.renderer().camera().position.y);
            title = world.add(entity, new Text());
            title.font = "font.pixel";
            title.text = "Editor Features";
            title.align = TextAlign.CENTER;
            bob(true);
        }

        Ui ui = ui();
        ui.setSkin(UiSkins.pixel(context.assets().get("font.pixel", BitmapFont.class)), true);   // before any widget
        ui.root().bottom();
        boolean android = Gdx.app.getType() == Application.ApplicationType.Android;
        String hint = (android ? "Back" : "Esc") + " to quit   v" + DemoEditorFeaturesGame.version();
        ui.root().add(new Label(hint, ui.skin())).padBottom(8f);
    }

    /** Moves the title up and down forever with a tween. */
    private void bob(boolean up) {
        tweens().to(() -> title.offset.y, y -> title.offset.y = y, up ? 0.25f : -0.25f, 1.2f, Interpolation.sine)
                .then(() -> bob(!up));
    }

    @Override
    protected void update(float delta) {
        if (input.justPressed("quit")) {
            Gdx.app.exit();
        }
    }
}
