package dev.ember2d.editor.app;

import dev.ember2d.editor.ui.Theme;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * {@code EditorMain --screenshot} (F-068): opens a game, then writes one picture per theme and scale, each after the
 * editor drew a few frames with it, and exits. Settings and the dock layout are not read or written. With
 * {@code --material <id>} (F-059) it opens that material's tab, holds its preview at {@code u_time} 1 s and writes one
 * picture, {@code material-<id>.png}. With {@code --scene-view-lighting} (F-060) it turns on the Scene View's lighting
 * preview and writes one picture, {@code scene-view-lit.png}.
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
    private final String material;
    private final boolean sceneViewLighting;
    private final List<Shot> shots;
    private int index;
    private int frames;

    public ScreenshotRun(Path folder, Path project, String game) {
        this(folder, project, game, null, false);
    }

    /** {@code material}: a material ID to capture in its tab, or null for the look pictures. */
    public ScreenshotRun(Path folder, Path project, String game, String material) {
        this(folder, project, game, material, false);
    }

    /**
     * {@code material}: a material ID to capture in its tab, or null; {@code sceneViewLighting}: one picture of the
     * editor with the Scene View lit (F-060). Without either, the look pictures.
     */
    public ScreenshotRun(Path folder, Path project, String game, String material, boolean sceneViewLighting) {
        this.folder = Objects.requireNonNull(folder, "folder");
        this.project = Objects.requireNonNull(project, "project");
        this.game = Objects.requireNonNull(game, "game");
        this.material = material;
        this.sceneViewLighting = sceneViewLighting;
        if (material != null) {
            this.shots = List.of(new Shot("material-" + material.replaceAll("[^A-Za-z0-9_.-]", "_") + ".png",
                    Theme.Kind.DARK, 100));
        } else if (sceneViewLighting) {
            this.shots = List.of(new Shot("scene-view-lit.png", Theme.Kind.DARK, 100));
        } else {
            this.shots = SHOTS;
        }
    }

    /** Whether the Scene View's lighting preview is turned on for the picture (F-060). */
    public boolean sceneViewLighting() {
        return sceneViewLighting;
    }

    /** The material to capture, or null. */
    public String material() {
        return material;
    }

    /** The pictures this run writes, in order. */
    public List<Shot> shots() {
        return shots;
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
        return index < shots.size() ? shots.get(index) : null;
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
