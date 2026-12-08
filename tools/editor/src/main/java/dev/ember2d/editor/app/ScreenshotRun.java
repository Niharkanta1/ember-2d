package dev.ember2d.editor.app;

import dev.ember2d.editor.ui.Theme;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * {@code EditorMain --screenshot} (F-068): opens a game, then writes one picture per theme and scale, each after the
 * editor drew a few frames with it, and exits. Settings and the dock layout are not read or written.
 */
public final class ScreenshotRun {

    /** One picture: the file name and the look it is taken with. */
    public record Shot(String file, Theme.Kind theme, int scale) {
    }

    static final List<Shot> SHOTS = List.of(
            new Shot("dark.png", Theme.Kind.DARK, 100),
            new Shot("light.png", Theme.Kind.LIGHT, 100),
            new Shot("dark-125.png", Theme.Kind.DARK, 125),
            new Shot("light-125.png", Theme.Kind.LIGHT, 125));
    /** Frames drawn with a look before its picture (fonts bake, windows settle). */
    static final int SETTLE_FRAMES = 30;

    private final Path folder;
    private final Path project;
    private final String game;
    private int index;
    private int frames;

    public ScreenshotRun(Path folder, Path project, String game) {
        this.folder = Objects.requireNonNull(folder, "folder");
        this.project = Objects.requireNonNull(project, "project");
        this.game = Objects.requireNonNull(game, "game");
    }

    public Path folder() {
        return folder;
    }

    Path project() {
        return project;
    }

    String game() {
        return game;
    }

    /** The picture being prepared, or null when all are written. */
    Shot current() {
        return index < SHOTS.size() ? SHOTS.get(index) : null;
    }

    /** Whether this frame starts the current shot (its look must be applied). */
    boolean starting() {
        return frames == 0;
    }

    /** Counts a drawn frame; true when the current shot should be taken now. */
    boolean frameDrawn() {
        frames++;
        return frames >= SETTLE_FRAMES;
    }

    /** Moves to the next shot. */
    void taken() {
        index++;
        frames = 0;
    }
}
