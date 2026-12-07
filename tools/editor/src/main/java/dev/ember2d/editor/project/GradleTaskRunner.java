package dev.ember2d.editor.project;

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

    private final Deque<String> output = new ArrayDeque<>();
    private Process process;
    private Integer exitCode;
    private String outputProblem;
    private long taskVersion;
    private boolean cancelRequested;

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
        requireSupportedProject(project);
        Objects.requireNonNull(game, "game");
        if (!project.games().contains(game)) {
            throw new IllegalArgumentException("The selected game is not a supported project in this repository.");
        }
        start(project.root(), List.of(":demos:" + game.name() + ":desktop:run"), environment);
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
        return List.of(":demos:" + game.name() + ":core:componentSchema");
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
        cancelRequested = false;
        taskVersion++;
        process = started;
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
                exitCode = result;
                append("Gradle task exited with code " + result + ".");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            synchronized (this) {
                outputProblem = "Waiting for the Gradle task was interrupted.";
                append(outputProblem);
            }
        }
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

    public synchronized boolean isRunning() {
        return process != null && process.isAlive();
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
