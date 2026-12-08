package dev.ember2d.demo.lighting;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import dev.ember2d.app.EngineContext;
import dev.ember2d.app.Scene;
import dev.ember2d.data.SceneLightingData;
import dev.ember2d.ecs.World;
import dev.ember2d.input.Input;
import dev.ember2d.light.Light;
import dev.ember2d.light.Lighting;
import dev.ember2d.light.SceneLighting;
import dev.ember2d.render.RenderLayer;
import dev.ember2d.render.Renderer;
import dev.ember2d.render.SortMode;
import dev.ember2d.render.SpriteRenderSystem;
import dev.ember2d.render.TextRenderer;
import dev.ember2d.scene.LoadedScene;
import dev.ember2d.scene.SceneLoader;
import dev.ember2d.ui.Ui;
import dev.ember2d.ui.UiSkins;

/**
 * The F-060 lighting sample: a dark cellar lit by the lights and occluders placed in the scene file, with the scene's
 * {@code lighting} block (ambient colour, normal maps and their texture pairs, the composite layer) applied by
 * {@link SceneLighting}. Open the scene in the editor and turn on the Scene View's Lighting to see the same picture
 * while editing; drag the light and occluder handles there.
 *
 * <p>The tileset's {@code normalMap} property names {@code tex.tiles_n}; the crate and barrel get their normal maps from
 * the block's {@code normalMapPairs}. The lanterns draw in the {@code overlay} render layer, after the lighting
 * composite, so they are not darkened. The spotlight sweeps slowly. Escape (Back on Android) quits. In a dev run
 * ({@code gradlew run} or the editor's Play) saving the scene file restarts this scene.
 */
final class MainScene extends Scene {

    /** Manifest ID of the scene file the editor saves. */
    static final String SCENE = "scene.main";
    /** The scene entity whose spotlight sweeps. */
    static final String SPOTLIGHT = "Spotlight";
    /** Degrees the spotlight sweeps either side of its saved angle, and seconds for one sweep there and back. */
    private static final float SWEEP_DEGREES = 15f;
    private static final float SWEEP_SECONDS = 6f;

    private Input input;
    private Lighting lighting;
    private World sceneWorld;
    private int spotlight = World.NONE;
    private float spotAngle;
    private float clock;

    /** The map's asset group (the scene file names map.cellar), loaded before {@link #enter}. */
    @Override
    protected String assetGroup() {
        return "cellar";
    }

    @Override
    protected void enter(EngineContext context) {
        input = context.input();
        World world = world();
        sceneWorld = world;
        Renderer r = context.renderer();
        // everything before the composite layer is lit; the overlay after it is not
        r.setLayers(new RenderLayer("world", SortMode.Z), new RenderLayer("lighting", SortMode.NONE),
                new RenderLayer("overlay", SortMode.NONE));
        SpriteRenderSystem sprites = new SpriteRenderSystem(world, r, context.assets(), context.time());
        world.addSystem(sprites);
        new TextRenderer(world, r, context.assets(), context.time()).attachTo(sprites);

        LoadedScene loaded = new SceneLoader(context.assets(), context.prefabs(), r, context.audio(), context.time())
                .load(world, SCENE, sprites);
        SceneLightingData block = loaded.settings().lighting();
        lighting = new Lighting(world, r, context.time(), SceneLighting.settings(block));
        SceneLighting.apply(block, lighting, context.assets());
        if (loaded.map() != null) {
            lighting.normalMapsFromTilesets(loaded.map(), context.assets());
        }
        lighting.attach(sprites);

        spotlight = world.findByName(SPOTLIGHT);
        if (spotlight != World.NONE && world.has(spotlight, Light.class)) {
            spotAngle = world.get(spotlight, Light.class).angle;
        }

        Ui ui = ui();
        ui.setSkin(UiSkins.pixel(context.assets().get("font.pixel", BitmapFont.class)), true);   // before any widget
        ui.root().bottom();
        boolean android = Gdx.app.getType() == Application.ApplicationType.Android;
        String hint = (android ? "Back" : "Esc") + " to quit   v" + DemoLightingGame.version();
        ui.root().add(new Label(hint, ui.skin())).padBottom(8f);
    }

    /** The spotlight's angle {@code seconds} after the start: the saved angle, swept smoothly either side. */
    static float sweep(float savedAngle, float seconds) {
        return savedAngle + SWEEP_DEGREES * MathUtils.sin(seconds / SWEEP_SECONDS * MathUtils.PI2);
    }

    @Override
    protected void update(float delta) {
        if (input.justPressed("quit")) {
            Gdx.app.exit();
        }
        clock += delta;
        if (spotlight != World.NONE && sceneWorld.isAlive(spotlight) && sceneWorld.has(spotlight, Light.class)) {
            sceneWorld.get(spotlight, Light.class).angle = sweep(spotAngle, clock);
        }
    }

    @Override
    protected void exit() {
        if (lighting != null) {
            lighting.dispose();
            lighting = null;
        }
    }
}
