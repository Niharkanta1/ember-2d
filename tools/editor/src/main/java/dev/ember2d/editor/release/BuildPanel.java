package dev.ember2d.editor.release;

import dev.ember2d.editor.health.BuildChecks;
import dev.ember2d.editor.project.ProjectInspector;
import dev.ember2d.editor.ui.Fonts;
import dev.ember2d.editor.ui.Icons;
import dev.ember2d.editor.ui.Theme;
import dev.ember2d.core.Log;
import imgui.ImGui;
import imgui.flag.ImGuiSelectableFlags;
import imgui.flag.ImGuiTableColumnFlags;
import imgui.flag.ImGuiTableFlags;
import imgui.flag.ImGuiTreeNodeFlags;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * The Build panel (F-066, decision 1A): pick a target, see its pre-flight checks, build it with the game's Gradle task,
 * and keep the result. A game made with New Game keeps its files in {@code releases/<version>/<target>/} with
 * {@code release.json}; a built-in demo keeps nothing and its files are listed where the build left them. Checks,
 * copying and hashing run on one worker thread.
 */
public final class BuildPanel {

    /** What the panel needs from the editor. */
    public interface Host {
        /** The repository root, or null when no project is open. */
        Path repoRoot();

        /** The selected game, or null. */
        ProjectInspector.GameProject game();

        /** Project Health problems (F-055) for the open game. */
        int healthErrors();

        /** Open documents with unsaved changes. */
        int unsavedDocuments();

        boolean taskRunning();

        long taskVersion();

        Integer exitCode();

        /** The running or last task's output lines (the same as Task Output). */
        List<String> taskOutput();

        /** Cancels the running task. */
        void cancelTask();

        /** Starts the target's Gradle task; returns the runner's task version for it. */
        long startBuild(ReleaseTarget target) throws IOException;

        /** Shows a folder in the file manager; returns a problem or null. */
        String reveal(Path folder);
    }

    private static final Log LOG = Log.get("editor.build");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT)
            .withZone(ZoneId.systemDefault());

    /** One finished build's files, kept or in place. */
    record Result(ReleaseTarget target, List<Path> files, Map<Path, String> sha256, ReleaseRecord record,
            String problem) {
    }

    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ember-editor-build");
        t.setDaemon(true);
        return t;
    });
    private ReleaseTarget target = ReleaseTarget.TEST;
    private ProjectInspector.GameProject checkedGame;
    private ReleaseTarget checkedTarget;
    private long checkedTaskVersion = -1;
    private int checkedHealth = -1;
    private int checkedUnsaved = -1;
    private Future<List<ReleaseCheck>> checksFuture;
    private List<ReleaseCheck> checks = List.of();
    private long pendingTaskVersion = -1;
    /** The task version of the last build started here; its output is shown under the checks. */
    private long buildTaskVersion = -1;
    private int shownOutputLines;
    /** What the last build's cleanup removed (F-066 amendment); set on the worker. */
    private volatile BuildCleanup.Result cleanup;
    private ReleaseTarget pendingTarget;
    private Instant pendingSince;
    private Future<Result> resultFuture;
    private Result result;
    private String startProblem;
    private List<ReleaseRecord> releases = List.of();
    private ProjectInspector.GameProject listedGame;
    private ReleaseRecord selected;
    private Future<List<String>> verifyFuture;
    private List<String> verifyResult;
    private String checklistProblem;

    public ReleaseTarget target() {
        return target;
    }

    /** Selects a target (Tasks › Build, the screenshot run). */
    public void setTarget(ReleaseTarget t) {
        target = t;
    }

    /** Problems for the Problems panel: a build that left no files, a release that could not be kept. */
    public List<String> problems() {
        List<String> out = new ArrayList<>();
        if (result != null && result.problem() != null) {
            out.add("Build " + result.target().label() + ": " + result.problem());
        }
        if (startProblem != null) {
            out.add("Build: " + startProblem);
        }
        return out;
    }

    public void draw(Host host) {
        ProjectInspector.GameProject game = host.game();
        Path repo = host.repoRoot();
        if (game == null || repo == null) {
            ImGui.textDisabled("Open a game's ECS World to build it.");
            return;
        }
        if (!game.equals(listedGame)) {
            listedGame = game;
            releases = ReleaseStore.list(game.root());
            selected = null;
            verifyResult = null;
            result = null;
        }
        poll(host, game, repo);

        drawTargets(host);
        ImGui.separator();
        if (ImGui.beginTable("##build", 2, ImGuiTableFlags.Resizable | ImGuiTableFlags.BordersInnerV)) {
            ImGui.tableSetupColumn("Checks", ImGuiTableColumnFlags.WidthStretch, 1f);
            ImGui.tableSetupColumn("Releases", ImGuiTableColumnFlags.WidthStretch, 1.2f);
            ImGui.tableNextColumn();
            if (ImGui.beginChild("##buildChecks", 0f, 0f, false)) {
                drawChecks();
                drawResult(host, game);
                drawOutput(host);
            }
            ImGui.endChild();
            ImGui.tableNextColumn();
            if (ImGui.beginChild("##buildReleases", 0f, 0f, false)) {
                drawReleases(host, game);
            }
            ImGui.endChild();
            ImGui.endTable();
        }
    }

    private void drawTargets(Host host) {
        ImGui.text("Target");
        ImGui.sameLine();
        ImGui.setNextItemWidth(ImGui.getFontSize() * 14f);
        if (ImGui.beginCombo("##buildTarget", target.label())) {
            for (ReleaseTarget t : ReleaseTarget.values()) {
                if (ImGui.selectable(t.label(), t == target)) {
                    target = t;
                }
            }
            ImGui.endCombo();
        }
        ImGui.sameLine();
        boolean running = host.taskRunning();
        boolean ok = checksFuture == null && ReleaseChecks.canBuild(checks) && !checks.isEmpty();
        ImGui.beginDisabled(running || !ok || resultFuture != null);
        if (ImGui.button(Icons.label(Icons.PLAY, "Build"))) {
            start(host);
        }
        ImGui.endDisabled();
        if (ImGui.isItemHovered(imgui.flag.ImGuiHoveredFlags.AllowWhenDisabled)) {
            ImGui.setTooltip(running ? "A task is running; cancel it under Build output or in Task Output, or wait."
                    : !ok ? "A check failed; see the list below." : String.join(" ", target.gradleArguments(
                            host.game().gradlePath())));
        }
        ImGui.sameLine();
        if (ImGui.button(Icons.label(Icons.REFRESH, "Check again"))) {
            checkedTarget = null;
        }
        if (pendingTarget != null) {
            ImGui.sameLine();
            Theme.accent(Icons.SPINNER + " Building " + pendingTarget.label() + "...");
        } else if (resultFuture != null) {
            ImGui.sameLine();
            Theme.accent(Icons.SPINNER + " Recording...");
        }
        if (startProblem != null) {
            Theme.error(startProblem);
        }
    }

    private void start(Host host) {
        startProblem = null;
        result = null;
        cleanup = null;
        try {
            pendingSince = Instant.now();
            pendingTaskVersion = host.startBuild(target);
            buildTaskVersion = pendingTaskVersion;
            pendingTarget = target;
        } catch (IOException | RuntimeException e) {
            startProblem = "Could not start the build: " + e.getMessage();
            LOG.warn(startProblem);
            pendingTarget = null;
        }
    }

    /** Refreshes checks, notices the end of a build, and collects worker results. */
    private void poll(Host host, ProjectInspector.GameProject game, Path repo) {
        if (checksFuture != null && checksFuture.isDone()) {
            try {
                checks = checksFuture.get();
            } catch (Exception e) {
                checks = List.of(new ReleaseCheck("Checks", ReleaseCheck.Status.FAIL, "Could not run: " + e, null));
            }
            checksFuture = null;
        }
        int health = host.healthErrors();
        int unsaved = host.unsavedDocuments();
        if (checksFuture == null && (target != checkedTarget || !game.equals(checkedGame)
                || host.taskVersion() != checkedTaskVersion || health != checkedHealth || unsaved != checkedUnsaved)
                && !host.taskRunning()) {
            checkedTarget = target;
            checkedGame = game;
            checkedTaskVersion = host.taskVersion();
            checkedHealth = health;
            checkedUnsaved = unsaved;
            ReleaseTarget t = target;
            Map<String, String> env = System.getenv();
            checksFuture = worker.submit(() -> ReleaseChecks.run(new ReleaseChecks.Inputs(repo, game.root(), t,
                    BuildChecks.check(repo, env), health, unsaved, GitState.read(repo),
                    t.android() && t.release() ? SigningPresence.read(SigningPresence.gradleUserHome(env), repo,
                            game.root().resolve("android"), env) : null)));
        }
        if (pendingTarget != null && host.taskVersion() == pendingTaskVersion && !host.taskRunning()) {
            ReleaseTarget t = pendingTarget;
            Instant since = pendingSince;
            Integer exit = host.exitCode();
            pendingTarget = null;
            Path root = game.root();
            if (exit == null || exit != 0) {
                result = new Result(t, List.of(), Map.of(), null, "the build failed or was cancelled (exit code "
                        + exit + "); nothing was kept. See Build output.");
                worker.submit(() -> clean(root, t, false));
            } else if (t.producesFiles()) {
                boolean demo = game.builtInDemo();
                resultFuture = worker.submit(() -> {
                    Result r = collect(root, repo, t, since, demo);
                    clean(root, t, r.record() != null);   // files copied into releases/ need no build/ copy
                    return r;
                });
            } else {
                result = new Result(t, List.of(), Map.of(), null, null);
            }
        }
        if (resultFuture != null && resultFuture.isDone()) {
            try {
                result = resultFuture.get();
            } catch (Exception e) {
                result = new Result(pendingTarget, List.of(), Map.of(), null, "could not keep the files: " + e);
            }
            resultFuture = null;
            releases = ReleaseStore.list(game.root());
            if (result.record() != null) {
                selected = result.record();
                verifyResult = null;
            }
        }
        if (verifyFuture != null && verifyFuture.isDone()) {
            try {
                verifyResult = verifyFuture.get();
            } catch (Exception e) {
                verifyResult = List.of("Could not verify: " + e);
            }
            verifyFuture = null;
        }
    }

    /** On the worker: find the new files; keep them (New Game games) or hash them in place (built-in demos). */
    /** On the worker: removes what the build left in build/ besides its result. */
    private void clean(Path gameRoot, ReleaseTarget t, boolean outputsKept) {
        BuildCleanup.Result c = BuildCleanup.afterBuild(gameRoot, t, outputsKept);
        if (!c.removed().isEmpty() || !c.problems().isEmpty()) {
            LOG.info("Build " + t.label() + ": " + c.summary());
        }
        cleanup = c;
    }

    static Result collect(Path gameRoot, Path repo, ReleaseTarget t, Instant since, boolean builtInDemo) {
        try {
            List<Path> files = t.findOutputs(gameRoot, since);
            if (files.isEmpty()) {
                // Gradle found the result up to date and did not write it again: the files there are this build's
                files = t.findOutputs(gameRoot, null);
            }
            if (files.isEmpty()) {
                return new Result(t, List.of(), Map.of(), null, "the task succeeded but no result file was found under "
                        + gameRoot.relativize(gameRoot.resolve(t.module())) + "/build.");
            }
            if (builtInDemo) {
                Map<Path, String> sums = new LinkedHashMap<>();
                for (Path f : files) {
                    sums.put(f, ReleaseStore.sha256(f));
                }
                return new Result(t, files, sums, null, null);
            }
            String version = ReleaseChecks.version(repo);
            ReleaseRecord r = ReleaseStore.record(gameRoot, t, files, version == null ? "unknown" : version,
                    GitState.read(repo), Instant.now());
            return new Result(t, files, Map.of(), r, null);
        } catch (IOException | RuntimeException e) {
            return new Result(t, List.of(), Map.of(), null, "could not keep the files (the build's own files are "
                    + "still in build/): " + e.getMessage());
        }
    }

    private void drawChecks() {
        ImGui.text("Before building " + target.label());
        if (checksFuture != null) {
            ImGui.textDisabled(Icons.SPINNER + " Checking...");
        }
        ImGui.pushTextWrapPos(0f);
        for (ReleaseCheck c : checks) {
            String line = c.name() + ": " + c.message();
            switch (c.status()) {
                case PASS -> Theme.success(Icons.OK + " " + line);
                case WARN -> Theme.warning(Icons.WARNING + " " + line);
                case FAIL -> Theme.error(Icons.ERROR + " " + line);
                default -> {
                }
            }
            if (c.fixHint() != null && ImGui.isItemHovered()) {
                ImGui.setTooltip(c.fixHint());
            }
            if (c.fixHint() != null && c.status() != ReleaseCheck.Status.PASS) {
                ImGui.indent();
                ImGui.textDisabled(c.fixHint());
                ImGui.unindent();
            }
        }
        ImGui.popTextWrapPos();
    }

    /** The output of the build started here (Task Output is a tab behind this panel in the default layout). */
    private void drawOutput(Host host) {
        if (buildTaskVersion < 0 || host.taskVersion() != buildTaskVersion) {
            return;
        }
        ImGui.separator();
        boolean running = host.taskRunning();
        if (!ImGui.collapsingHeader("Build output###buildOutput", ImGuiTreeNodeFlags.DefaultOpen)) {
            return;
        }
        if (running) {
            if (ImGui.button(Icons.label(Icons.STOP, "Cancel build"))) {
                host.cancelTask();
            }
        } else {
            Integer exit = host.exitCode();
            ImGui.textDisabled(exit == null ? "Ended" : "Gradle exited with code " + exit);
        }
        List<String> lines = host.taskOutput();
        float height = Math.max(ImGui.getTextLineHeightWithSpacing() * 8f, ImGui.getContentRegionAvailY());
        if (ImGui.beginChild("##buildOutputLines", 0f, height, true)) {
            boolean atEnd = ImGui.getScrollY() >= ImGui.getScrollMaxY() - ImGui.getTextLineHeightWithSpacing();
            Fonts.mono(() -> {
                for (String line : lines) {
                    ImGui.textUnformatted(line);
                }
            });
            if (lines.size() != shownOutputLines) {   // new lines: follow them unless scrolled up to read
                shownOutputLines = lines.size();
                if (atEnd) {
                    ImGui.setScrollHereY(1f);
                }
            }
        }
        ImGui.endChild();
    }

    private void drawResult(Host host, ProjectInspector.GameProject game) {
        if (result == null) {
            return;
        }
        ImGui.separator();
        BuildCleanup.Result c = cleanup;
        if (c != null && (!c.removed().isEmpty() || !c.problems().isEmpty())) {
            ImGui.textDisabled(c.summary());
        }
        if (result.problem() != null) {
            Theme.error(result.target().label() + ": " + result.problem());
            return;
        }
        if (result.target() == ReleaseTarget.TEST) {
            Theme.success(Icons.OK + " Tests passed.");
            return;
        }
        if (result.record() != null) {
            Theme.success(Icons.OK + " Kept in " + game.root().relativize(result.record().folder()).toString()
                    .replace('\\', '/'));
            return;
        }
        Theme.success(Icons.OK + " Built (built-in demo: nothing is kept; the files stay in build/):");
        for (Path f : result.files()) {
            String sha = result.sha256().get(f);
            ImGui.bulletText(game.root().relativize(f).toString().replace('\\', '/') + "  " + size(f)
                    + "  sha256 " + (sha == null ? "?" : sha.substring(0, 16) + "..."));
            if (sha != null && ImGui.isItemHovered()) {
                ImGui.setTooltip(sha);
            }
        }
        if (!result.files().isEmpty() && ImGui.button(Icons.label(Icons.FOLDER_OPEN, "Reveal##inPlace"))) {
            String problem = host.reveal(result.files().get(0).getParent());
            if (problem != null) {
                startProblem = problem;
            }
        }
    }

    private void drawReleases(Host host, ProjectInspector.GameProject game) {
        ImGui.text("Releases");
        if (game.builtInDemo()) {
            ImGui.textDisabled("Built-in demos keep no releases; builds stay in each module's build/ folder.");
            return;
        }
        ImGui.sameLine();
        ImGui.textDisabled(ReleaseStore.FOLDER + "/<version>/<target>/ (git-ignored)");
        if (releases.isEmpty()) {
            ImGui.textDisabled("None yet. A desktop package or an Android build is kept here when it succeeds.");
            return;
        }
        int flags = ImGuiTableFlags.RowBg | ImGuiTableFlags.SizingFixedFit | ImGuiTableFlags.ScrollY;
        float height = Math.min(releases.size() + 1, 8) * ImGui.getTextLineHeightWithSpacing() + 6f;
        if (ImGui.beginTable("##releases", 5, flags, 0f, height)) {
            ImGui.tableSetupScrollFreeze(0, 1);
            ImGui.tableSetupColumn("Version");
            ImGui.tableSetupColumn("Target", ImGuiTableColumnFlags.WidthStretch);
            ImGui.tableSetupColumn("Time");
            ImGui.tableSetupColumn("Commit");
            ImGui.tableSetupColumn("Checked");
            ImGui.tableHeadersRow();
            for (int i = 0; i < releases.size(); i++) {
                ReleaseRecord r = releases.get(i);
                ImGui.tableNextRow();
                ImGui.tableNextColumn();
                if (ImGui.selectable(r.version() + "##release" + i, r.equals(selected),
                        ImGuiSelectableFlags.SpanAllColumns)) {
                    selected = r;
                    verifyResult = null;
                    checklistProblem = null;
                }
                ImGui.tableNextColumn();
                ImGui.text(r.problem() != null ? r.folder().getFileName() + " (unreadable)" : r.target());
                ImGui.tableNextColumn();
                ImGui.textDisabled(r.time().equals(Instant.EPOCH) ? "-" : TIME.format(r.time()));
                ImGui.tableNextColumn();
                ImGui.textDisabled(r.commit() == null ? "unknown" : r.commit() + (r.dirty() ? "*" : ""));
                ImGui.tableNextColumn();
                ImGui.textDisabled(r.checklistSummary());
            }
            ImGui.endTable();
        }
        if (selected != null) {
            drawRelease(host, game, selected);
        }
    }

    private void drawRelease(Host host, ProjectInspector.GameProject game, ReleaseRecord r) {
        ImGui.separator();
        ImGui.text(game.root().relativize(r.folder()).toString().replace('\\', '/'));
        if (r.problem() != null) {
            Theme.error(ReleaseStore.RECORD + " cannot be read: " + r.problem());
            return;
        }
        ImGui.textDisabled("version " + r.version() + (r.versionCode() == null ? "" : " (code " + r.versionCode() + ")")
                + ", commit " + (r.commit() == null ? "unknown" : r.commit() + (r.dirty() ? " with uncommitted changes"
                : "")));
        for (Map.Entry<String, String> e : r.sha256().entrySet()) {
            ImGui.bulletText(e.getKey() + "  " + size(r.folder().resolve(e.getKey())) + "  "
                    + e.getValue().substring(0, Math.min(e.getValue().length(), 23)) + "...");
            if (ImGui.isItemHovered()) {
                ImGui.setTooltip(e.getValue());
            }
        }
        if (ImGui.button(Icons.label(Icons.FOLDER_OPEN, "Reveal"))) {
            String problem = host.reveal(r.folder());
            if (problem != null) {
                checklistProblem = problem;
            }
        }
        ImGui.sameLine();
        ImGui.beginDisabled(verifyFuture != null);
        if (ImGui.button(Icons.label(Icons.OK, "Verify checksums"))) {
            verifyFuture = worker.submit(() -> ReleaseStore.verify(r));
        }
        ImGui.endDisabled();
        if (verifyResult != null) {
            if (verifyResult.isEmpty()) {
                Theme.success("All " + r.sha256().size() + " files match.");
            } else {
                for (String v : verifyResult) {
                    Theme.error(v);
                }
            }
        }
        if (!r.checklist().isEmpty() && ImGui.collapsingHeader("Checklist (" + r.checklistSummary() + ")",
                ImGuiTreeNodeFlags.DefaultOpen)) {
            for (Map.Entry<String, Boolean> e : r.checklist().entrySet()) {
                if (ImGui.checkbox(e.getKey() + "##check", e.getValue())) {
                    Map<String, Boolean> next = new LinkedHashMap<>(r.checklist());
                    next.put(e.getKey(), !e.getValue());
                    try {
                        ReleaseRecord saved = ReleaseStore.saveChecklist(r, next);
                        releases = ReleaseStore.list(game.root());
                        selected = saved;
                        checklistProblem = null;
                    } catch (IOException | RuntimeException ex) {
                        checklistProblem = "The checklist was not saved: " + ex.getMessage();
                    }
                    break;   // the record changed: draw the new one next frame
                }
            }
        }
        if (checklistProblem != null) {
            Theme.error(checklistProblem);
        }
    }

    private static String size(Path f) {
        try {
            long b = Files.size(f);
            return b < 1024 * 1024 ? String.format(Locale.ROOT, "%.0f KB", b / 1024.0)
                    : String.format(Locale.ROOT, "%.1f MB", b / (1024.0 * 1024.0));
        } catch (IOException e) {
            return "missing";
        }
    }

    public void dispose() {
        worker.shutdownNow();
    }
}
