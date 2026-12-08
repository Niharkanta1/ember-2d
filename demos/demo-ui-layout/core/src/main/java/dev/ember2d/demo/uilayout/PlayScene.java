package dev.ember2d.demo.uilayout;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ProgressBar;
import dev.ember2d.app.EngineContext;
import dev.ember2d.app.Scene;
import dev.ember2d.app.Transition;
import dev.ember2d.ecs.Transform;
import dev.ember2d.ecs.World;
import dev.ember2d.input.Input;
import dev.ember2d.render.SpriteRenderSystem;
import dev.ember2d.render.Text;
import dev.ember2d.render.TextAlign;
import dev.ember2d.render.TextRenderer;
import dev.ember2d.ui.UiLayout;

/**
 * A small play scene under a HUD built from {@code ui/hud.ui.json} (F-062). The code finds the HUD's widgets by name
 * and updates them: a click or tap adds a coin to the score, and health drains by one each second and refills.
 * Escape (Back on Android) returns to the title.
 */
final class PlayScene extends Scene {

    private Input input;
    private Label score;
    private ProgressBar health;
    private int coins;
    private float drain;

    @Override
    protected void enter(EngineContext context) {
        input = context.input();
        Screens.useContext(input, "gameplay");
        World world = world();
        SpriteRenderSystem sprites = new SpriteRenderSystem(world, context.renderer(), context.assets(), context.time());
        world.addSystem(sprites);
        new TextRenderer(world, context.renderer(), context.assets(), context.time()).attachTo(sprites);
        int entity = world.create();
        world.add(entity, new Transform()).teleport(context.renderer().camera().position.x,
                context.renderer().camera().position.y);
        Text text = world.add(entity, new Text());
        text.font = "font.pixel";
        text.text = "Play";
        text.align = TextAlign.CENTER;

        bind(Screens.show(Screens.layouts(context, ui()), ui(), Screens.HUD));
    }

    /** Finds the HUD widgets this scene updates. */
    void bind(UiLayout hud) {
        score = hud.find("score", Label.class);
        health = hud.find("health", ProgressBar.class);
    }

    /** Adds one coin to the HUD's score. */
    void addCoin() {
        coins++;
        score.setText(Integer.toString(coins));
    }

    /** Moves the HUD's health bar on by {@code delta} seconds: one point a second, full again after empty. */
    void drain(float delta) {
        drain += delta;
        while (drain >= 1f) {
            drain -= 1f;
            health.setValue(health.getValue() <= health.getMinValue() ? health.getMaxValue() : health.getValue() - 1f);
        }
    }

    @Override
    protected void update(float delta) {
        if (input.justPressed("quit")) {
            context().scenes().replace(new MainScene(), Transition.fade(0.3f));
            return;
        }
        if (Gdx.input.justTouched()) {
            addCoin();
        }
        drain(delta);
    }
}
