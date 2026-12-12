package dev.ember2d.editor.project;

import dev.ember2d.core.Log;
import dev.ember2d.tools.newgame.NewGame;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

public final class GradleTaskRunner implements AutoCloseable {

    private static final int MAX_OUTPUT_LINES = 1000;
    private static final Duration SHUTDOWN_TIMEOUT = Duration.ofSeconds(5);
    /** Task Output lines copied into the log when a task fails (F-069). */
    static final int FAILURE_LINES = 40;
    private static final Log LOG = Log.get("editor.task");

    private final Deque<String> output = new ArrayDeque<>();
    private Process process;
    private Integer exitCode;
    /** Whether the output reader of the current task has ended (its exit code, if any, is recorded by then). */
    private boolean readerDone;
    /** When {@link #isRunning} first saw the process ended while its output was still open, or 0. */
    private long deadSeenNanos;
    /** How long the output may stay open after the process ended (a child such as an adb server can hold it). */
    static final long OUTPUT_GRACE_NANOS = 2_000_000_000L;
    private String outputProblem;
    private long taskVersion;
    private boolean cancelRequested;
    private String taskName = "";
    private long startNanos;

    public synchronized void runDesktop(ProjectInspector.Inspection project, ProjectInspector.GameProject game)
            throws IOException {
        runDesktop(project, game, Map.of());
    }

    /**
     * Runs the game's desktop launcher with extra environment variables, which Gradle passes on to the game process
     * (F-051: {@code EMBER_EDITOR_LINK}).
     */
    public synchronized void runDesktop(ProjectInspector.Inspection project, ProjectInspector.GameProject game,
            Map<String, String> environment) throws IOException {
        runDesktop(project, game, environment, null);
    }

    /**
     * As {@link #runDesktop(ProjectInspector.Inspection, ProjectInspector.GameProject, Map)}, with a Gradle init script
     * (F-047: a demo played with its unsaved scene edits), or none when {@code initScript} is null.
     */
    public synchronized void runDesktop(ProjectInspector.Inspection project, ProjectInspector.GameProject game,
            Map<String, String> environment, Path initScript) throws IOException {
        requireSupportedProject(project);
        Objects.requireNonNull(game, "game");
        if (!project.games().contains(game)) {
            throw new IllegalArgumentException("The selected game is not a supported project in this repository.");
        }
        start(project.root(), desktopArguments(game, initScript), environment);
    }

    static List<String> desktopArguments(ProjectInspector.GameProject game, Path initScript) {
        List<String> arguments = new ArrayList<>();
        if (initScript != null) {
            arguments.add("--init-script");
            arguments.add(initScript.toAbsolutePath().normalize().toString());
        }
        arguments.add(game.gradlePath() + ":desktop:run");
        return List.copyOf(arguments);
    }

    /** Runs {@code assetManifest -Pgame=<game>} so new asset files (such as a first scene) get manifest entries. */
    public synchronized void updateManifest(ProjectInspector.Inspection project, ProjectInspector.GameProject game)
            throws IOException {
        List<String> arguments = manifestArguments(project, game);
        start(project.root(), arguments);
    }

    static List<String> manifestArguments(ProjectInspector.Inspection project, ProjectInspector.GameProject game) {
        Objects.requireNonNull(project, "project");
        if (!project.supported()) {
            throw new IllegalArgumentException("Open a supported Ember2D repository before running Gradle tasks.");
        }
        Objects.requireNonNull(game, "game");
        if (!project.games().contains(game)) {
            throw new IllegalArgumentException("The selected game is not a supported project in this repository.");
        }
        return List.of(":tools:asset-tools:assetManifest", "-Pgame=" + game.name());
    }

    /**
     * Runs {@code makeClips} (F-028, from the Animation tab, F-058): a clip set from a folder of sprite strips or an
     * Aseprite export under the game's assets. Blank options are left out; the tool also updates the manifest.
     */
    public synchronized void makeClips(ProjectInspector.Inspection project, ProjectInspector.GameProject game,
            String from, String name, String frame, String duration) throws IOException {
        start(project.root(), makeClipsArguments(project, game, from, name, frame, duration));
    }

    static List<String> makeClipsArguments(ProjectInspector.Inspection project, ProjectInspector.GameProject game,
            String from, String name, String frame, String duration) {
        manifestArguments(project, game);   // same project and game checks
        if (from == null || from.isBlank()) {
            throw new IllegalArgumentException("Make Clips needs a folder or an Aseprite export (from)");
        }
        List<String> arguments = new ArrayList<>(List.of(":tools:asset-tools:makeClips", "-Pgame=" + game.name(),
                "-Pfrom=" + from.strip()));
        if (name != null && !name.isBlank()) {
            arguments.add("-Pname=" + name.strip());
        }
        if (frame != null && !frame.isBlank()) {
            arguments.add("-Pframe=" + frame.strip());
        }
        if (duration != null && !duration.isBlank()) {
            arguments.add("-Pduration=" + duration.strip());
        }
        return List.copyOf(arguments);
    }

    /** Runs {@code :demos:<game>:core:componentSchema}, which writes the game's component schema (F-049). */
    public synchronized void updateComponentSchema(ProjectInspector.Inspection project,
            ProjectInspector.GameProject game) throws IOException {
        List<String> arguments = componentSchemaArguments(project, game);
        start(project.root(), arguments);
    }

    static List<String> componentSchemaArguments(ProjectInspector.Inspection project,
            ProjectInspector.GameProject game) {
        manifestArguments(project, game);   // same project and game checks
        return List.of(game.gradlePath() + ":core:componentSchema");
    }

    /**
     * After prefab files changed (F-053): one Gradle run of {@code assetManifest} (when {@code manifest}),
     * {@code :demos:<game>:core:tiledTypes} (when the game has that task) and {@code componentSchema}, in that order.
     */
    public synchronized void updatePrefabOutputs(ProjectInspector.Inspection project, ProjectInspector.GameProject game,
            boolean manifest) throws IOException {
        start(project.root(), prefabOutputArguments(project, game, manifest, hasTiledTypes(game)));
    }

    static List<String> prefabOutputArguments(ProjectInspector.Inspection project, ProjectInspector.GameProject game,
            boolean manifest, boolean tiledTypes) {
        List<String> arguments = new ArrayList<>();
        if (manifest) {
            arguments.addAll(manifestArguments(project, game));
        } else {
            manifestArguments(project, game);   // same project and game checks
        }
        if (tiledTypes) {
            arguments.add(game.gradlePath() + ":core:tiledTypes");
        }
        arguments.addAll(componentSchemaArguments(project, game));
        return List.copyOf(arguments);
    }

    /**
     * Compiles the game's core project and writes its runtime classpath (F-075: the Level Graph preview loads the
     * game's own steps), with the init script {@code dev.ember2d.editor.levelgen.GameSteps#initScript} wrote.
     */
    public synchronized void levelgenClasspath(ProjectInspector.Inspection project, ProjectInspector.GameProject game,
            Path initScript, String task) throws IOException {
        manifestArguments(project, game);   // same project and game checks
        start(project.root(), List.of("--init-script", initScript.toAbsolutePath().normalize().toString(),
                game.gradlePath() + ":core:" + task));
    }

    /** Runs {@code :demos:<game>:core:tiledTypes} (F-054, Tasks menu); only for games that have the task. */
    public synchronized void updateTiledTypes(ProjectInspector.Inspection project, ProjectInspector.GameProject game)
            throws IOException {
        start(project.root(), tiledTypesArguments(project, game));
    }

    static List<String> tiledTypesArguments(ProjectInspector.Inspection project, ProjectInspector.GameProject game) {
        manifestArguments(project, game);   // same project and game checks
        return List.of(game.gradlePath() + ":core:tiledTypes");
    }

    /**
     * Runs a Build panel target (F-066): the game's tests, a Construo desktop package or an Android build, with the same
     * task the command line uses. No property is passed on the command line, so no signing value can appear in it.
     */
    public synchronized void runRelease(ProjectInspector.Inspection project, ProjectInspector.GameProject game,
            String gameTask) throws IOException {
        start(project.root(), releaseArguments(project, game, gameTask));
    }

    /**
     * Tasks › Clean Build Files (F-066 amendment): Gradle's {@code clean} for each module the game has, which deletes
     * their {@code build/} folders (also what Play and Android Play leave).
     */
    public synchronized void cleanGame(ProjectInspector.Inspection project, ProjectInspector.GameProject game)
            throws IOException {
        start(project.root(), cleanArguments(project, game));
    }

    static List<String> cleanArguments(ProjectInspector.Inspection project, ProjectInspector.GameProject game) {
        List<String> out = new ArrayList<>();
        for (String module : List.of("core", "desktop", "android")) {
            if (Files.isRegularFile(game.root().resolve(module).resolve("build.gradle"))) {
                out.addAll(releaseArguments(project, game, ":" + module + ":clean"));
            }
        }
        if (out.isEmpty()) {
            throw new IllegalArgumentException("The game has no core, desktop or android module to clean.");
        }
        return out;
    }

    /** {@code gameTask} is a task path inside the game, for example {@code :android:bundleRelease}. */
    static List<String> releaseArguments(ProjectInspector.Inspection project, ProjectInspector.GameProject game,
            String gameTask) {
        Objects.requireNonNull(project, "project");
        if (!project.supported()) {
            throw new IllegalArgumentException("Open a supported Ember2D repository before running Gradle tasks.");
        }
        Objects.requireNonNull(game, "game");
        if (!project.games().contains(game)) {
            throw new IllegalArgumentException("The selected game is not a supported project in this repository.");
        }
        Objects.requireNonNull(gameTask, "gameTask");
        if (!gameTask.matches("(:[A-Za-z][A-Za-z0-9]*)+")) {
            throw new IllegalArgumentException("Not a task path: " + gameTask);
        }
        return List.of(game.gradlePath() + gameTask);
    }

    /**
     * Play on Emulator / Phone (F-071): builds and installs the game's debug APK on one device, as the
     * {@code run-demo-android-*.bat} scripts do, with {@code ANDROID_SERIAL} choosing the device.
     */
    public synchronized void installAndroid(ProjectInspector.Inspection project, ProjectInspector.GameProject game,
            String serial) throws IOException {
        start(project.root(), installArguments(project, game), androidSerial(serial));
    }

    static List<String> installArguments(ProjectInspector.Inspection project, ProjectInspector.GameProject game) {
        return releaseArguments(project, game, ":android:installDebug");
    }

    static Map<String, String> androidSerial(String serial) {
        if (serial == null || !serial.matches("[A-Za-z0-9._:-]+")) {
            throw new IllegalArgumentException("Not a device serial: " + serial);
        }
        return Map.of("ANDROID_SERIAL", serial);
    }

    /** Whether the game's core build file registers a {@code tiledTypes} task (games made by newGame do, F-009). */
    public static boolean hasTiledTypes(ProjectInspector.GameProject game) {
        Path build = game.root().resolve("core/build.gradle");
        try {
            return Files.isRegularFile(build) && Files.readString(build, StandardCharsets.UTF_8)
                    .contains("register('tiledTypes'");
        } catch (IOException e) {
            return false;
        }
    }

    public synchronized void createGame(ProjectInspector.Inspection project, NewGame.Options options)
            throws IOException {
        requireSupportedProject(project);
        Objects.requireNonNull(options, "options");
        List<String> problems = options.problems();
        if (!problems.isEmpty()) {
            throw new IllegalArgumentException(String.join("; ", problems));
        }
        start(project.root(), List.of(
                ":tools:new-game:newGame",
                "-PgameName=" + options.name(),
                "-PgamePackage=" + options.pkg(),
                "-PgameTitle=" + options.title(),
                "-Ptemplate=" + options.template()));
    }

    private void requireSupportedProject(ProjectInspector.Inspection project) {
        Objects.requireNonNull(project, "project");
        if (!project.supported()) {
            throw new IllegalArgumentException("Open a supported Ember2D repository before running Gradle tasks.");
        }
    }

    private synchronized void start(Path projectRoot, List<String> taskArguments) throws IOException {
        start(projectRoot, taskArguments, Map.of());
    }

    private synchronized void start(Path projectRoot, List<String> taskArguments, Map<String, String> environment)
            throws IOException {
        if (isRunning()) {
            throw new IllegalStateException("A Gradle task is already running.");
        }
        Path wrapperJar = projectRoot.resolve("gradle/wrapper/gradle-wrapper.jar");
        if (!Files.isRegularFile(wrapperJar)) {
            throw new IOException("Gradle wrapper jar is missing: " + wrapperJar);
        }
        Path java = javaExecutable();
        List<String> command = buildCommand(java, wrapperJar, taskArguments);

        ProcessBuilder builder = new ProcessBuilder(command);
        builder.directory(projectRoot.toFile());
        builder.redirectErrorStream(true);
        builder.environment().putAll(environment);
        Process started = builder.start();

        output.clear();
        outputProblem = null;
        exitCode = null;
        readerDone = false;
        deadSeenNanos = 0;
        cancelRequested = false;
        taskVersion++;
        process = started;
        taskName = String.join(" ", taskArguments);
        startNanos = System.nanoTime();
        LOG.info("Task started: " + taskName + " in " + projectRoot);
        LOG.debug("Command: " + String.join(" ", command));
        append("Running: " + String.join(" ", taskArguments));
        Thread reader = new Thread(() -> readOutput(started), "ember-editor-gradle-output");
        reader.setDaemon(true);
        reader.start();
    }

    static List<String> buildCommand(Path java, Path wrapperJar, List<String> taskArguments) {
        List<String> command = new ArrayList<>();
        command.add(java.toString());
        command.add("-classpath");
        command.add(wrapperJar.toString());
        command.add("org.gradle.wrapper.GradleWrapperMain");
        command.add("--no-daemon");
        command.add("--console=plain");
        command.addAll(taskArguments);
        return List.copyOf(command);
    }

    private Path javaExecutable() throws IOException {
        String executable = System.getProperty("os.name").toLowerCase().contains("win") ? "java.exe" : "java";
        Path java = Path.of(System.getProperty("java.home"), "bin", executable);
        if (!Files.isRegularFile(java)) {
            throw new IOException("Java executable is missing: " + java);
        }
        return java;
    }

    private void readOutput(Process taskProcess) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(taskProcess.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                append(line);
            }
        } catch (IOException e) {
            synchronized (this) {
                outputProblem = "Could not read Gradle output: " + e.getMessage();
                append(outputProblem);
            }
        }

        try {
            int result = taskProcess.waitFor();
            synchronized (this) {
                if (taskProcess == process) {
                    recordExit(result);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            synchronized (this) {
                outputProblem = "Waiting for the Gradle task was interrupted.";
                append(outputProblem);
            }
        } finally {
            synchronized (this) {
                if (taskProcess == process) {   // not a newer task's
                    readerDone = true;
                }
            }
        }
    }

    /**
     * The log line for a finished task: name, exit code and time; a failed task (not cancelled) adds its last
     * {@link #FAILURE_LINES} output lines.
     */
    static String endMessage(String task, int exitCode, boolean cancelled, Duration took, List<String> output) {
        String time = String.format(java.util.Locale.ROOT, "%.1f s", took.toMillis() / 1000.0);
        if (cancelled) {
            return "Task cancelled: " + task + " (exit code " + exitCode + ", " + time + ")";
        }
        if (exitCode == 0) {
            return "Task finished: " + task + " (" + time + ")";
        }
        StringBuilder text = new StringBuilder("Task failed: " + task + " (exit code " + exitCode + ", " + time
                + "); last output lines:");
        for (String line : output.subList(Math.max(0, output.size() - FAILURE_LINES), output.size())) {
            text.append(System.lineSeparator()).append("    ").append(line);
        }
        return text.toString();
    }

    /** Adds an editor line to Task Output (F-051: link notes). */
    public synchronized void note(String line) {
        append(line);
    }

    private synchronized void append(String line) {
        if (output.size() == MAX_OUTPUT_LINES) {
            output.removeFirst();
        }
        output.addLast(line);
    }

    /** The running or last task's Gradle arguments (the toolbar shows them, F-068). */
    public synchronized String taskLabel() {
        return taskName;
    }

    /**
     * Whether a task is running: until its process has ended and its output was read to the end, so that
     * {@link #exitCode()} is set once this turns false (the Build panel read null in that gap and called a good
     * build failed).
     */
    public synchronized boolean isRunning() {
        if (process == null || exitCode != null) {
            return false;
        }
        if (process.isAlive()) {
            return true;
        }
        if (readerDone) {
            return false;   // the reader ended without an exit code (interrupted)
        }
        long now = System.nanoTime();
        if (deadSeenNanos == 0) {
            deadSeenNanos = now;
        }
        if (now - deadSeenNanos < OUTPUT_GRACE_NANOS) {
            return true;   // the last output lines are still being read
        }
        recordExit(process.exitValue());   // something else holds the output open; the task itself has ended
        return false;
    }

    /** Sets the exit code once and logs the end of the task. */
    private void recordExit(int result) {
        if (exitCode != null) {
            return;
        }
        exitCode = result;
        append("Gradle task exited with code " + result + ".");
        Duration took = Duration.ofNanos(System.nanoTime() - startNanos);
        String message = endMessage(taskName, result, cancelRequested, took, List.copyOf(output));
        if (result == 0 || cancelRequested) {
            LOG.info(message);
        } else {
            LOG.warn(message);
        }
    }

    public synchronized List<String> outputLines() {
        return List.copyOf(output);
    }

    public synchronized Integer exitCode() {
        return exitCode;
    }

    public synchronized long taskVersion() {
        return taskVersion;
    }

    public synchronized String status() {
        if (process == null) {
            return "No task has run in this session.";
        }
        if (isRunning()) {
            if (cancelRequested) {
                return "Cancellation requested";
            }
            return outputProblem == null ? "Running" : "Running; " + outputProblem;
        }
        if (exitCode != null) {
            if (cancelRequested) {
                return "Cancelled with exit code " + exitCode;
            }
            return "Finished with exit code " + exitCode;
        }
        return outputProblem == null ? "Waiting for task exit status." : outputProblem;
    }

    public synchronized void cancel() {
        if (process == null || !process.isAlive()) {
            return;
        }
        cancelRequested = true;
        destroyTree(process, false);
        append("Cancellation requested.");
    }

    @Override
    public void close() {
        Process current;
        synchronized (this) {
            current = process;
        }
        if (current == null || !current.isAlive()) {
            return;
        }
        destroyTree(current, false);
        try {
            if (!current.waitFor(SHUTDOWN_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)) {
                destroyTree(current, true);
                if (!current.waitFor(SHUTDOWN_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)) {
                    throw new IllegalStateException("Gradle task process did not stop after editor shutdown.");
                }
            }
        } catch (InterruptedException e) {
            destroyTree(current, true);
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while stopping the Gradle task.", e);
        }
    }

    private void destroyTree(Process current, boolean forcibly) {
        List<ProcessHandle> descendants = current.toHandle().descendants().toList();
        for (int i = descendants.size() - 1; i >= 0; i--) {
            ProcessHandle child = descendants.get(i);
            if (child.isAlive()) {
                if (forcibly) {
                    child.destroyForcibly();
                } else {
                    child.destroy();
                }
            }
        }
        if (current.isAlive()) {
            if (forcibly) {
                current.destroyForcibly();
            } else {
                current.destroy();
            }
        }
    }
}
