package dev.ember2d.editor;

import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import dev.ember2d.desktop.StartupHelper;

public final class EditorMain {

    private EditorMain() {
    }

    public static void main(String[] args) {
        if (StartupHelper.startNewJvmIfRequired(true)) {
            return;
        }

        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("Ember2D Editor");
        config.setWindowedMode(1280, 800);
        config.setResizable(true);
        config.useVsync(true);
        config.setForegroundFPS(60);
        new Lwjgl3Application(new EditorApplication(), config);
    }
}
