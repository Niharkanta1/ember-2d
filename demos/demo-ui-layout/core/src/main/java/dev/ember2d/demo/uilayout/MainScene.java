package dev.ember2d.demo.uilayout;

import com.badlogic.gdx.Gdx;
import dev.ember2d.app.EngineContext;
import dev.ember2d.app.Scene;
import dev.ember2d.app.Transition;
import dev.ember2d.ui.UiLayoutEvent;
import dev.ember2d.ui.UiLayouts;

/**
 * The title screen, built from {@code ui/title.ui.json} (F-062): a heading and a menu. Play opens the HUD scene,
 * Options the options screen, Language switches between English and German (every keyed text follows), and Quit or
 * Escape (Back on Android, the menu's {@code back}) quits.
 */
final class MainScene extends Scene {

    @Override
    protected void enter(EngineContext context) {
        Screens.useContext(context.input(), "ui");
        UiLayouts layouts = Screens.layouts(context, ui());
        layouts.listen(this::onEvent);
        Screens.show(layouts, ui(), Screens.TITLE);
    }

    private void onEvent(UiLayoutEvent event) {
        switch (event.event()) {
            case "play" -> context().scenes().replace(new PlayScene(), Transition.fade(0.3f));
            case "options" -> context().scenes().replace(new OptionsScene(), Transition.fade(0.3f));
            case "language" -> context().strings().setLanguage(
                    Screens.nextLanguage(context().strings().languages(), context().strings().language()));
            case "quit" -> Gdx.app.exit();
            default -> {
            }
        }
    }
}
