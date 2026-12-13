package dev.ember2d.editor;

import com.badlogic.gdx.Files;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3WindowAdapter;
import dev.ember2d.core.Log;
import dev.ember2d.desktop.CrashLog;
import dev.ember2d.desktop.StartupHelper;
import dev.ember2d.editor.app.EditorApplication;
import dev.ember2d.editor.app.ScreenshotRun;
import dev.ember2d.editor.log.EditorLog;
import dev.ember2d.editor.log.SessionInfo;
import dev.ember2d.editor.project.WorkspaceStore;
import java.io.IOException;
import java.nio.file.Path;

public final class EditorMain {

    /** Window icons, converted from {@code documents/images/ember.ico}; the window system picks the closest size. */
    static final String[] ICONS = {
        "dev/ember2d/editor/ember-icon-48.png",
        "dev/ember2d/editor/ember-icon-32.png",
        "dev/ember2d/editor/ember-icon-16.png",
    };

    private EditorMain() {
    }

    /** The editor's version: the jar's, or {@code dev} when run from the build. */
    public static String version() {
        String v = EditorMain.class.getPackage().getImplementationVersion();
        return v == null || v.isBlank() ? "dev" : v;
    }

    public static void main(String[] args) {
        if (StartupHelper.startNewJvmIfRequired(true)) {
            return;
        }
        ScreenshotRun screenshots;
        try {
            screenshots = screenshotRun(args);
        } catch (IllegalArgumentException e) {
            System.err.println(e.getMessage());
            System.err.println("Usage: EditorMain [--screenshot <folder> --project <repository> --game <name> "
                    + "[--material <id> | --particle <id> | --ui-layout <id> [--profile <id>] | --input "
                    + "| --audio [--select <id>] | --build <target> | --play-docked | --world <path> "
                    + "| --scene-view-lighting] [--scene-view-particles] [--scene <id>]]");
            System.exit(2);
            return;
        }
        // F-069: the session log starts before the window; without it the editor still runs (a Problems line says so).
        // A screenshot run logs into its own folder and leaves the user's logs alone.
        Path logDir = screenshots == null ? EditorLog.defaultDirectory() : screenshots.folder().resolve("logs");
        EditorLog log = null;
        String logProblem = null;
        try {
            log = EditorLog.start(logDir, SessionInfo.fromSystem(version()), verboseLogging());
        } catch (IOException | RuntimeException e) {
            logProblem = "The editor log could not be opened in " + logDir + ": " + e.getMessage();
        }
        try {
            run(log, logProblem, screenshots);
        } catch (RuntimeException | Error e) {
            Log.get("editor").error("The editor stopped: " + e, e);
            try {
                Path crash = CrashLog.write(e, logDir, version());
                Log.get("editor").error("Crash log written to " + crash.toAbsolutePath());
            } catch (RuntimeException writeFailure) {
                e.addSuppressed(writeFailure);
            }
            throw e;
        } finally {
            if (log != null) {
                Log.get("editor").info("Session ended");
                log.close();
            }
        }
    }

    /** Verbose logging from {@code -Dember.editor.debug=true} or the saved Help › Verbose Logging setting. */
    private static boolean verboseLogging() {
        if (Boolean.getBoolean("ember.editor.debug")) {
            return true;
        }
        try {
            return new WorkspaceStore(WorkspaceStore.defaultFile()).load().ui().verboseLog();
        } catch (IOException | RuntimeException e) {
            return false;   // the editor reports an unreadable workspace file itself
        }
    }

    /**
     * {@code --screenshot <folder> --project <repo> --game <name> [--material <id> | --particle <id> |
     * --input | --audio [--select <id>] | --scene-view-lighting] [--scene-view-particles] [--scene <id>]} (F-068,
     * F-059, F-060, F-061, F-070, F-063, F-064), or null
     * without {@code --screenshot}.
     */
    static ScreenshotRun screenshotRun(String[] args) {
        String folder = null;
        String project = null;
        String game = null;
        String material = null;
        String particle = null;
        String uiLayout = null;
        String profile = null;
        String scene = null;
        boolean lit = false;
        boolean particles = false;
        boolean input = false;
        boolean audio = false;
        boolean playDocked = false;
        String select = null;
        String build = null;
        String world = null;
        for (int i = 0; i < args.length; i++) {
            if (args[i].equals("--play-docked")) {
                playDocked = true;
                continue;
            }
            if (args[i].equals("--audio")) {
                audio = true;
                continue;
            }
            if (args[i].equals("--input")) {
                input = true;
                continue;
            }
            if (args[i].equals("--scene-view-lighting")) {
                lit = true;
                continue;
            }
            if (args[i].equals("--scene-view-particles")) {
                particles = true;
                continue;
            }
            String value = i + 1 < args.length ? args[i + 1] : null;
            switch (args[i]) {
                case "--screenshot" -> folder = required(args[i], value);
                case "--project" -> project = required(args[i], value);
                case "--game" -> game = required(args[i], value);
                case "--material" -> material = required(args[i], value);
                case "--particle" -> particle = required(args[i], value);
                case "--ui-layout" -> uiLayout = required(args[i], value);
                case "--profile" -> profile = required(args[i], value);
                case "--scene" -> scene = required(args[i], value);
                case "--select" -> select = required(args[i], value);
                case "--build" -> build = required(args[i], value);
                case "--world" -> world = required(args[i], value);   // F-082
                default -> throw new IllegalArgumentException("Unknown argument: " + args[i]);
            }
            i++;
        }
        if (folder == null && project == null && game == null && material == null && particle == null && !lit
                && !particles && uiLayout == null && profile == null && scene == null && !input
                && !audio && select == null && build == null && !playDocked && world == null) {
            return null;
        }
        if (folder == null || project == null || game == null) {
            throw new IllegalArgumentException("--screenshot needs --project and --game");
        }
        if ((material != null ? 1 : 0) + (particle != null ? 1 : 0) + (uiLayout != null ? 1 : 0) + (lit ? 1 : 0)
                + (input ? 1 : 0) + (audio ? 1 : 0) + (build != null ? 1 : 0) + (playDocked ? 1 : 0)
                + (world != null ? 1 : 0) > 1) {
            throw new IllegalArgumentException("--material, --particle, --ui-layout, --input, --audio, --build, "
                    + "--play-docked and "
                    + "--scene-view-lighting "
                    + "take different pictures; give one");
        }
        dev.ember2d.editor.release.ReleaseTarget buildTarget = null;
        if (build != null) {
            buildTarget = dev.ember2d.editor.release.ReleaseTarget.byFolderName(build);
            if (buildTarget == null) {
                throw new IllegalArgumentException("--build needs a target: test, win-x64, linux-x64, mac-x64, "
                        + "mac-m1, android-debug-apk, android-release-apk or android-bundle");
            }
        }
        if (select != null && !audio) {
            throw new IllegalArgumentException("--select needs --audio");
        }
        if (profile != null && uiLayout == null) {
            throw new IllegalArgumentException("--profile needs --ui-layout");
        }
        return new ScreenshotRun(Path.of(folder).toAbsolutePath(), Path.of(project).toAbsolutePath(), game, material,
                lit, particle, particles, uiLayout, profile).withScene(scene).withInput(input)
                .withAudio(audio, select).withBuild(buildTarget).withPlayDocked(playDocked)
                .withWorld(world);
    }

    private static String required(String option, String value) {
        if (value == null || value.startsWith("--")) {
            throw new IllegalArgumentException(option + " needs a value");
        }
        return value;
    }

    private static void run(EditorLog log, String logProblem, ScreenshotRun screenshots) {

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
        EditorApplication application = new EditorApplication(log, logProblem);
        if (screenshots != null) {
            application.screenshotRun(screenshots);
        }
        config.setWindowListener(new Lwjgl3WindowAdapter() {
            @Override
            public boolean closeRequested() {
                return application.closeRequested();
            }

            @Override
            public void filesDropped(String[] files) {
                application.filesDropped(files);   // F-054: import into the open game's assets
            }
        });
        new Lwjgl3Application(application, config);
    }
}
