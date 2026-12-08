package dev.ember2d.demo.materials;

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
import dev.ember2d.render.RenderLayer;
import dev.ember2d.render.Renderer;
import dev.ember2d.render.SortMode;
import dev.ember2d.render.Sprite;
import dev.ember2d.render.SpriteRenderSystem;
import dev.ember2d.render.Text;
import dev.ember2d.render.TextAlign;
import dev.ember2d.render.TextRenderer;
import dev.ember2d.render.WaterReflection;
import dev.ember2d.scene.LoadedScene;
import dev.ember2d.scene.SceneLoader;
import dev.ember2d.tilemap.TileMap;
import dev.ember2d.ui.Ui;
import dev.ember2d.ui.UiSkins;

/**
 * The F-059 materials sample: sprites drawn with the game materials {@code material.glow}, {@code material.outline}
 * and {@code material.stripe} and the built-ins {@code material.dissolve} and {@code material.wind}, over a map
 * whose water layer uses {@code material.water}. Open {@code materials/*.material.json} in the editor's Material tab.
 * A {@link WaterReflection} pass mirrors what stands above the water, and the gem's {@code u_progress} runs from 0 to 1
 * and back, so both built-ins can be seen working.
 *
 * <p>The first scene. When the game has a scene file ({@code scenes/main.scene.json}, saved by the editor) it is loaded
 * with {@link SceneLoader}: its map, camera, music and entities; otherwise the title bobs in the world. Escape (Back
 * on Android) quits. In a dev run ({@code gradlew run} or the editor's Play) saving the scene file restarts this scene.
 */
final class MainScene extends Scene {

    /** Manifest ID of the scene file the editor saves. */
    static final String SCENE = "scene.main";
    /** The tile layer drawn with {@code material.water} in {@code maps/garden.tmx}. */
    static final String WATER_LAYER = "water";
    /** The scene entity drawn with {@code material.dissolve}. */
    static final String GEM = "Dissolving gem";
    /** Seconds for one dissolve and one return. */
    private static final float DISSOLVE_SECONDS = 2.5f;

    private Input input;
    private Text title;
    private Renderer renderer;
    private WaterReflection reflection;
    private World sceneWorld;
    private int gem = World.NONE;
    private float clock;

    /** The map's asset group (the scene file names map.garden), loaded before {@link #enter}. */
    @Override
    protected String assetGroup() {
        return "garden";
    }

    @Override
    protected void enter(EngineContext context) {
        input = context.input();
        World world = world();
        // the water layer draws in its own render layer after the world, so the reflection pass can redraw what is
        // before it (the map's renderLayer property puts the water tiles there)
        context.renderer().setLayers(new RenderLayer("world", SortMode.Z), new RenderLayer(WATER_LAYER, SortMode.NONE));
        SpriteRenderSystem sprites = new SpriteRenderSystem(world, context.renderer(), context.assets(), context.time());
        world.addSystem(sprites);
        new TextRenderer(world, context.renderer(), context.assets(), context.time()).attachTo(sprites);

        renderer = context.renderer();
        sceneWorld = world;
        if (context.assets().contains(SCENE)) {
            LoadedScene loaded = new SceneLoader(context.assets(), context.prefabs(), context.renderer(),
                    context.audio(), context.time()).load(world, SCENE, sprites);
            float waterTop = loaded.map() == null ? -1f : waterTop(loaded.map());
            if (waterTop > 0f) {
                reflection = new WaterReflection(renderer, sprites, WATER_LAYER, waterTop, 0.5f);
                renderer.addPass(reflection);
            }
            gem = world.findByName(GEM);
        } else {
            int entity = world.create();
            Transform transform = world.add(entity, new Transform());
            transform.teleport(context.renderer().camera().position.x, context.renderer().camera().position.y);
            title = world.add(entity, new Text());
            title.font = "font.pixel";
            title.text = "Materials";
            title.align = TextAlign.CENTER;
            bob(true);
        }

        Ui ui = ui();
        ui.setSkin(UiSkins.pixel(context.assets().get("font.pixel", BitmapFont.class)), true);   // before any widget
        ui.root().bottom();
        boolean android = Gdx.app.getType() == Application.ApplicationType.Android;
        String hint = (android ? "Back" : "Esc") + " to quit   v" + DemoMaterialsGame.version();
        ui.root().add(new Label(hint, ui.skin())).padBottom(8f);
    }

    /** The world y of the top of the water layer's highest tile, or -1 without that layer or tiles. */
    static float waterTop(TileMap map) {
        if (!map.layerNames().contains(WATER_LAYER)) {
            return -1f;
        }
        for (int y = map.height() - 1; y >= 0; y--) {
            for (int x = 0; x < map.width(); x++) {
                if (map.tile(WATER_LAYER, x, y) != null) {
                    return (y + 1) * map.tileHeight();
                }
            }
        }
        return -1f;
    }

    /** 0 to 1 and back over two {@link #DISSOLVE_SECONDS}, holding briefly at each end. */
    static float dissolveProgress(float seconds) {
        float phase = seconds % (2f * DISSOLVE_SECONDS) / DISSOLVE_SECONDS;   // 0..2
        float t = phase <= 1f ? phase : 2f - phase;
        return Math.max(0f, Math.min(1f, (t - 0.1f) / 0.8f));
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
        clock += delta;
        if (gem != World.NONE && sceneWorld.isAlive(gem) && sceneWorld.has(gem, Sprite.class)) {
            sceneWorld.get(gem, Sprite.class).params.set("u_progress", dissolveProgress(clock));
        }
    }

    @Override
    protected void exit() {
        if (reflection != null) {
            renderer.removePass(reflection);
            reflection.dispose();
            reflection = null;
        }
    }
}
