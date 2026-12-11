package dev.ember2d.desktop;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Window;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3WindowAdapter;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3WindowListener;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Pixmap;
import dev.ember2d.app.AppState;
import dev.ember2d.app.EmberGame;
import dev.ember2d.core.Log;
import dev.ember2d.core.PublicApi;
import java.util.Objects;

/**
 * Desktop window handling for an {@link EmberGame} (F-005). Install with
 * {@code configuration.setWindowListener(DesktopWindow.focusListener(game))}. The listener also sets the window icon:
 * the game's {@value #GAME_ICON} asset, or the Ember2D icon when the game has none.
 */
@PublicApi
public final class DesktopWindow {

    /** The game's icon: a square PNG in the game's assets ({@code core/assets/icon.png}), 512 x 512 is plenty. */
    public static final String GAME_ICON = "icon.png";

    static final String[] EMBER_ICONS = {
        "dev/ember2d/desktop/ember-icon-128.png", "dev/ember2d/desktop/ember-icon-48.png",
        "dev/ember2d/desktop/ember-icon-32.png", "dev/ember2d/desktop/ember-icon-16.png",
    };

    private DesktopWindow() {
    }

    /**
     * Sets the window icon: the game's {@value #GAME_ICON} if its assets have one, else the Ember2D icon. Does
     * nothing on macOS (the app bundle's icon is used there). A broken icon file is logged and skipped.
     */
    public static void applyIcon(Lwjgl3Window window) {
        Pixmap[] icons = null;
        try {
            FileHandle game = Gdx.files.internal(GAME_ICON);
            if (game.exists()) {
                icons = new Pixmap[] {new Pixmap(game)};
            } else {
                icons = new Pixmap[EMBER_ICONS.length];
                for (int i = 0; i < icons.length; i++) {
                    icons[i] = new Pixmap(Gdx.files.classpath(EMBER_ICONS[i]));
                }
            }
            window.setIcon(icons);
        } catch (RuntimeException e) {
            Log.get("launcher").warn("Window icon not set: " + e.getMessage());
        } finally {
            if (icons != null) {
                for (Pixmap p : icons) {
                    if (p != null) {
                        p.dispose();
                    }
                }
            }
        }
    }

    /**
     * A window listener that releases every held input when the window loses focus, so a key held while switching
     * windows does not stay pressed (its key-up goes to the other window). The game is not paused.
     */
    public static Lwjgl3WindowListener focusListener(EmberGame game) {
        Objects.requireNonNull(game, "game");
        return new Lwjgl3WindowAdapter() {
            @Override
            public void created(Lwjgl3Window window) {
                applyIcon(window);
            }

            @Override
            public void focusLost() {
                if (game.state() == AppState.RUNNING || game.state() == AppState.SUSPENDED) {
                    game.context().input().releaseAll();
                }
            }
        };
    }
}
