package dev.ember2d.demo.audio;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import dev.ember2d.app.EngineContext;
import dev.ember2d.app.Scene;
import dev.ember2d.audio.Audio;
import dev.ember2d.audio.AudioCategory;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.input.Input;
import dev.ember2d.render.SpriteRenderSystem;
import dev.ember2d.render.Text;
import dev.ember2d.render.TextRenderer;
import dev.ember2d.scene.SceneLoader;
import dev.ember2d.ui.Ui;
import dev.ember2d.ui.UiSkins;
import java.util.Locale;

/**
 * The Audio demo (F-064): the scene file {@code scene.main} starts {@code music.calm} with a 1 s fade, looping (set in
 * the editor's Scene Settings, where Preview plays it). Keys 1 to 3 (or the touch buttons) play {@code sfx.blip},
 * {@code sfx.chime} and {@code sfx.thud}; M crossfades to the other track over {@link #CROSSFADE} seconds, as the
 * editor's Audio panel's crossfade test does; Up and Down change the music volume, Left and Right the sfx volume. The
 * screen shows the track and both volumes. Escape (Back on Android) quits.
 */
final class MainScene extends Scene {

    /** Manifest ID of the scene file the game starts with. */
    static final String SCENE = "scene.main";
    static final String CALM = "music.calm";
    static final String STORM = "music.storm";
    static final float CROSSFADE = 1.5f;
    static final float STEP = 0.1f;

    private final String sceneId;
    private Input input;
    private Audio audio;
    private Text status;

    /** @param sceneId the manifest ID of the scene file to show, for example {@code "scene.main"} */
    MainScene(String sceneId) {
        this.sceneId = sceneId;
    }

    @Override
    protected String assetGroup() {
        return null;
    }

    @Override
    protected void enter(EngineContext context) {
        input = context.input();
        audio = context.audio();
        World world = world();
        SpriteRenderSystem sprites = new SpriteRenderSystem(world, context.renderer(), context.assets(), context.time());
        world.addSystem(sprites);
        new TextRenderer(world, context.renderer(), context.assets(), context.time()).attachTo(sprites);
        if (context.assets().contains(sceneId)) {   // its music: music.calm, fade 1 s, loop
            new SceneLoader(context.assets(), context.prefabs(), context.renderer(), context.audio(), context.time())
                    .load(world, sceneId, sprites);
        }

        float x = context.renderer().camera().position.x - context.config().virtualWidth / 2f + 8f;
        float y = context.renderer().camera().position.y + context.config().virtualHeight / 2f - 8f;
        int e = world.create();
        world.add(e, new Transform()).teleport(x, y);
        status = world.add(e, new Text());
        status.font = "font.pixel";
        status.color.set(0.8f, 0.85f, 0.95f, 1f);

        Ui ui = ui();
        ui.setSkin(UiSkins.pixel(context.assets().get("font.pixel", BitmapFont.class)), true);   // before any widget
        ui.root().bottom();
        boolean android = Gdx.app.getType() == Application.ApplicationType.Android;
        String hint = (android ? "Back" : "Esc") + " to quit   v" + DemoAudioGame.version();
        ui.root().add(new Label(hint, ui.skin())).padBottom(8f);
    }

    @Override
    protected void update(float delta) {
        if (input.justPressed("quit")) {
            Gdx.app.exit();
        }
        if (input.justPressed("blip")) {
            audio.play("sfx.blip");
        }
        if (input.justPressed("chime")) {
            audio.play("sfx.chime");
        }
        if (input.justPressed("thud")) {
            audio.play("sfx.thud");
        }
        if (input.justPressed("swap_music")) {
            audio.playMusic(other(audio.currentMusic()), CROSSFADE, true);
        }
        step(AudioCategory.MUSIC, input.justPressed("music_up"), input.justPressed("music_down"));
        step(AudioCategory.SFX, input.justPressed("sfx_up"), input.justPressed("sfx_down"));
        status.text = status(audio.currentMusic(), audio.volume(AudioCategory.MUSIC), audio.volume(AudioCategory.SFX));
    }

    private void step(AudioCategory category, boolean up, boolean down) {
        if (up || down) {
            audio.setVolume(category, volumeStep(audio.volume(category), up ? 1 : -1));
        }
    }

    /** The track M switches to: storm after calm, calm otherwise. */
    static String other(String current) {
        return CALM.equals(current) ? STORM : CALM;
    }

    /** One step up or down, kept in 0..1 and rounded to tenths. */
    static float volumeStep(float volume, int direction) {
        return Math.max(0f, Math.min(1f, Math.round((volume + direction * STEP) * 10f) / 10f));
    }

    /** The lines the screen shows. */
    static String status(String track, float music, float sfx) {
        return String.format(Locale.ROOT, "music  %s%nmusic volume %3.0f%%  (Up/Down)%nsfx volume   %3.0f%%  "
                + "(Left/Right)%n%n1 blip  2 chime  3 thud%nM crossfade (%.1f s)", track == null ? "-" : track,
                music * 100f, sfx * 100f, CROSSFADE).replace("\r", "");
    }
}
