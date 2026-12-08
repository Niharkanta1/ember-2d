package dev.ember2d.demo.uilayout;

import com.badlogic.gdx.scenes.scene2d.ui.CheckBox;
import com.badlogic.gdx.scenes.scene2d.ui.Slider;
import dev.ember2d.app.EngineContext;
import dev.ember2d.app.Scene;
import dev.ember2d.app.Transition;
import dev.ember2d.input.Input;
import dev.ember2d.ui.UiLayout;
import dev.ember2d.ui.UiLayoutEvent;
import dev.ember2d.ui.UiLayouts;

/**
 * The options screen, built from {@code ui/options.ui.json} (F-062): vertical tabs for Audio (a check box, a slider
 * and a vertical slider), Display (the built-in fullscreen check box, desktop only) and Language. Q/E or the shoulder
 * buttons change tabs. Back or Escape (Back on Android) returns to
 * the title.
 */
final class OptionsScene extends Scene {

    private Input input;

    @Override
    protected void enter(EngineContext context) {
        input = context.input();
        Screens.useContext(input, "ui");
        UiLayouts layouts = Screens.layouts(context, ui());
        layouts.listen(this::onEvent);
        UiLayout layout = Screens.show(layouts, ui(), Screens.OPTIONS);
        // the layout holds the defaults; show the choices made earlier in this run
        layout.find("music", CheckBox.class).setChecked(Screens.music);
        layout.find("volume", Slider.class).setValue(Screens.volume);
        layout.find("effects", Slider.class).setValue(Screens.effects);
    }

    private void onEvent(UiLayoutEvent event) {
        switch (event.event()) {
            case "music" -> Screens.music = event.value() != 0f;
            case "volume" -> Screens.volume = event.value();
            case "effects" -> Screens.effects = event.value();
            case "lang_en" -> context().strings().setLanguage("en");
            case "lang_de" -> context().strings().setLanguage("de");
            case "back" -> back();
            default -> {
            }
        }
    }

    private void back() {
        context().scenes().replace(new MainScene(), Transition.fade(0.3f));
    }

    @Override
    protected void update(float delta) {
        if (input.justPressed("ui_back")) {
            back();
        }
    }
}
