package dev.ember2d.editor;

import com.badlogic.gdx.ApplicationListener;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Graphics;
import imgui.ImFont;
import imgui.ImFontConfig;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.ImGuiViewport;
import imgui.flag.ImGuiConfigFlags;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiDir;
import imgui.flag.ImGuiDockNodeFlags;
import imgui.gl3.ImGuiImplGl3;
import imgui.glfw.ImGuiImplGlfw;
import imgui.type.ImBoolean;
import imgui.type.ImInt;
import imgui.type.ImString;
import dev.ember2d.tools.newgame.NewGame;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

public final class EditorApplication implements ApplicationListener {

    private final ImGuiImplGlfw glfw = new ImGuiImplGlfw();
    private final ImGuiImplGl3 gl3 = new ImGuiImplGl3();
    private final WorkspaceStore workspaceStore = new WorkspaceStore(WorkspaceStore.defaultFile());
    private final ProjectInspector projectInspector = new ProjectInspector();
    private final GradleTaskRunner taskRunner = new GradleTaskRunner();
    private final ImString projectRootInput = new ImString(System.getProperty("user.dir", "."), 2048);
    private final ImString gameNameInput = new ImString("my-game", 64);
    private final ImString gamePackageInput = new ImString("com.example.mygame", 128);
    private final ImString gameTitleInput = new ImString("My Game", 64);
    private final ImInt templateIndex = new ImInt();
    private final ImBoolean workspaceOpen = new ImBoolean(true);
    private final ImBoolean sceneOpen = new ImBoolean(true);
    private final ImBoolean inspectorOpen = new ImBoolean(true);
    private final ImBoolean taskOutputOpen = new ImBoolean(true);
    private final ImBoolean problemsOpen = new ImBoolean(true);
    private final ImBoolean aboutOpen = new ImBoolean(false);
    private WorkspaceStore.WorkspaceState workspaceState = WorkspaceStore.WorkspaceState.empty();
    private ProjectInspector.Inspection projectInspection;
    private String workspaceProblem;
    private String projectOpenProblem;
    private List<String> gameCreationProblems = List.of();
    private long refreshedTaskVersion;
    private boolean contextCreated;
    private boolean glfwInitialized;
    private boolean gl3Initialized;
    private boolean dockLayoutInitialized;

    @Override
    public void create() {
        if (!(Gdx.graphics instanceof Lwjgl3Graphics graphics)) {
            throw new IllegalStateException("The Ember2D editor requires the LWJGL3 desktop backend");
        }
        ImGui.createContext();
        contextCreated = true;
        ImGuiIO io = ImGui.getIO();
        io.setIniFilename(null);
        io.addConfigFlags(ImGuiConfigFlags.DockingEnable);
        configureFont(io);
        glfw.init(graphics.getWindow().getWindowHandle(), true);
        glfwInitialized = true;
        gl3.init(null);
        gl3Initialized = true;
        loadWorkspace();
    }

    @Override
    public void render() {
        Gdx.gl.glClearColor(0.10f, 0.11f, 0.13f, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);

        gl3.newFrame();
        glfw.newFrame();
        ImGui.newFrame();
        refreshProjectAfterTask();
        drawMenuBar();
        drawDockspace();
        drawWorkspace();
        drawScene();
        drawInspector();
        drawTaskOutput();
        drawProblems();
        drawAbout();
        ImGui.render();
        gl3.renderDrawData(ImGui.getDrawData());
    }

    private void drawMenuBar() {
        if (!ImGui.beginMainMenuBar()) {
            return;
        }
        if (ImGui.beginMenu("File")) {
            if (ImGui.menuItem("Exit", "Alt+F4", false, true)) {
                Gdx.app.exit();
            }
            ImGui.endMenu();
        }
        if (ImGui.beginMenu("View")) {
            ImGui.menuItem("Workspace", "", workspaceOpen);
            ImGui.menuItem("Scene", "", sceneOpen);
            ImGui.menuItem("Inspector", "", inspectorOpen);
            ImGui.menuItem("Task Output", "", taskOutputOpen);
            ImGui.menuItem("Problems", "", problemsOpen);
            ImGui.endMenu();
        }
        if (ImGui.beginMenu("Help")) {
            ImGui.menuItem("About", "", aboutOpen);
            ImGui.endMenu();
        }
        ImGui.endMainMenuBar();
    }

    private void drawDockspace() {
        ImGuiViewport viewport = ImGui.getMainViewport();
        int dockspaceId = ImGui.dockSpaceOverViewport(0, viewport, ImGuiDockNodeFlags.None);
        if (dockLayoutInitialized) {
            return;
        }

        imgui.internal.ImGui.dockBuilderRemoveNodeChildNodes(dockspaceId);
        imgui.internal.ImGui.dockBuilderSetNodePos(dockspaceId, viewport.getWorkPosX(), viewport.getWorkPosY());
        imgui.internal.ImGui.dockBuilderSetNodeSize(dockspaceId, viewport.getWorkSizeX(), viewport.getWorkSizeY());

        ImInt workspaceNode = new ImInt();
        ImInt mainNode = new ImInt();
        imgui.internal.ImGui.dockBuilderSplitNode(
                dockspaceId, ImGuiDir.Left, 0.22f, workspaceNode, mainNode);

        ImInt inspectorNode = new ImInt();
        ImInt centerNode = new ImInt();
        imgui.internal.ImGui.dockBuilderSplitNode(
                mainNode.get(), ImGuiDir.Right, 0.24f, inspectorNode, centerNode);

        ImInt bottomNode = new ImInt();
        ImInt sceneNode = new ImInt();
        imgui.internal.ImGui.dockBuilderSplitNode(
                centerNode.get(), ImGuiDir.Down, 0.28f, bottomNode, sceneNode);

        ImInt problemsNode = new ImInt();
        ImInt taskOutputNode = new ImInt();
        imgui.internal.ImGui.dockBuilderSplitNode(
                bottomNode.get(), ImGuiDir.Right, 0.40f, problemsNode, taskOutputNode);

        imgui.internal.ImGui.dockBuilderDockWindow("Workspace", workspaceNode.get());
        imgui.internal.ImGui.dockBuilderDockWindow("Scene", sceneNode.get());
        imgui.internal.ImGui.dockBuilderDockWindow("Inspector", inspectorNode.get());
        imgui.internal.ImGui.dockBuilderDockWindow("Task Output", taskOutputNode.get());
        imgui.internal.ImGui.dockBuilderDockWindow("Problems", problemsNode.get());
        imgui.internal.ImGui.dockBuilderFinish(dockspaceId);
        dockLayoutInitialized = true;
    }

    private void drawWorkspace() {
        if (!workspaceOpen.get()) {
            return;
        }
        if (ImGui.begin("Workspace", workspaceOpen)) {
            ImGui.inputTextWithHint("##projectRoot", "Path to Ember2D repository", projectRootInput);
            if (!taskRunner.isRunning() && ImGui.button("Open Project")) {
                openProject(projectRootInput.get());
            }
            ImGui.separator();
            ImGui.text("Recent Projects");
            if (workspaceState.recentProjects().isEmpty()) {
                ImGui.textDisabled("No recent projects.");
            } else if (!taskRunner.isRunning()) {
                for (WorkspaceStore.RecentProject project : workspaceState.recentProjects()) {
                    if (ImGui.selectable(project.displayName() + "##" + project.root())) {
                        openProject(project.root().toString());
                    }
                    ImGui.sameLine();
                    if (ImGui.button("Remove##" + project.root())) {
                        removeRecentProject(project.root());
                    }
                }
            }
            if (projectInspection != null && projectInspection.supported()) {
                ImGui.separator();
                ImGui.text("Open Repository");
                ImGui.text(projectInspection.root().toString());
                ImGui.text("Games: " + projectInspection.games().size());
                for (ProjectInspector.GameProject game : projectInspection.games()) {
                    ImGui.text(game.name());
                    ImGui.sameLine();
                    if (!taskRunner.isRunning() && ImGui.button("Run##" + game.name())) {
                        runDesktopGame(game);
                    }
                }
                drawCreateGameForm();
            }
        }
        ImGui.end();
    }

    private void drawScene() {
        if (!sceneOpen.get()) {
            return;
        }
        if (ImGui.begin("Scene")) {
            if (projectInspection == null || !projectInspection.supported()) {
                ImGui.text("No project open.");
                ImGui.textDisabled("Open an Ember2D repository to browse its projects.");
            } else {
                ImGui.text("Scene and entity editing is not available yet.");
                ImGui.textDisabled("The repository is open; scene workflows are scheduled for a later task.");
            }
        }
        ImGui.end();
    }

    private void drawInspector() {
        if (!inspectorOpen.get()) {
            return;
        }
        if (ImGui.begin("Inspector")) {
            ImGui.text("No entity selected.");
            ImGui.textDisabled("Select an entity to inspect its components.");
        }
        ImGui.end();
    }

    private void drawTaskOutput() {
        if (!taskOutputOpen.get()) {
            return;
        }
        if (ImGui.begin("Task Output")) {
            ImGui.text(taskRunner.status());
            if (taskRunner.isRunning() && ImGui.button("Cancel Task")) {
                taskRunner.cancel();
            }
            if (ImGui.beginChild("##gradle-output")) {
                List<String> lines = taskRunner.outputLines();
                for (String line : lines) {
                    ImGui.text(line);
                }
            }
            ImGui.endChild();
        }
        ImGui.end();
    }

    private void drawProblems() {
        if (!problemsOpen.get()) {
            return;
        }
        if (ImGui.begin("Problems")) {
            if (workspaceProblem != null) {
                ImGui.text("Workspace state has an error.");
                ImGui.text(workspaceStore.file().toString());
                ImGui.textDisabled(workspaceProblem);
            }
            if (projectOpenProblem != null) {
                ImGui.text("Project open failed.");
                ImGui.textDisabled(projectOpenProblem);
            }
            for (String problem : gameCreationProblems) {
                ImGui.bulletText(problem);
            }
            if (projectInspection != null && !projectInspection.supported()) {
                for (String problem : projectInspection.problems()) {
                    ImGui.bulletText(problem);
                }
            } else if (projectInspection == null && workspaceProblem == null && projectOpenProblem == null) {
                ImGui.text("No project open.");
                ImGui.textDisabled("Project validation is unavailable.");
            } else if (projectInspection != null && projectInspection.supported() && projectOpenProblem == null) {
                ImGui.text("Project root validated.");
            }
        }
        ImGui.end();
    }

    private void drawCreateGameForm() {
        ImGui.separator();
        ImGui.text("Create Game");
        ImGui.inputTextWithHint("##gameName", "game-name", gameNameInput);
        ImGui.inputTextWithHint("##gamePackage", "com.example.mygame", gamePackageInput);
        ImGui.inputTextWithHint("##gameTitle", "Game title", gameTitleInput);
        ImGui.combo("Template", templateIndex, NewGame.TEMPLATES.toArray(new String[0]));
        if (!taskRunner.isRunning() && ImGui.button("Create Game")) {
            createGame();
        }
    }

    private void runDesktopGame(ProjectInspector.GameProject game) {
        projectOpenProblem = null;
        try {
            taskRunner.runDesktop(projectInspection, game);
        } catch (IOException | IllegalArgumentException | IllegalStateException e) {
            projectOpenProblem = e.getMessage();
        }
    }

    private void createGame() {
        gameCreationProblems = List.of();
        try {
            NewGame.Options options = NewGame.Options.of(gameNameInput.get(), gamePackageInput.get(),
                    gameTitleInput.get(), NewGame.TEMPLATES.get(templateIndex.get()));
            gameCreationProblems = options.problems();
            if (!gameCreationProblems.isEmpty()) {
                return;
            }
            taskRunner.createGame(projectInspection, options);
        } catch (IOException | IllegalArgumentException | IllegalStateException e) {
            gameCreationProblems = List.of(e.getMessage());
        }
    }

    private void refreshProjectAfterTask() {
        long taskVersion = taskRunner.taskVersion();
        Integer exitCode = taskRunner.exitCode();
        if (taskVersion == refreshedTaskVersion || exitCode == null) {
            return;
        }
        refreshedTaskVersion = taskVersion;
        if (exitCode != 0 || projectInspection == null || !projectInspection.supported()) {
            return;
        }
        try {
            projectInspection = projectInspector.inspect(projectInspection.root());
        } catch (IOException e) {
            projectOpenProblem = "Task completed, but project discovery failed: " + e.getMessage();
        }
    }

    private void loadWorkspace() {
        try {
            workspaceState = workspaceStore.load();
        } catch (IOException e) {
            workspaceState = WorkspaceStore.WorkspaceState.empty();
            workspaceProblem = e.getMessage();
        }
    }

    private void openProject(String rootText) {
        projectOpenProblem = null;
        projectInspection = null;
        if (rootText == null || rootText.isBlank()) {
            projectOpenProblem = "Enter a project root path.";
            return;
        }

        Path root;
        try {
            root = Path.of(rootText);
        } catch (InvalidPathException e) {
            projectOpenProblem = "Invalid project root path: " + e.getMessage();
            return;
        }

        try {
            projectInspection = projectInspector.inspect(root);
        } catch (IOException | SecurityException e) {
            projectOpenProblem = "Could not open " + root + ": " + e.getMessage();
            return;
        }
        if (!projectInspection.supported()) {
            return;
        }
        if (workspaceProblem != null) {
            projectOpenProblem = "Opened for this session only; recent projects were not saved because "
                    + workspaceStore.file() + " has an error.";
            return;
        }
        WorkspaceStore.WorkspaceState updated = workspaceState.addRecent(projectInspection.root());
        try {
            workspaceStore.save(updated);
            workspaceState = updated;
        } catch (IOException | SecurityException e) {
            workspaceProblem = "Could not save recent project state: " + e.getMessage();
            projectOpenProblem = "Opened for this session only; recent projects were not saved.";
        }
    }

    private void removeRecentProject(Path root) {
        projectOpenProblem = null;
        if (workspaceProblem != null) {
            projectOpenProblem = "Recent projects cannot be changed while " + workspaceStore.file() + " has an error.";
            return;
        }
        WorkspaceStore.WorkspaceState updated = workspaceState.removeRecent(root);
        try {
            workspaceStore.save(updated);
            workspaceState = updated;
        } catch (IOException | SecurityException e) {
            workspaceProblem = "Could not save recent project state: " + e.getMessage();
            projectOpenProblem = "The recent project was not removed.";
        }
    }

    private void drawAbout() {
        if (!aboutOpen.get()) {
            return;
        }
        ImGui.setNextWindowPos(450, 300, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(360, 140, ImGuiCond.FirstUseEver);
        if (ImGui.begin("About Ember2D Editor", aboutOpen)) {
            ImGui.text("Standalone Ember2D workbench");
            ImGui.textDisabled("Project management and authoring workflows are being added incrementally.");
        }
        ImGui.end();
    }

    private static void configureFont(ImGuiIO io) {
        Path fontPath = findSystemFont();
        ImFontConfig fontConfig = new ImFontConfig();
        try {
            fontConfig.setSizePixels(20f);
            fontConfig.setRasterizerDensity(framebufferDensity());
            fontConfig.setOversampleH(2);
            fontConfig.setOversampleV(2);
            fontConfig.setPixelSnapH(true);
            fontConfig.setRasterizerMultiply(1.15f);

            ImFont font = fontPath == null
                    ? io.getFonts().addFontDefault(fontConfig)
                    : io.getFonts().addFontFromFileTTF(fontPath.toString(), 20f, fontConfig);
            io.setFontDefault(font);
            if (fontPath == null) {
                Gdx.app.log("Editor", "No supported system UI font found; using the ImGui default font.");
            }
        } finally {
            fontConfig.destroy();
        }
    }

    private static float framebufferDensity() {
        int logicalWidth = Gdx.graphics.getWidth();
        int logicalHeight = Gdx.graphics.getHeight();
        if (logicalWidth == 0 || logicalHeight == 0) {
            return 1f;
        }
        float horizontalScale = Gdx.graphics.getBackBufferWidth() / (float) logicalWidth;
        float verticalScale = Gdx.graphics.getBackBufferHeight() / (float) logicalHeight;
        return Math.max(horizontalScale, verticalScale);
    }

    private static Path findSystemFont() {
        String operatingSystem = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        List<Path> candidates;
        if (operatingSystem.contains("win")) {
            String windowsDirectory = System.getenv("WINDIR");
            if (windowsDirectory == null) {
                windowsDirectory = System.getenv("SystemRoot");
            }
            if (windowsDirectory == null) {
                return null;
            }
            candidates = List.of(
                    Path.of(windowsDirectory, "Fonts", "segoeui.ttf"),
                    Path.of(windowsDirectory, "Fonts", "arial.ttf"));
        } else if (operatingSystem.contains("mac")) {
            candidates = List.of(
                    Path.of("/System/Library/Fonts/Supplemental/Arial.ttf"),
                    Path.of("/System/Library/Fonts/SFNS.ttf"));
        } else {
            candidates = List.of(
                    Path.of("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"),
                    Path.of("/usr/share/fonts/truetype/liberation2/LiberationSans-Regular.ttf"),
                    Path.of("/usr/share/fonts/truetype/noto/NotoSans-Regular.ttf"));
        }
        return candidates.stream().filter(Files::isRegularFile).findFirst().orElse(null);
    }

    @Override
    public void resize(int width, int height) {
    }

    @Override
    public void pause() {
    }

    @Override
    public void resume() {
    }

    @Override
    public void dispose() {
        try {
            taskRunner.close();
        } finally {
            if (gl3Initialized) {
                gl3.shutdown();
                gl3Initialized = false;
            }
            if (glfwInitialized) {
                glfw.shutdown();
                glfwInitialized = false;
            }
            if (contextCreated) {
                ImGui.destroyContext();
                contextCreated = false;
            }
        }
    }
}
