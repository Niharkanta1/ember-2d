package dev.ember2d.demo.scenedata;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.app.EngineContext;
import dev.ember2d.app.Scene;
import dev.ember2d.data.SceneSpawner;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.input.Input;
import dev.ember2d.render.SpriteRenderSystem;
import dev.ember2d.render.TextRenderer;
import dev.ember2d.ui.Ui;
import dev.ember2d.ui.UiSkins;
import java.util.ArrayList;
import java.util.List;

/**
 * Loads {@code scenes/main.scene.json} (manifest ID {@code scene.main}, the editor's scene format, F-045) with
 * {@link SceneSpawner}: two entities from the {@code marker} prefab with per-entity overrides, and one inline
 * entity. The panel lists what was spawned: name, tags, prefab and position. Escape (Back on Android) quits.
 */
final class MainScene extends Scene {

    private Input input;

    @Override
    protected void enter(EngineContext context) {
        input = context.input();
        World world = world();
        SpriteRenderSystem sprites = new SpriteRenderSystem(world, context.renderer(), context.assets(), context.time());
        world.addSystem(sprites);
        new TextRenderer(world, context.renderer(), context.assets(), context.time()).attachTo(sprites);
        world.addSystem(new BobSystem(world));

        IntArray spawned = new SceneSpawner(context.prefabs(), context.assets()).spawn(world, "scene.main");

        Ui ui = ui();
        ui.setSkin(UiSkins.pixel(context.assets().get("font.pixel", BitmapFont.class)), true);   // before any widget
        ui.root().top().left().pad(8f);
        ui.root().add(new Label("scene.main: " + spawned.size + " entities", ui.skin())).left().row();
        List<String> tags = new ArrayList<>();
        for (int i = 0; i < spawned.size; i++) {
            int entity = spawned.get(i);
            tags.clear();
            world.tags(entity, tags);
            Transform transform = world.get(entity, Transform.class);
            String source = world.has(entity, Bob.class) ? "prefab" : "inline";
            String line = world.name(entity) + " " + source + " (" + format(transform.position.x) + ","
                    + format(transform.position.y) + ") " + String.join(",", tags);
            ui.root().add(new Label(line, ui.skin())).left().padTop(4f).row();
        }
        boolean android = Gdx.app.getType() == Application.ApplicationType.Android;
        String hint = (android ? "Back" : "Esc") + " to quit   v" + DemoSceneDataGame.version();
        ui.root().add(new Label(hint, ui.skin())).left().padTop(8f).row();
    }

    private static String format(float value) {
        return value == (int) value ? Integer.toString((int) value) : Float.toString(value);
    }

    @Override
    protected void update(float delta) {
        if (input.justPressed("quit")) {
            Gdx.app.exit();
        }
    }
}
