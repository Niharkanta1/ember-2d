package dev.ember2d.demo.particles;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import dev.ember2d.app.EngineContext;
import dev.ember2d.app.Scene;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.input.Input;
import dev.ember2d.particles.ParticleSource;
import dev.ember2d.particles.ParticleSystem;
import dev.ember2d.particles.Particles;
import dev.ember2d.render.SpriteRenderSystem;
import dev.ember2d.render.TextRenderer;
import dev.ember2d.scene.SceneLoader;
import dev.ember2d.ui.Ui;
import dev.ember2d.ui.UiSkins;

/**
 * The F-061 particles sample: the scene file places the editor's four presets as {@link ParticleSource} entities
 * (rain across the top, chimney smoke, a spark fountain and a dust puff) and a comet whose smoke trails behind it as
 * it circles. The sparks and dust are one-shot effects; this scene starts them again every {@link #REPEAT_SECONDS}.
 * A click or tap bursts sparks where it lands ({@link Particles#spawn}); a line at the top counts the running
 * effects. Open {@code fx/*.p} in the editor's Particle tab to change them; turn on the Scene View's Particles to see
 * them while placing the entities. Escape (Back on Android) quits. In a dev run ({@code gradlew run} or the editor's
 * Play) saving the scene file or an effect restarts this scene.
 */
final class MainScene extends Scene {

    /** Manifest ID of the scene file the editor saves. */
    static final String SCENE = "scene.main";
    /** The effect a click or tap bursts. */
    static final String BURST = "fx.sparks";
    /** The scene entities whose one-shot effects start again, and the entity that circles. */
    static final String[] REPEATED = {"Spark fountain", "Dust puff"};
    static final String COMET = "Comet";
    /** Seconds between restarts of the one-shot effects. */
    static final float REPEAT_SECONDS = 1.5f;
    /** World units of the comet's circle around its saved position, and seconds for one turn. */
    static final float COMET_RADIUS = 3f;
    static final float COMET_SECONDS = 5f;

    private final Vector2 pointer = new Vector2();
    private Input input;
    private Particles particles;
    private World sceneWorld;
    private Label count;
    private int shownCount = -1;
    private int comet = World.NONE;
    private final Vector2 cometCentre = new Vector2();
    private float clock;
    private float sinceRepeat;

    @Override
    protected String assetGroup() {
        return null;
    }

    @Override
    protected void enter(EngineContext context) {
        input = context.input();
        World world = world();
        sceneWorld = world;
        SpriteRenderSystem sprites = new SpriteRenderSystem(world, context.renderer(), context.assets(), context.time());
        world.addSystem(sprites);
        new TextRenderer(world, context.renderer(), context.assets(), context.time()).attachTo(sprites);

        // the effects draw in the default layer, after the sprites in it; the system runs the scene's sources
        particles = new Particles(context.assets(), context.renderer().pixelsPerUnit(),
                context.renderer().layers().get(0).name());
        sprites.addLayerContent(particles);
        world.addSystem(new ParticleSystem(world, particles));

        new SceneLoader(context.assets(), context.prefabs(), context.renderer(), context.audio(), context.time())
                .load(world, SCENE, sprites);
        comet = world.findByName(COMET);
        if (comet != World.NONE) {
            cometCentre.set(world.get(comet, Transform.class).position).sub(COMET_RADIUS, 0f);
        }

        Ui ui = ui();
        ui.setSkin(UiSkins.pixel(context.assets().get("font.pixel", BitmapFont.class)), true);   // before any widget
        boolean android = Gdx.app.getType() == Application.ApplicationType.Android;
        count = new Label("", ui.skin());
        ui.root().top().add(count).padTop(6f).row();
        ui.root().add().expandY().row();
        String hint = (android ? "Tap to burst   Back" : "Click to burst   Esc") + " to quit   v"
                + DemoParticlesGame.version();
        ui.root().add(new Label(hint, ui.skin())).padBottom(8f);
    }

    /** The comet's position {@code seconds} after the start: a circle around {@code centre}, from its right edge. */
    static Vector2 cometAt(Vector2 centre, float seconds, Vector2 out) {
        float angle = seconds / COMET_SECONDS * MathUtils.PI2;
        return out.set(centre.x + COMET_RADIUS * MathUtils.cos(angle), centre.y + COMET_RADIUS * MathUtils.sin(angle));
    }

    /** The line at the top: how many effects run. */
    static String countLine(int active) {
        return active == 1 ? "1 effect running" : active + " effects running";
    }

    @Override
    protected void update(float delta) {
        if (input.justPressed("quit")) {
            Gdx.app.exit();
        }
        if (input.pointerJustDown(0)) {
            input.pointerWorld(0, pointer);
            particles.spawn(BURST, pointer.x, pointer.y);
        }
        clock += delta;
        if (comet != World.NONE && sceneWorld.isAlive(comet)) {
            Vector2 at = cometAt(cometCentre, clock, pointer);
            sceneWorld.get(comet, Transform.class).position.set(at);
        }
        sinceRepeat += delta;
        if (sinceRepeat >= REPEAT_SECONDS) {
            sinceRepeat = 0f;
            for (String name : REPEATED) {
                int e = sceneWorld.findByName(name);
                if (e != World.NONE && sceneWorld.has(e, ParticleSource.class)) {
                    sceneWorld.get(e, ParticleSource.class).finished = false;   // the system starts it again
                }
            }
        }
        particles.update(delta);
        if (particles.active() != shownCount) {
            shownCount = particles.active();
            count.setText(countLine(shownCount));
        }
    }

    @Override
    protected void exit() {
        if (particles != null) {
            particles.clear();
        }
    }
}
