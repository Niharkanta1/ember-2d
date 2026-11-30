package dev.ember2d.demo.stress;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import dev.ember2d.app.EngineContext;
import dev.ember2d.app.Scene;
import dev.ember2d.app.Transition;
import dev.ember2d.ui.MenuList;
import dev.ember2d.ui.Ui;
import dev.ember2d.ui.UiSkins;

/** The Stress Lab's menu (F-037): the seven scenes, the results, and Quit on desktop. */
final class MenuScene extends Scene {

    @Override
    protected void enter(EngineContext context) {
        context.input().pushContext("ui");
        Ui ui = ui();
        ui.setSkin(UiSkins.pixel(context.assets().get("font.pixel", BitmapFont.class)), true);
        MenuList menu = new MenuList(ui);
        for (int i = 0; i < Scenes.NAMES.length; i++) {
            String name = Scenes.NAMES[i];
            menu.add(Scenes.TITLES[i], () -> context.scenes().replace(Scenes.create(name), Transition.fade(0.3f)));
        }
        menu.add("Results", () -> context.scenes().replace(new ResultsScene(), Transition.fade(0.3f)));
        boolean android = Gdx.app.getType() == Application.ApplicationType.Android;
        if (!android) {
            menu.add("Quit", () -> Gdx.app.exit());
        } else {
            menu.onBack(() -> Gdx.app.exit());
        }
        Table root = ui.root();
        root.add(new Label("Stress Lab", ui.skin())).padBottom(4f).row();
        root.add(new Label("how far the engine goes at 60 fps   v" + DemoStressLabGame.version()
                + (context.config().devMode ? "  (dev build)" : ""), ui.skin())).padBottom(8f).row();
        root.add(menu);
    }

    @Override
    protected void exit() {
        context().input().popContext();
    }
}
