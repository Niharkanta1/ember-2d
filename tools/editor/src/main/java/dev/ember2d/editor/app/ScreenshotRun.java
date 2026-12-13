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
 * preview and writes one picture, {@code scene-view-lit.png}. With {@code --particle <id>} (F-061) it opens that
 * effect's Particle tab and writes {@code particle-<id>.png}; with {@code --scene-view-particles} it turns on the Scene
 * View's particles and writes {@code scene-view-particles.png} (or {@code scene-view-lit.png} with the lighting too).
 * With {@code --ui-layout <id>} (F-062) it opens that layout's UI Layout tab, optionally at {@code --profile <id>}
 * ({@code desktop}, {@code desktop1080}, {@code fullscreen}, {@code phone}, {@code tablet}), and writes
 * {@code ui-<id>.png} (or {@code ui-<id>-<profile>.png}). With {@code --scene <id>} (F-070) the World opens that
 * scene file first. With {@code --input} (F-063) it opens the game's Input tab and writes {@code input.png}. With
 * {@code --audio [--select <id>]} (F-064) it opens the Audio panel, selects the asset and writes {@code audio.png}.
 * With {@code --build <target>} (F-066, a target folder name such as {@code win-x64}) it opens the Build panel on
 * that target and writes {@code build.png}. With {@code --play-docked} (F-071) it plays the game docked and writes
 * {@code play-docked.png} once the Game panel has received frames (or after four minutes).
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
    private final String particle;
    private final boolean sceneViewParticles;
    private final String uiLayout;
    private final String profile;
    private List<Shot> shots;
    private String scene;
    private boolean input;
    private boolean audio;
    private dev.ember2d.editor.release.ReleaseTarget build;
    private boolean playDocked;
    private String world;
    private long playDockedSince;
    private String audioSelect;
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
        this(folder, project, game, material, sceneViewLighting, null, false);
    }

    /**
     * As above, plus {@code particle}: a particle effect ID to capture in its Particle tab, or null; and
     * {@code sceneViewParticles}: the Scene View draws the scene's particle sources (F-061).
     */
    public ScreenshotRun(Path folder, Path project, String game, String material, boolean sceneViewLighting,
            String particle, boolean sceneViewParticles) {
        this(folder, project, game, material, sceneViewLighting, particle, sceneViewParticles, null, null);
    }

    /** As above, plus {@code uiLayout}: a UI layout ID to capture in its tab, at {@code profile} (or the saved one). */
    public ScreenshotRun(Path folder, Path project, String game, String material, boolean sceneViewLighting,
            String particle, boolean sceneViewParticles, String uiLayout, String profile) {
        this.uiLayout = uiLayout;
        this.profile = profile;
        this.folder = Objects.requireNonNull(folder, "folder");
        this.project = Objects.requireNonNull(project, "project");
        this.game = Objects.requireNonNull(game, "game");
        this.material = material;
        this.sceneViewLighting = sceneViewLighting;
        this.particle = particle;
        this.sceneViewParticles = sceneViewParticles;
        if (material != null) {
            this.shots = List.of(new Shot("material-" + material.replaceAll("[^A-Za-z0-9_.-]", "_") + ".png",
                    Theme.Kind.DARK, 100));
        } else if (uiLayout != null) {
            this.shots = List.of(new Shot("ui-" + (uiLayout + (profile == null ? "" : "-" + profile))
                    .replaceAll("[^A-Za-z0-9_.-]", "_") + ".png", Theme.Kind.DARK, 100));
        } else if (particle != null) {
            this.shots = List.of(new Shot("particle-" + particle.replaceAll("[^A-Za-z0-9_.-]", "_") + ".png",
                    Theme.Kind.DARK, 100));
        } else if (sceneViewLighting) {
            this.shots = List.of(new Shot("scene-view-lit.png", Theme.Kind.DARK, 100));
        } else if (sceneViewParticles) {
            this.shots = List.of(new Shot("scene-view-particles.png", Theme.Kind.DARK, 100));
        } else {
            this.shots = SHOTS;
        }
    }

    /** {@code --scene <id>} (F-070): the scene file to open in the World before the pictures; null for the default. */
    public ScreenshotRun withScene(String sceneId) {
        this.scene = sceneId;
        return this;
    }

    /** {@code --input} (F-063): one picture of the game's Input tab, {@code input.png}. */
    public ScreenshotRun withInput(boolean on) {
        this.input = on;
        if (on) {
            this.shots = List.of(new Shot("input.png", Theme.Kind.DARK, 100));
        }
        return this;
    }

    /** {@code --audio [--select <id>]} (F-064): one picture of the Audio panel, {@code audio.png}. */
    public ScreenshotRun withAudio(boolean on, String select) {
        this.audio = on;
        this.audioSelect = select;
        if (on) {
            this.shots = List.of(new Shot("audio.png", Theme.Kind.DARK, 100));
        }
        return this;
    }

    /** {@code --build <target>} (F-066): one picture of the Build panel on that target, {@code build.png}. */
    public ScreenshotRun withBuild(dev.ember2d.editor.release.ReleaseTarget target) {
        this.build = target;
        if (target != null) {
            this.shots = List.of(new Shot("build.png", Theme.Kind.DARK, 100));
        }
        return this;
    }

    /** {@code --play-docked} (F-071): one picture of the game playing in the Game panel, {@code play-docked.png}. */
    public ScreenshotRun withPlayDocked(boolean on) {
        this.playDocked = on;
        if (on) {
            this.shots = List.of(new Shot("play-docked.png", Theme.Kind.DARK, 100));
        }
        return this;
    }

    public boolean playDocked() {
        return playDocked;
    }

    /** {@code --world <path>} (F-082): one picture of a World tab, {@code world.png}; the path is in the assets. */
    public ScreenshotRun withWorld(String path) {
        this.world = path;
        if (path != null) {
            this.shots = List.of(new Shot("world.png", Theme.Kind.DARK, 100));
        }
        return this;
    }

    public String world() {
        return world;
    }

    /** Ready once the Game panel has 60 frames, or four minutes after the first call (the picture then shows why). */
    boolean playDockedReady(long framesReceived, long nowNanos) {
        if (playDockedSince == 0) {
            playDockedSince = nowNanos;
        }
        return framesReceived >= 60 || nowNanos - playDockedSince > 240_000_000_000L;
    }

    /** The Build panel's target for the picture, or null (F-066). */
    public dev.ember2d.editor.release.ReleaseTarget build() {
        return build;
    }

    /** Whether the picture shows the Audio panel (F-064). */
    public boolean audio() {
        return audio;
    }

    /** The asset selected in the Audio panel for the picture, or null. */
    public String audioSelect() {
        return audioSelect;
    }

    /** Whether the picture shows the game's Input tab (F-063). */
    public boolean input() {
        return input;
    }

    /** The scene to open, or null for the one the game opens at. */
    public String scene() {
        return scene;
    }

    /** Whether the Scene View's lighting preview is turned on for the picture (F-060). */
    public boolean sceneViewLighting() {
        return sceneViewLighting;
    }

    /** Whether the Scene View draws the scene's particle sources for the picture (F-061). */
    public boolean sceneViewParticles() {
        return sceneViewParticles;
    }

    /** The particle effect to capture in its tab, or null. */
    public String particle() {
        return particle;
    }

    /** The UI layout to capture in its tab, or null (F-062). */
    public String uiLayout() {
        return uiLayout;
    }

    /** The UI Layout preview's profile for the picture, or null for the saved one. */
    public String profile() {
        return profile;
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
