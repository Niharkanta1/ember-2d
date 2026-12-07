package dev.ember2d.editor;

import com.badlogic.gdx.Files;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3WindowAdapter;
import dev.ember2d.desktop.StartupHelper;
import dev.ember2d.editor.app.EditorApplication;

public final class EditorMain {

    /** Window icons, converted from {@code documents/images/ember.ico}; the window system picks the closest size. */
    static final String[] ICONS = {
        "dev/ember2d/editor/ember-icon-48.png",
        "dev/ember2d/editor/ember-icon-32.png",
        "dev/ember2d/editor/ember-icon-16.png",
    };

    private EditorMain() {
    }

    public static void main(String[] args) {
        if (StartupHelper.startNewJvmIfRequired(true)) {
            return;
        }

        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("Ember2D Editor");
        config.setWindowIcon(Files.FileType.Classpath, ICONS);
        config.setWindowedMode(1280, 800);
        // Start maximized so the default dock layout (F-044) is split at full size; dock nodes keep
        // their pixel sizes when the window is maximized later.
        config.setMaximized(true);
        config.setResizable(true);
        config.useVsync(true);
        config.setForegroundFPS(60);
        EditorApplication application = new EditorApplication();
        config.setWindowListener(new Lwjgl3WindowAdapter() {
            @Override
            public boolean closeRequested() {
                return application.closeRequested();
            }
        });
        new Lwjgl3Application(application, config);
    }
}
