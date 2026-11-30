package dev.ember2d.demo.ai;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import dev.ember2d.app.EngineContext;
import dev.ember2d.app.Scene;
import dev.ember2d.app.Transition;
import dev.ember2d.input.Input;
import dev.ember2d.ui.Ui;
import dev.ember2d.ui.UiSkins;

/** The AI demo's menu (F-038): the squad room, the village, the AI crowd. Escape (Back) quits. */
final class MenuScene extends Scene {

    private Input input;

    @Override
    protected void enter(EngineContext context) {
        input = context.input();
        Ui ui = ui();
        ui.setSkin(UiSkins.pixel(context.assets().get("font.pixel", BitmapFont.class)), true);
        Table menu = new Table();
        menu.add(new Label("AI demo", ui.skin())).padBottom(10f).row();
        button(menu, "Squad room: soldiers in cover", () -> go(new SquadScene()));
        button(menu, "Village: a day of routines", () -> go(new VillageScene("town")));
        button(menu, "AI crowd: measure thinking agents", () -> go(new CrowdScene()));
        menu.add(new Label("v" + DemoAiGame.version(), ui.skin())).padTop(10f).row();
        ui.root().add(menu).expand().center();
    }

    private void button(Table table, String text, Runnable action) {
        TextButton b = new TextButton(text, ui().skin());
        b.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, com.badlogic.gdx.scenes.scene2d.Actor actor) {
                action.run();
            }
        });
        table.add(b).pad(2f).height(16f).fillX().row();
    }

    private void go(Scene scene) {
        context().scenes().replace(scene, Transition.fade(0.3f));
    }

    @Override
    protected void update(float delta) {
        if (input.justPressed("quit")) {
            Gdx.app.exit();
        }
    }
}
