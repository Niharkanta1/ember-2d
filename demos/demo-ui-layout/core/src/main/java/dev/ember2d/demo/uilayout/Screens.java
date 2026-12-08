package dev.ember2d.demo.uilayout;

import dev.ember2d.app.DisplaySettings;
import dev.ember2d.app.EngineContext;
import dev.ember2d.input.Input;
import dev.ember2d.ui.Ui;
import dev.ember2d.ui.UiLayout;
import dev.ember2d.ui.UiLayouts;

/**
 * Shared by the demo's scenes: a {@link UiLayouts} for a scene's UI with the fullscreen check box saving its choice,
 * the layout IDs, and the audio choices the options screen changes (kept for the run; a real game would save them
 * and set its music volume).
 */
final class Screens {

    static final String TITLE = "ui.title";
    static final String OPTIONS = "ui.options";
    static final String HUD = "ui.hud";

    static boolean music = true;
    static float volume = 80f;
    static float effects = 6f;

    private static boolean displayApplied;

    private Screens() {
    }

    /** Layouts for {@code ui}; the first call also restores the saved fullscreen choice. */
    static UiLayouts layouts(EngineContext context, Ui ui) {
        if (!displayApplied) {
            displayApplied = true;
            DisplaySettings.apply(context);
        }
        UiLayouts layouts = new UiLayouts(context.assets(), ui, context.strings(), context.events());
        DisplaySettings.attach(context, layouts);
        return layouts;
    }

    /** Builds a layout and lets it fill the scene's UI. */
    static UiLayout show(UiLayouts layouts, Ui ui, String layoutId) {
        UiLayout layout = layouts.load(layoutId);
        ui.root().add(layout.root()).grow();
        return layout;
    }

    /**
     * Makes {@code context} the only one above {@code gameplay}: {@code "ui"} for the menu screens (menus, tabs and
     * sliders read {@code ui_nav}, {@code ui_confirm}, {@code ui_back} and the tab actions), {@code "gameplay"} for
     * play. The stack lives across scenes.
     */
    static void useContext(Input input, String context) {
        while (!"gameplay".equals(input.topContext())) {
            input.popContext();
        }
        if (!"gameplay".equals(context)) {
            input.pushContext(context);
        }
    }

    /** The next language after the current one, in the order of the string tables. */
    static String nextLanguage(java.util.List<String> languages, String current) {
        if (languages.isEmpty()) {
            return current;
        }
        int i = languages.indexOf(current);
        return languages.get((i + 1) % languages.size());
    }
}
