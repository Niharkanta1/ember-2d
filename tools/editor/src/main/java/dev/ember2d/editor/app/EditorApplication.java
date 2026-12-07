package dev.ember2d.editor.app;

import com.badlogic.gdx.ApplicationListener;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Graphics;
import com.badlogic.gdx.graphics.GL20;
import dev.ember2d.editor.animation.AnimationAssets;
import dev.ember2d.editor.animation.AnimationFiles;
import dev.ember2d.editor.animation.AnimationPanel;
import dev.ember2d.editor.animation.MakeClipsDialog;
import dev.ember2d.editor.animation.NewAnimationDialog;
import dev.ember2d.editor.autotile.AutotileFiles;
import dev.ember2d.editor.autotile.AutotilePanel;
import dev.ember2d.editor.autotile.NewAutotileTableDialog;
import dev.ember2d.editor.map.MapEditorPanel;
import dev.ember2d.editor.map.MapFiles;
import dev.ember2d.editor.map.NewMapDialog;
import dev.ember2d.editor.map.NewTilesetDialog;
import dev.ember2d.editor.play.GameLink;
import dev.ember2d.editor.play.LinkMessage;
import dev.ember2d.editor.play.LinkProtocol;
import dev.ember2d.editor.play.LiveSession;
import dev.ember2d.editor.play.PlayFlow;
import dev.ember2d.editor.project.GameManifest;
import dev.ember2d.editor.project.GeneratedGameProjectManager;
import dev.ember2d.editor.project.GradleTaskRunner;
import dev.ember2d.editor.project.PreviewResolution;
import dev.ember2d.editor.project.ProjectInspector;
import dev.ember2d.editor.project.WorkspaceStore;
import dev.ember2d.editor.scene.ComponentSchemaDocument;
import dev.ember2d.editor.scene.EcsSceneDocument;
import dev.ember2d.editor.scene.EcsSceneDocumentStore;
import dev.ember2d.editor.scene.EntityFilter;
import dev.ember2d.editor.scene.SceneHistory;
import dev.ember2d.editor.scene.SceneSettingsDocument;
import dev.ember2d.editor.scene.TypedFieldEditor;
import dev.ember2d.editor.scene.TypedFieldsPanel;
import dev.ember2d.editor.sceneview.MapLayers;
import dev.ember2d.editor.sceneview.SceneViewPanel;
import dev.ember2d.tools.newgame.NewGame;
import imgui.ImFont;
import imgui.ImFontConfig;
import imgui.ImGui;
import imgui.ImGuiIO;
import imgui.ImGuiStyle;
import imgui.ImGuiViewport;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiConfigFlags;
import imgui.flag.ImGuiDir;
import imgui.flag.ImGuiDockNodeFlags;
import imgui.flag.ImGuiFocusedFlags;
import imgui.flag.ImGuiKey;
import imgui.flag.ImGuiStyleVar;
import imgui.flag.ImGuiTableColumnFlags;
import imgui.flag.ImGuiTableFlags;
import imgui.flag.ImGuiTreeNodeFlags;
import imgui.flag.ImGuiWindowFlags;
import imgui.gl3.ImGuiImplGl3;
import imgui.glfw.ImGuiImplGlfw;
import imgui.type.ImBoolean;
import imgui.type.ImFloat;
import imgui.type.ImInt;
import imgui.type.ImString;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class EditorApplication implements ApplicationListener {

    private static final String DEMO_NOT_SAVED = "Built-in demo: try anything here; changes are never saved.";
    private static final String BASE_TITLE = "Ember2D Editor";
    private static final String WORKSPACE_WINDOW = "Workspace";
    private static final String WORLD_WINDOW = "World";
    private static final String SCENE_VIEW_WINDOW = "Scene View";
    private static final String PROBLEMS_WINDOW_ID = "###Problems";
    private static final int HOST_WINDOW_FLAGS = ImGuiWindowFlags.NoDecoration | ImGuiWindowFlags.NoDocking
            | ImGuiWindowFlags.NoMove | ImGuiWindowFlags.NoSavedSettings
            | ImGuiWindowFlags.NoBringToFrontOnFocus | ImGuiWindowFlags.NoNavFocus;
    private static final int STATUS_BAR_FLAGS = ImGuiWindowFlags.NoDecoration | ImGuiWindowFlags.NoDocking
            | ImGuiWindowFlags.NoMove | ImGuiWindowFlags.NoSavedSettings | ImGuiWindowFlags.NoScrollbar
            | ImGuiWindowFlags.NoNavFocus;
    private static final float ACCENT_R = 0xF0 / 255f;
    private static final float ACCENT_G = 0x7A / 255f;
    private static final float ACCENT_B = 0x3A / 255f;
    private static final float WARNING_R = 0xF2 / 255f;
    private static final float WARNING_G = 0xC1 / 255f;
    private static final float WARNING_B = 0x4E / 255f;
    private static final float OK_R = 0x8F / 255f;
    private static final float OK_G = 0xE0 / 255f;
    private static final float OK_B = 0xAE / 255f;
    /** F-051: live Inspector refresh rate (the link allows at most 10 Hz) and the Live list refresh period. */
    private static final int LIVE_SNAPSHOT_HZ = 10;
    private static final long LIVE_ENTITIES_PERIOD_NANOS = 1_000_000_000L;

    private final ImGuiImplGlfw glfw = new ImGuiImplGlfw();
    private final ImGuiImplGl3 gl3 = new ImGuiImplGl3();
    private final WorkspaceStore workspaceStore = new WorkspaceStore(WorkspaceStore.defaultFile());
    private final ProjectInspector projectInspector = new ProjectInspector();
    private final GradleTaskRunner taskRunner = new GradleTaskRunner();
    private final GeneratedGameProjectManager generatedGameProjectManager = new GeneratedGameProjectManager();
    private final EcsSceneDocumentStore ecsSceneStore = new EcsSceneDocumentStore();
    private final ImString projectRootInput = new ImString(System.getProperty("user.dir", "."), 2048);
    private final ImString gameNameInput = new ImString("my-game", 64);
    private final ImString gamePackageInput = new ImString("com.example.mygame", 128);
    private final ImString gameTitleInput = new ImString("My Game", 64);
    private final ImString entityNameInput = new ImString(128);
    private final ImString entityTagsInput = new ImString(512);
    private final ImString componentTypeInput = new ImString(128);
    private final ImString entityPrefabInput = new ImString(256);
    private final float[] entityPosition = new float[2];
    private final ImString componentJsonInput = new ImString(8192);
    private final ImInt templateIndex = new ImInt();
    private final ImString entityFilterInput = new ImString(256);
    private final ExitGuard exitGuard = new ExitGuard();
    private final ImBoolean workspaceOpen = new ImBoolean(true);
    private final ImBoolean worldOpen = new ImBoolean(true);
    private final ImBoolean sceneOpen = new ImBoolean(true);
    private final ImBoolean sceneViewOpen = new ImBoolean(true);
    private final SceneViewPanel sceneView = new SceneViewPanel();
    private final SceneViewPanel.Host sceneViewHost = new SceneViewPanel.Host() {
        @Override
        public void select(String entityId) {
            leaveLive();
            if (entityId == null) {
                selectedEntityId = null;
                selectedComponentType = null;
                componentJsonInput.set("");
                history.select(SceneHistory.Selection.NONE);
            } else if (!entityId.equals(selectedEntityId)) {
                selectEntity(entityId);
            }
        }

        @Override
        public void move(String entityId, float x, float y) {
            EcsSceneDocument.EntityDocument entity = sceneDocument.entity(entityId);
            if (entity == null) {
                return;
            }
            if (!entityId.equals(selectedEntityId)) {
                selectEntity(entityId);
            }
            entityPosition[0] = x;
            entityPosition[1] = y;
            try {
                applyEdit(sceneDocument.updatePlacement(entityId, entity.prefab(), x, y), "Move Entity",
                        "position:" + entityId);
            } catch (IllegalArgumentException e) {
                sceneProblem = e.getMessage();
            }
        }

        @Override
        public void resolutionChanged(PreviewResolution resolution) {
            if (selectedEcsGame == null || workspaceProblem != null) {
                return;   // kept for this session; the workspace file has an error
            }
            WorkspaceStore.WorkspaceState updated = workspaceState.withPreviewResolution(selectedEcsGame.root(),
                    resolution);
            try {
                workspaceStore.save(updated);
                workspaceState = updated;
            } catch (IOException | SecurityException e) {
                workspaceProblem = "Could not save the Scene View resolution: " + e.getMessage();
            }
        }
    };
    // ---- F-056: Map tabs ----
    private record OpenMap(MapEditorPanel panel, ProjectInspector.GameProject game, MapEditorPanel.Host host) {
    }

    private final List<OpenMap> openMaps = new ArrayList<>();
    private final NewMapDialog newMapDialog = new NewMapDialog();
    private final NewTilesetDialog newTilesetDialog = new NewTilesetDialog();
    private OpenMap activeMap;
    private OpenMap pendingCloseMap;
    // ---- F-057: Autotile tabs ----
    private record OpenTable(AutotilePanel panel, ProjectInspector.GameProject game, AutotilePanel.Host host) {
    }

    private final List<OpenTable> openTables = new ArrayList<>();
    private final NewAutotileTableDialog newTableDialog = new NewAutotileTableDialog();
    private OpenTable activeTable;
    private OpenTable pendingCloseTable;
    private ProjectInspector.GameProject newTableGame;
    // ---- F-058: Animation tabs ----
    private record OpenAnimation(AnimationPanel panel, ProjectInspector.GameProject game, AnimationPanel.Host host) {
    }

    private final List<OpenAnimation> openAnimations = new ArrayList<>();
    private final java.util.Map<Path, AnimationAssets> animationAssets = new java.util.HashMap<>();
    private final NewAnimationDialog newAnimationDialog = new NewAnimationDialog();
    private final MakeClipsDialog makeClipsDialog = new MakeClipsDialog();
    private OpenAnimation activeAnimation;
    private OpenAnimation pendingCloseAnimation;
    private ProjectInspector.GameProject newAnimationGame;
    private ProjectInspector.GameProject makeClipsGame;
    private Path makeClipsOutput;
    private long makeClipsTaskVersion = -1;
    private String animationProblem;
    private ProjectInspector.GameProject newMapGame;
    private boolean tilesetForNewMap;
    private int sceneDockId;
    private String mapProblem;
    private final ImBoolean inspectorOpen = new ImBoolean(true);
    private final ImBoolean taskOutputOpen = new ImBoolean(true);
    private final ImBoolean problemsOpen = new ImBoolean(true);
    private final ImBoolean aboutOpen = new ImBoolean(false);
    private WorkspaceStore.WorkspaceState workspaceState = WorkspaceStore.WorkspaceState.empty();
    private ProjectInspector.Inspection projectInspection;
    private ProjectInspector.GameProject selectedEcsGame;
    private Path activeSceneFile;
    private EcsSceneDocument sceneDocument = EcsSceneDocument.empty();
    private SceneHistory history = new SceneHistory(sceneDocument, SceneHistory.Selection.NONE);
    private ProjectInspector.GameProject gamePendingDelete;
    private String selectedEntityId;
    private String selectedComponentType;
    private String sceneProblem;
    private ComponentSchemaDocument componentSchema;
    private String componentSchemaProblem;
    private boolean componentSchemaStale;
    private long componentSchemaTaskVersion = -1;
    private final Set<String> rawJsonComponents = new HashSet<>();
    private List<String> fieldProblems = List.of();
    private EcsSceneDocument fieldProblemsDocument;
    private ComponentSchemaDocument fieldProblemsSchema;
    private String projectManagementProblem;
    private ConfirmationAction pendingConfirmation = ConfirmationAction.NONE;
    private boolean sceneDirty;
    private boolean sceneFileExists;
    private boolean confirmationPopupOpened;
    private String workspaceProblem;
    private String projectOpenProblem;
    private List<String> gameCreationProblems = List.of();
    private long refreshedTaskVersion;
    private long manifestTaskVersion = -1;
    private ProjectInspector.GameProject playGame;
    // ---- F-051: the link to the game started by Play ----
    private final LiveSession live = new LiveSession();
    private final ImString liveFilterInput = new ImString(256);
    private final float[] liveTimeScale = {1f};
    private GameLink gameLink;
    private boolean liveTab;
    private boolean inspectLive;
    private boolean timeScaleEditing;
    private long nextEntitiesRequest;
    private String liveApplyMessage;
    private final PlayFlow playFlow = new PlayFlow(new PlayFlow.Host() {
        @Override
        public String save() {
            saveEcsWorld();
            if (sceneDirty) {
                return sceneProblem == null ? "the scene was not saved" : sceneProblem;
            }
            return manifestProblem == null ? null : "the asset manifest was not updated: " + manifestProblem;
        }

        @Override
        public boolean taskRunning() {
            return taskRunner.isRunning();
        }

        @Override
        public long taskVersion() {
            return taskRunner.taskVersion();
        }

        @Override
        public Integer exitCode() {
            return taskRunner.exitCode();
        }

        @Override
        public void startGame() throws IOException {
            closeLink();
            String linkProblem = null;
            try {
                gameLink = GameLink.listen();
            } catch (IOException | SecurityException e) {
                linkProblem = "Link not available: " + e.getMessage();
            }
            if (gameLink == null) {
                taskRunner.runDesktop(projectInspection, playGame);
                taskRunner.note(linkProblem);
                return;
            }
            try {
                taskRunner.runDesktop(projectInspection, playGame,
                        Map.of(LinkProtocol.ENVIRONMENT, gameLink.environmentValue()));
            } catch (IOException | RuntimeException e) {
                closeLink();
                throw e;
            }
        }

        @Override
        public void cancelTask() {
            taskRunner.cancel();
        }
    });
    private GameManifest sceneManifest;
    private String sceneManifestProblem;
    private String mapLayersFor;
    private List<MapLayers.Layer> mapLayers = List.of();
    private String mapLayersProblem;
    private String manifestProblem;
    private boolean contextCreated;
    private boolean glfwInitialized;
    private boolean gl3Initialized;
    private boolean dockLayoutInitialized;
    private boolean resetLayoutRequested;
    private boolean focusWorldRequested;
    private boolean worldFocused;
    private ProblemSummary problems = ProblemSummary.collect(List.of());
    private String windowTitle = BASE_TITLE;

    private enum ConfirmationAction {
        NONE,
        DISCARD_SCENE,
        DELETE_SCENE,
        DELETE_PROJECT,
        CLOSE_MAP,
        CLOSE_TABLE,
        CLOSE_ANIMATION,
        EXIT
    }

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
        applyTheme(ImGui.getStyle());
        glfw.init(graphics.getWindow().getWindowHandle(), true);
        glfwInitialized = true;
        gl3.init(null);
        gl3Initialized = true;
        loadWorkspace();
    }

    @Override
    public void render() {
        Gdx.gl.glClearColor(0.06f, 0.06f, 0.07f, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);

        gl3.newFrame();
        glfw.newFrame();
        ImGui.newFrame();
        refreshProjectAfterTask();
        playFlow.update();
        updateLink();
        if (!ImGui.isAnyItemActive()) {
            history.closeStep();   // typing into a field is one undo step until it loses focus (F-048)
        }
        problems = collectProblems();
        handleShortcuts();
        drawMenuBar();
        drawDockspace();
        drawWorkspace();
        drawWorld();
        drawScene();
        drawSceneView();
        drawMaps();
        drawTables();
        drawAnimations();
        drawInspector();
        drawTaskOutput();
        drawProblems();
        drawStatusBar();
        drawAbout();
        drawMapDialogs();
        drawAnimationDialogs();
        if (focusWorldRequested) {
            ImGui.setWindowFocus(WORLD_WINDOW);
            focusWorldRequested = false;
        }
        if (exitGuard.isConfirming() && pendingConfirmation == ConfirmationAction.NONE) {
            openConfirmation(ConfirmationAction.EXIT);
        }
        drawActionConfirmation();
        updateWindowTitle();
        ImGui.render();
        gl3.renderDrawData(ImGui.getDrawData());
    }

    /**
     * Called by the window listener when the user closes the window (close button or Alt+F4).
     * Returns {@code true} when the window may close; otherwise the save/discard/cancel prompt opens
     * on the next frame (F-044).
     */
    public boolean closeRequested() {
        return exitGuard.requestExit(sceneDirty || mapsDirty() || tablesDirty() || animationsDirty()) == ExitGuard.Decision.ALLOW;
    }

    private void requestApplicationExit() {
        if (closeRequested()) {
            Gdx.app.exit();
        }
    }

    private void handleShortcuts() {
        if (pendingConfirmation != ConfirmationAction.NONE) {
            return;
        }
        if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.S)) {
            if (activeAnimation != null) {
                activeAnimation.panel().requestSave();
            } else if (activeTable != null) {
                activeTable.panel().requestSave();
            } else if (activeMap != null) {
                activeMap.panel().requestSave(activeMap.host());
            } else if (selectedEcsGame != null && sceneDirty) {
                saveEcsWorld();
            }
        }
        if (activeAnimation != null) {
            if (!ImGui.getIO().getWantTextInput()) {
                if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.Z)) {
                    activeAnimation.panel().undo();
                }
                if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.Y)
                        || ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.ImGuiMod_Shift | ImGuiKey.Z)) {
                    activeAnimation.panel().redo();
                }
            }
        } else if (activeTable != null) {
            if (!ImGui.getIO().getWantTextInput()) {
                if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.Z)) {
                    activeTable.panel().undo();
                }
                if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.Y)
                        || ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.ImGuiMod_Shift | ImGuiKey.Z)) {
                    activeTable.panel().redo();
                }
            }
        } else if (activeMap != null) {
            if (!ImGui.getIO().getWantTextInput()) {
                if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.Z)) {
                    activeMap.panel().undo();
                }
                if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.Y)
                        || ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.ImGuiMod_Shift | ImGuiKey.Z)) {
                    activeMap.panel().redo();
                }
            }
        } else if (selectedEcsGame != null && !ImGui.getIO().getWantTextInput()) {
            if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.Z)) {
                undo();
            }
            if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.Y)
                    || ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.ImGuiMod_Shift | ImGuiKey.Z)) {
                redo();
            }
        }
        if (ImGui.isKeyChordPressed(ImGuiKey.F5)) {
            play();
        }
        if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Shift | ImGuiKey.F5)) {
            playFlow.stop();
        }
        if (linkConnected() && ImGui.isKeyChordPressed(ImGuiKey.F6)) {
            togglePause();
        }
        if (linkConnected() && live.paused() && ImGui.isKeyChordPressed(ImGuiKey.F7)) {
            gameLink.step();
        }
        if (worldFocused && selectedEntityId != null && !ImGui.getIO().getWantTextInput()
                && ImGui.isKeyPressed(ImGuiKey.Delete, false)) {
            removeSelectedEntity();
        }
    }

    private void drawMenuBar() {
        if (!ImGui.beginMainMenuBar()) {
            return;
        }
        boolean sceneOpenForEditing = selectedEcsGame != null;
        if (ImGui.beginMenu("File")) {
            if (ImGui.menuItem("Open Repository...", "", false, !taskRunner.isRunning())) {
                workspaceOpen.set(true);
                ImGui.setWindowFocus(WORKSPACE_WINDOW);
            }
            ImGui.separator();
            if (ImGui.menuItem("Save Scene", "Ctrl+S", false, sceneOpenForEditing && sceneDirty)) {
                saveEcsWorld();
            }
            if (ImGui.menuItem("Close Scene", "", false, selectedEcsGame != null)) {
                requestCloseScene();
            }
            ImGui.separator();
            if (ImGui.beginMenu("Open Map", selectedEcsGame != null)) {
                Path assets = GameManifest.assetsDirFor(selectedEcsGame);
                List<Path> maps = MapFiles.maps(assets);
                for (Path map : maps) {
                    if (ImGui.menuItem(MapFiles.relative(assets, map))) {
                        openMap(selectedEcsGame, map);
                    }
                }
                if (maps.isEmpty()) {
                    ImGui.textDisabled("No TMX or TMJ maps in the game's assets.");
                }
                ImGui.endMenu();
            }
            boolean canCreateMaps = selectedEcsGame != null && !sceneSaveBlocked();
            if (ImGui.menuItem("New Map...", "", false, canCreateMaps)) {
                startNewMap(null);
            }
            if (ImGui.menuItem("New Tileset from Image...", "", false, canCreateMaps)) {
                tilesetForNewMap = false;
                startNewTileset();
            }
            boolean mapSavable = activeMap != null && activeMap.panel().dirty() && !activeMap.panel().readOnly();
            if (ImGui.menuItem("Save Map", "Ctrl+S", false, mapSavable)) {
                activeMap.panel().requestSave(activeMap.host());
            }
            if (ImGui.menuItem("Close Map", "", false, activeMap != null)) {
                requestCloseMap(activeMap);
            }
            ImGui.separator();
            if (ImGui.beginMenu("Open Autotile Table", selectedEcsGame != null)) {
                Path assets = GameManifest.assetsDirFor(selectedEcsGame);
                List<Path> tables = AutotileFiles.tables(assets);
                for (Path table : tables) {
                    if (ImGui.menuItem(AutotileFiles.relative(assets, table))) {
                        openTable(selectedEcsGame, table);
                    }
                }
                if (tables.isEmpty()) {
                    ImGui.textDisabled("No *.autotile.json tables in the game's assets.");
                }
                ImGui.endMenu();
            }
            if (ImGui.menuItem("New Autotile Table...", "", false, canCreateMaps)) {
                newTableGame = selectedEcsGame;
                newTableDialog.open(GameManifest.assetsDirFor(newTableGame));
            }
            boolean tableSavable = activeTable != null && activeTable.panel().dirty()
                    && !activeTable.panel().readOnly();
            if (ImGui.menuItem("Save Autotile Table", "Ctrl+S", false, tableSavable)) {
                activeTable.panel().requestSave();
            }
            if (ImGui.menuItem("Close Autotile Table", "", false, activeTable != null)) {
                requestCloseTable(activeTable);
            }
            ImGui.separator();
            if (ImGui.beginMenu("Open Animation", selectedEcsGame != null)) {
                Path assets = GameManifest.assetsDirFor(selectedEcsGame);
                List<Path> files = AnimationFiles.animations(assets);
                for (Path f : files) {
                    if (ImGui.menuItem(AnimationFiles.relative(assets, f))) {
                        openAnimation(selectedEcsGame, f);
                    }
                }
                if (files.isEmpty()) {
                    ImGui.textDisabled("No *.clips.json or *.asm.json in the game's assets.");
                }
                ImGui.endMenu();
            }
            if (ImGui.menuItem("New Animation...", "", false, canCreateMaps)) {
                newAnimationGame = selectedEcsGame;
                AnimationAssets assets = animationAssetsFor(newAnimationGame);
                newAnimationDialog.open(GameManifest.assetsDirFor(newAnimationGame),
                        f -> assets == null ? null : assets.idFor(f));
            }
            if (ImGui.menuItem("Make Clips...", "", false, canCreateMaps && !taskRunner.isRunning())) {
                startMakeClips(selectedEcsGame);
            }
            boolean animationSavable = activeAnimation != null && activeAnimation.panel().dirty()
                    && !activeAnimation.panel().readOnly();
            if (ImGui.menuItem("Save Animation", "Ctrl+S", false, animationSavable)) {
                activeAnimation.panel().requestSave();
            }
            if (ImGui.menuItem("Close Animation", "", false, activeAnimation != null)) {
                requestCloseAnimation(activeAnimation);
            }
            ImGui.separator();
            if (ImGui.menuItem("Exit", "Alt+F4", false, true)) {
                requestApplicationExit();
            }
            ImGui.endMenu();
        }
        if (activeAnimation != null && ImGui.beginMenu("Edit")) {
            AnimationPanel animation = activeAnimation.panel();
            String undoLabel = animation.undoLabel();
            String redoLabel = animation.redoLabel();
            if (ImGui.menuItem(undoLabel == null ? "Undo" : "Undo " + undoLabel, "Ctrl+Z", false,
                    animation.canUndo())) {
                animation.undo();
            }
            if (ImGui.menuItem(redoLabel == null ? "Redo" : "Redo " + redoLabel, "Ctrl+Y", false,
                    animation.canRedo())) {
                animation.redo();
            }
            ImGui.endMenu();
        } else if (activeAnimation == null && activeTable != null && ImGui.beginMenu("Edit")) {
            AutotilePanel table = activeTable.panel();
            String undoLabel = table.undoLabel();
            String redoLabel = table.redoLabel();
            if (ImGui.menuItem(undoLabel == null ? "Undo" : "Undo " + undoLabel, "Ctrl+Z", false, table.canUndo())) {
                table.undo();
            }
            if (ImGui.menuItem(redoLabel == null ? "Redo" : "Redo " + redoLabel, "Ctrl+Y", false, table.canRedo())) {
                table.redo();
            }
            ImGui.endMenu();
        } else if (activeAnimation == null && activeTable == null && activeMap != null && ImGui.beginMenu("Edit")) {
            MapEditorPanel map = activeMap.panel();
            String undoLabel = map.undoLabel();
            String redoLabel = map.redoLabel();
            if (ImGui.menuItem(undoLabel == null ? "Undo" : "Undo " + undoLabel, "Ctrl+Z", false, map.canUndo())) {
                map.undo();
            }
            if (ImGui.menuItem(redoLabel == null ? "Redo" : "Redo " + redoLabel, "Ctrl+Y", false, map.canRedo())) {
                map.redo();
            }
            ImGui.endMenu();
        } else if (activeAnimation == null && activeTable == null && activeMap == null
                && ImGui.beginMenu("Edit")) {
            boolean editable = selectedEcsGame != null;
            String undoLabel = history.undoLabel();
            String redoLabel = history.redoLabel();
            if (ImGui.menuItem(undoLabel == null ? "Undo" : "Undo " + undoLabel, "Ctrl+Z", false,
                    editable && history.canUndo())) {
                undo();
            }
            if (ImGui.menuItem(redoLabel == null ? "Redo" : "Redo " + redoLabel, "Ctrl+Y", false,
                    editable && history.canRedo())) {
                redo();
            }
            ImGui.endMenu();
        }
        if (ImGui.beginMenu("Scene")) {
            if (ImGui.menuItem("Add Entity", "", false, sceneOpenForEditing)) {
                addSceneEntity();
            }
            if (ImGui.menuItem("Remove Selected Entity", "Delete", false,
                    sceneOpenForEditing && selectedEntityId != null)) {
                removeSelectedEntity();
            }
            ImGui.separator();
            if (ImGui.menuItem("Play", "F5", false, selectedEcsGame != null && playFlow.canPlay())) {
                play();
            }
            if (ImGui.menuItem("Stop", "Shift+F5", false, playFlow.isPlaying())) {
                playFlow.stop();
            }
            ImGui.separator();
            if (ImGui.menuItem("Delete Saved Scene...", "", false,
                    sceneOpenForEditing && !sceneSaveBlocked() && sceneFileExists)) {
                requestDeleteScene();
            }
            ImGui.endMenu();
        }
        if (ImGui.beginMenu("View")) {
            ImGui.menuItem("Workspace", "", workspaceOpen);
            ImGui.menuItem("World", "", worldOpen);
            ImGui.menuItem("Scene", "", sceneOpen);
            ImGui.menuItem("Scene View", "", sceneViewOpen);
            ImGui.menuItem("Inspector", "", inspectorOpen);
            ImGui.menuItem("Task Output", "", taskOutputOpen);
            ImGui.menuItem("Problems", "", problemsOpen);
            ImGui.separator();
            if (ImGui.menuItem("Reset Layout")) {
                resetLayoutRequested = true;
            }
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
        float statusBarHeight = ImGui.getFrameHeight();
        float hostX = viewport.getWorkPosX();
        float hostY = viewport.getWorkPosY();
        float hostWidth = viewport.getWorkSizeX();
        float hostHeight = Math.max(1f, viewport.getWorkSizeY() - statusBarHeight);

        ImGui.setNextWindowPos(hostX, hostY);
        ImGui.setNextWindowSize(hostWidth, hostHeight);
        ImGui.setNextWindowViewport(viewport.getID());
        ImGui.pushStyleVar(ImGuiStyleVar.WindowRounding, 0f);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowBorderSize, 0f);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 0f, 0f);
        ImGui.begin("##EditorDockHost", HOST_WINDOW_FLAGS);
        ImGui.popStyleVar(3);
        int dockspaceId = ImGui.getID("EditorDockspace");
        ImGui.dockSpace(dockspaceId, 0f, 0f, ImGuiDockNodeFlags.None);
        ImGui.end();

        if (dockLayoutInitialized && !resetLayoutRequested) {
            return;
        }
        if (resetLayoutRequested) {
            workspaceOpen.set(true);
            worldOpen.set(true);
            sceneOpen.set(true);
            sceneViewOpen.set(true);
            inspectorOpen.set(true);
            taskOutputOpen.set(true);
            problemsOpen.set(true);
        }
        imgui.internal.ImGui.dockBuilderRemoveNodeChildNodes(dockspaceId);
        imgui.internal.ImGui.dockBuilderSetNodePos(dockspaceId, hostX, hostY);
        imgui.internal.ImGui.dockBuilderSetNodeSize(dockspaceId, hostWidth, hostHeight);

        ImInt leftNode = new ImInt();
        ImInt mainNode = new ImInt();
        imgui.internal.ImGui.dockBuilderSplitNode(
                dockspaceId, ImGuiDir.Left, 0.22f, leftNode, mainNode);

        ImInt inspectorNode = new ImInt();
        ImInt centerNode = new ImInt();
        imgui.internal.ImGui.dockBuilderSplitNode(
                mainNode.get(), ImGuiDir.Right, 0.26f, inspectorNode, centerNode);

        ImInt bottomNode = new ImInt();
        ImInt sceneNode = new ImInt();
        imgui.internal.ImGui.dockBuilderSplitNode(
                centerNode.get(), ImGuiDir.Down, 0.30f, bottomNode, sceneNode);

        imgui.internal.ImGui.dockBuilderDockWindow(WORKSPACE_WINDOW, leftNode.get());
        imgui.internal.ImGui.dockBuilderDockWindow(WORLD_WINDOW, leftNode.get());
        imgui.internal.ImGui.dockBuilderDockWindow("Scene", sceneNode.get());
        imgui.internal.ImGui.dockBuilderDockWindow(SCENE_VIEW_WINDOW, sceneNode.get());
        sceneDockId = sceneNode.get();
        for (OpenMap map : openMaps) {
            imgui.internal.ImGui.dockBuilderDockWindow(mapWindowId(map.panel()), sceneNode.get());
        }
        for (OpenTable table : openTables) {
            imgui.internal.ImGui.dockBuilderDockWindow(tableWindowId(table.panel()), sceneNode.get());
        }
        for (OpenAnimation animation : openAnimations) {
            imgui.internal.ImGui.dockBuilderDockWindow(animationWindowId(animation.panel()), sceneNode.get());
        }
        imgui.internal.ImGui.dockBuilderDockWindow("Inspector", inspectorNode.get());
        imgui.internal.ImGui.dockBuilderDockWindow("Task Output", bottomNode.get());
        imgui.internal.ImGui.dockBuilderDockWindow(PROBLEMS_WINDOW_ID, bottomNode.get());
        imgui.internal.ImGui.dockBuilderFinish(dockspaceId);
        dockLayoutInitialized = true;
        resetLayoutRequested = false;
        if (selectedEcsGame != null) {
            focusWorldRequested = true;
        }
    }

    private void drawWorkspace() {
        if (!workspaceOpen.get()) {
            return;
        }
        if (ImGui.begin(WORKSPACE_WINDOW, workspaceOpen)) {
            ImGui.setNextItemWidth(-1f);
            ImGui.inputTextWithHint("##projectRoot", "Path to Ember2D repository", projectRootInput);
            ImGui.beginDisabled(taskRunner.isRunning());
            if (ImGui.button("Open Repository")) {
                openProject(projectRootInput.get());
            }
            ImGui.endDisabled();
            ImGui.separator();
            ImGui.text("Recent Projects");
            if (workspaceState.recentProjects().isEmpty()) {
                ImGui.textDisabled("No recent projects.");
            } else {
                ImGui.beginDisabled(taskRunner.isRunning());
                for (WorkspaceStore.RecentProject project : workspaceState.recentProjects()) {
                    if (ImGui.selectable(project.displayName() + "##" + project.root(), false)) {
                        openProject(project.root().toString());
                    }
                    ImGui.setItemTooltip(project.root() + "\nRight-click to remove from recents.");
                    if (ImGui.beginPopupContextItem("recent-actions##" + project.root())) {
                        if (ImGui.menuItem("Remove from Recents")) {
                            removeRecentProject(project.root());
                        }
                        ImGui.endPopup();
                    }
                }
                ImGui.endDisabled();
            }
            if (projectInspection != null && projectInspection.supported()) {
                ImGui.separator();
                ImGui.text("Games");
                ImGui.sameLine();
                ImGui.textDisabled(projectInspection.games().size() + " in " + projectInspection.root());
                drawGamesTable();
                drawCreateGameForm();
            }
        }
        ImGui.end();
    }

    private void drawGamesTable() {
        // One column so the table stays readable in the narrow left dock: name and kind on the
        // first line, actions on the second.
        if (!ImGui.beginTable("##games", 1, ImGuiTableFlags.BordersInnerH | ImGuiTableFlags.RowBg)) {
            return;
        }
        ImGui.tableSetupColumn("Game", ImGuiTableColumnFlags.WidthStretch);
        for (ProjectInspector.GameProject game : projectInspection.games()) {
            ImGui.tableNextRow();
            ImGui.tableSetColumnIndex(0);
            boolean open = selectedEcsGame != null && selectedEcsGame.root().equals(game.root());
            if (open) {
                ImGui.textColored(ACCENT_R, ACCENT_G, ACCENT_B, 1f, game.name());
            } else {
                ImGui.text(game.name());
            }
            ImGui.sameLine();
            ImGui.textDisabled(game.generatedByNewGame() ? "generated" : "built-in demo");
            ImGui.beginDisabled(taskRunner.isRunning());
            if (ImGui.button("Run##" + game.name())) {
                runDesktopGame(game);
            }
            ImGui.sameLine();
            if (ImGui.button("Open ECS World##" + game.name())) {
                openEcsWorld(game);
            }
            if (game.generatedByNewGame()) {
                ImGui.sameLine();
                String popupId = "game-actions##" + game.name();
                if (ImGui.button("...##more-" + game.name())) {
                    ImGui.openPopup(popupId);
                }
                ImGui.setItemTooltip("More actions");
                if (ImGui.beginPopup(popupId)) {
                    if (ImGui.menuItem("Move to Recycle Bin...")) {
                        requestDeleteProject(game);
                    }
                    ImGui.endPopup();
                }
            }
            ImGui.endDisabled();
        }
        ImGui.endTable();
    }

    private void drawWorld() {
        if (!worldOpen.get()) {
            worldFocused = false;
            return;
        }
        if (ImGui.begin(WORLD_WINDOW, worldOpen)) {
            if (ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows)) {
                activeMap = null;   // F-056: shortcuts go to the scene again
                activeTable = null;
                activeAnimation = null;
            }
            worldFocused = ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows);
            if (selectedEcsGame == null) {
                ImGui.text("No ECS World open.");
                ImGui.textDisabled("Choose Open ECS World beside a game in the Workspace panel.");
            } else if (drawWorldTabs()) {
                drawLiveEntities();
            } else {
                ImGui.setNextItemWidth(-1f);
                ImGui.inputTextWithHint("##entityFilter", "Filter: name, ID or tag:<text>", entityFilterInput);
                if (ImGui.button("Add Entity")) {
                    addSceneEntity();
                }
                ImGui.sameLine();
                ImGui.beginDisabled(selectedEntityId == null);
                if (ImGui.button("Remove Entity")) {
                    removeSelectedEntity();
                }
                ImGui.endDisabled();
                ImGui.sameLine();
                ImGui.textDisabled(sceneDocument.entities().size() + " entities");
                ImGui.separator();
                List<EcsSceneDocument.EntityDocument> visible =
                        EntityFilter.apply(sceneDocument, entityFilterInput.get());
                if (visible.isEmpty()) {
                    ImGui.textDisabled(sceneDocument.entities().isEmpty()
                            ? "No entities yet. Use Add Entity."
                            : "No matching entities.");
                }
                if (ImGui.beginChild("##entities")) {
                    for (EcsSceneDocument.EntityDocument entity : visible) {
                        boolean selected = entity.id().equals(selectedEntityId);
                        int componentCount = entity.components().size();
                        String label = entity.name() + "   [" + componentCount
                                + (componentCount == 1 ? " component]" : " components]")
                                + (entity.prefab() == null ? "" : "   prefab " + entity.prefab());
                        if (ImGui.selectable(label + "##" + entity.id(), selected && !inspectLive)) {
                            leaveLive();
                            selectEntity(entity.id());
                        }
                    }
                }
                ImGui.endChild();
                ImGui.textDisabled("Flat ECS list: entities have no parent/child relationship.");
            }
        } else {
            worldFocused = false;
        }
        ImGui.end();
    }

    private void drawScene() {
        if (!sceneOpen.get()) {
            return;
        }
        if (ImGui.begin("Scene", sceneOpen)) {
            if (ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows)) {
                activeMap = null;   // F-056: shortcuts go to the scene again
                activeTable = null;
                activeAnimation = null;
            }
            if (projectInspection == null || !projectInspection.supported()) {
                ImGui.text("No project open.");
                ImGui.textDisabled("Open an Ember2D repository in the Workspace panel.");
            } else if (selectedEcsGame == null) {
                ImGui.text("No ECS World open.");
                ImGui.textDisabled("Choose Open ECS World beside a game in the Workspace panel.");
            } else {
                ImGui.text("ECS World: " + selectedEcsGame.name());
                ImGui.textDisabled(activeSceneFile.toString());
                ImGui.text(sceneDocument.entities().size() + " entities");
                ImGui.sameLine(0f, 24f);
                drawSceneState();
                drawPlayControls();
                ImGui.separator();
                if (sceneSaveBlocked()) {
                    ImGui.textColored(WARNING_R, WARNING_G, WARNING_B, 1f, DEMO_NOT_SAVED);
                    ImGui.textWrapped("Built-in demo-* games are part of the framework and are never changed by the "
                            + "editor: edit freely to see how things work, then close or reload to drop the changes. "
                            + "Create a game in the Workspace panel to author and save a scene.");
                } else {
                    ImGui.textWrapped("Games load this file with new SceneLoader(...).load(world(), \"scene.main\", "
                            + "sprites); games created by the editor do so in MainScene. Play (F5) saves and runs the "
                            + "game; saving while it runs reloads the scene. Edit entities in the World panel and "
                            + "components in the Inspector. Save, close and delete are in the File and Scene menus.");
                }
                drawSceneSettings();
            }
        }
        ImGui.end();
    }

    // ---- Scene View (F-050) ----

    private void drawSceneView() {
        if (!sceneViewOpen.get()) {
            return;
        }
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 4f, 4f);
        boolean visible = ImGui.begin(SCENE_VIEW_WINDOW, sceneViewOpen);
        ImGui.popStyleVar();
        if (visible) {
            if (ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows)) {
                activeMap = null;
                activeTable = null;
                activeAnimation = null;
            }
            if (selectedEcsGame == null) {
                ImGui.textDisabled("Open an ECS World to see its scene here.");
            } else {
                sceneView.draw(sceneDocument, componentSchema, selectedEntityId, false, sceneViewHost);
            }
        }
        ImGui.end();
    }

    // ---- Map tabs (F-056) ----

    private static String mapWindowId(MapEditorPanel panel) {
        return "###map:" + panel.file();
    }

    private void drawMaps() {
        OpenMap close = null;
        for (OpenMap map : List.copyOf(openMaps)) {
            MapEditorPanel panel = map.panel();
            String title = "Map: " + panel.file().getFileName() + (panel.dirty() ? " *" : "")
                    + tabState(panel.readOnly(), panel.saveBlockedReason(), panel.edited()) + mapWindowId(panel);
            if (sceneDockId != 0) {
                ImGui.setNextWindowDockID(sceneDockId, ImGuiCond.FirstUseEver);
            }
            ImBoolean open = new ImBoolean(true);
            ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 4f, 4f);
            boolean visible = ImGui.begin(title, open);
            ImGui.popStyleVar();
            if (visible) {
                panel.draw(map.host());
                if (panel.focused()) {
                    activeMap = map;
                    activeTable = null;
                    activeAnimation = null;
                }
            }
            ImGui.end();
            if (!open.get()) {
                close = map;
            }
        }
        if (close != null) {
            requestCloseMap(close);
        }
    }

    private boolean mapsDirty() {
        for (OpenMap map : openMaps) {
            if (map.panel().dirty()) {
                return true;
            }
        }
        return false;
    }

    private void openMap(ProjectInspector.GameProject game, Path file) {
        Path normalized = file.toAbsolutePath().normalize();
        for (OpenMap map : openMaps) {
            if (map.panel().file().toAbsolutePath().normalize().equals(normalized)) {
                ImGui.setWindowFocus(mapWindowId(map.panel()));
                activeMap = map;
                return;
            }
        }
        try {
            MapEditorPanel panel = MapEditorPanel.open(normalized, previewResolutionFor(game),
                    game.builtInDemo() ? DEMO_NOT_SAVED : null);
            OpenMap map = new OpenMap(panel, game, mapHost(game));
            openMaps.add(map);
            activeMap = map;
            mapProblem = null;
        } catch (IOException | RuntimeException e) {
            mapProblem = "Could not open " + normalized + ": " + e.getMessage();
        }
    }

    private MapEditorPanel.Host mapHost(ProjectInspector.GameProject game) {
        return new MapEditorPanel.Host() {
            @Override
            public List<Path> gameMaps() {
                return MapFiles.maps(GameManifest.assetsDirFor(game));
            }

            @Override
            public List<String> sceneRenderLayers() {
                return selectedEcsGame != null && selectedEcsGame.root().equals(game.root())
                        ? sceneView.sceneRenderLayers() : List.of();
            }

            @Override
            public String tiledPath() {
                return workspaceState.tiledPath();
            }

            @Override
            public List<Path> autotileTables() {
                return AutotileFiles.tables(GameManifest.assetsDirFor(game));
            }

            @Override
            public Path autotileTileset(Path table) {
                return tilesetForTable(game, table);
            }

            @Override
            public void tiledPathChanged(String path) {
                if (workspaceProblem != null) {
                    workspaceState = workspaceState.withTiledPath(path);   // kept for this session only
                    return;
                }
                WorkspaceStore.WorkspaceState updated = workspaceState.withTiledPath(path);
                try {
                    workspaceStore.save(updated);
                    workspaceState = updated;
                } catch (IOException | SecurityException e) {
                    workspaceProblem = "Could not save the Tiled path: " + e.getMessage();
                }
            }
        };
    }

    // ---- F-058: Animation tabs ----

    private static String animationWindowId(AnimationPanel panel) {
        return "###animation:" + panel.file();
    }

    /** The game's runtime view for its Animation tabs (one per game), or null without a readable manifest. */
    private AnimationAssets animationAssetsFor(ProjectInspector.GameProject game) {
        Path root = game.root().toAbsolutePath().normalize();
        AnimationAssets assets = animationAssets.get(root);
        if (assets == null) {
            try {
                assets = new AnimationAssets(GameManifest.read(game));
                animationAssets.put(root, assets);
                animationProblem = null;
            } catch (IOException e) {
                animationProblem = e.getMessage();
                return null;
            }
        }
        return assets;
    }

    private void drawAnimations() {
        OpenAnimation close = null;
        for (OpenAnimation animation : List.copyOf(openAnimations)) {
            AnimationPanel panel = animation.panel();
            String title = (AnimationFiles.isAsm(panel.file()) ? "State Machine: " : "Clips: ")
                    + panel.file().getFileName() + (panel.dirty() ? " *" : "")
                    + tabState(panel.readOnly(), panel.saveBlockedReason(), panel.edited()) + animationWindowId(panel);
            if (sceneDockId != 0) {
                ImGui.setNextWindowDockID(sceneDockId, ImGuiCond.FirstUseEver);
            }
            ImBoolean open = new ImBoolean(true);
            ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 4f, 4f);
            boolean visible = ImGui.begin(title, open);
            ImGui.popStyleVar();
            if (visible) {
                panel.draw(animation.host());
                if (panel.focused()) {
                    activeAnimation = animation;
                    activeTable = null;
                    activeMap = null;
                }
            }
            ImGui.end();
            if (!open.get()) {
                close = animation;
            }
        }
        if (close != null) {
            requestCloseAnimation(close);
        }
    }

    private boolean animationsDirty() {
        for (OpenAnimation animation : openAnimations) {
            if (animation.panel().dirty()) {
                return true;
            }
        }
        return false;
    }

    private void openAnimation(ProjectInspector.GameProject game, Path file) {
        Path normalized = file.toAbsolutePath().normalize();
        for (OpenAnimation animation : openAnimations) {
            if (animation.panel().file().equals(normalized)) {
                ImGui.setWindowFocus(animationWindowId(animation.panel()));
                activeAnimation = animation;
                activeTable = null;
                activeMap = null;
                return;
            }
        }
        if (animationAssetsFor(game) == null) {
            return;   // the manifest cannot be read: animationProblem says why
        }
        AnimationPanel panel = AnimationPanel.open(normalized,
                game.builtInDemo() ? DEMO_NOT_SAVED : null);
        OpenAnimation animation = new OpenAnimation(panel, game, animationHost(game));
        openAnimations.add(animation);
        activeAnimation = animation;
        activeTable = null;
        activeMap = null;
    }

    private AnimationPanel.Host animationHost(ProjectInspector.GameProject game) {
        return new AnimationPanel.Host() {
            @Override
            public Path assetsDir() {
                return GameManifest.assetsDirFor(game);
            }

            @Override
            public AnimationAssets assets() {
                return animationAssetsFor(game);
            }

            @Override
            public java.util.Map<String, float[]> graphPositions(Path file) {
                return workspaceState.asmGraphPositions(file);
            }

            @Override
            public void graphMoved(Path file, java.util.Map<String, float[]> positions) {
                WorkspaceStore.WorkspaceState updated = workspaceState.withAsmGraphPositions(file, positions);
                if (workspaceProblem != null) {
                    workspaceState = updated;   // kept for this session only
                    return;
                }
                try {
                    workspaceStore.save(updated);
                    workspaceState = updated;
                } catch (IOException | SecurityException e) {
                    workspaceProblem = "Could not save the graph layout: " + e.getMessage();
                }
            }

            @Override
            public void makeClips() {
                startMakeClips(game);
            }
        };
    }

    private void startMakeClips(ProjectInspector.GameProject game) {
        if (game == null || game.builtInDemo()) {
            return;
        }
        makeClipsGame = game;
        makeClipsDialog.open(GameManifest.assetsDirFor(game));
    }

    private void drawAnimationDialogs() {
        if (newAnimationGame != null) {
            ProjectInspector.GameProject game = newAnimationGame;
            newAnimationDialog.draw(file -> {
                updateManifestFor(game, "animation");
                openAnimation(game, file);
            });
        }
        if (makeClipsGame != null) {
            ProjectInspector.GameProject game = makeClipsGame;
            makeClipsDialog.draw((from, name, frame, duration, output) -> {
                try {
                    taskRunner.makeClips(projectInspection, game, from, name, frame, duration);
                    makeClipsTaskVersion = taskRunner.taskVersion();
                    makeClipsOutput = output;
                    return null;
                } catch (IOException | IllegalArgumentException | IllegalStateException e) {
                    return e.getMessage();
                }
            });
        }
    }

    /** A finished task may have changed the manifest or written a clip set: the Animation tabs see it. */
    private void refreshAnimationsAfterTask(long taskVersion) {
        for (java.util.Map.Entry<Path, AnimationAssets> e : animationAssets.entrySet()) {
            try {
                e.getValue().setManifest(GameManifest.read(e.getKey().resolve("core/assets/manifest.json")));
                e.getValue().reloadFiles();
            } catch (IOException ex) {
                animationProblem = ex.getMessage();
            }
        }
        if (taskVersion == makeClipsTaskVersion && makeClipsGame != null && makeClipsOutput != null) {
            for (OpenAnimation animation : openAnimations) {
                if (animation.panel().file().equals(makeClipsOutput) && !animation.panel().dirty()) {
                    animation.panel().reload();
                }
            }
            if (java.nio.file.Files.isRegularFile(makeClipsOutput)) {
                openAnimation(makeClipsGame, makeClipsOutput);
            }
            makeClipsOutput = null;
        }
    }

    private void requestCloseAnimation(OpenAnimation animation) {
        if (animation.panel().dirty()) {
            pendingCloseAnimation = animation;
            openConfirmation(ConfirmationAction.CLOSE_ANIMATION);
        } else {
            closeAnimation(animation);
        }
    }

    private void closeAnimation(OpenAnimation animation) {
        animation.panel().close(animationAssets.get(animation.game().root().toAbsolutePath().normalize()));
        animation.panel().dispose();
        openAnimations.remove(animation);
        if (activeAnimation == animation) {
            activeAnimation = null;
        }
    }

    // ---- F-057: Autotile tabs ----

    private static String tableWindowId(AutotilePanel panel) {
        return "###autotile:" + panel.file();
    }

    private void drawTables() {
        OpenTable close = null;
        for (OpenTable table : List.copyOf(openTables)) {
            AutotilePanel panel = table.panel();
            String title = "Autotile: " + panel.file().getFileName() + (panel.dirty() ? " *" : "")
                    + tabState(panel.readOnly(), panel.saveBlockedReason(), panel.edited()) + tableWindowId(panel);
            if (sceneDockId != 0) {
                ImGui.setNextWindowDockID(sceneDockId, ImGuiCond.FirstUseEver);
            }
            ImBoolean open = new ImBoolean(true);
            ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 4f, 4f);
            boolean visible = ImGui.begin(title, open);
            ImGui.popStyleVar();
            if (visible) {
                panel.draw(table.host());
                if (panel.focused()) {
                    activeTable = table;
                    activeMap = null;
                    activeAnimation = null;
                }
            }
            ImGui.end();
            if (!open.get()) {
                close = table;
            }
        }
        if (close != null) {
            requestCloseTable(close);
        }
    }

    private boolean tablesDirty() {
        for (OpenTable table : openTables) {
            if (table.panel().dirty()) {
                return true;
            }
        }
        return false;
    }

    private void openTable(ProjectInspector.GameProject game, Path file) {
        Path normalized = file.toAbsolutePath().normalize();
        for (OpenTable table : openTables) {
            if (table.panel().file().equals(normalized)) {
                ImGui.setWindowFocus(tableWindowId(table.panel()));
                activeTable = table;
                activeMap = null;
                return;
            }
        }
        AutotilePanel panel = AutotilePanel.open(normalized,
                game.builtInDemo() ? DEMO_NOT_SAVED : null);
        OpenTable table = new OpenTable(panel, game, tableHost(game));
        openTables.add(table);
        activeTable = table;
        activeMap = null;
    }

    /** The tileset remembered for a table (when the file still exists), else a TSX of the same name, else null. */
    private Path tilesetForTable(ProjectInspector.GameProject game, Path table) {
        Path remembered = workspaceState.autotileTileset(table);
        if (remembered != null && java.nio.file.Files.isRegularFile(remembered)) {
            return remembered;
        }
        return AutotileFiles.guessTileset(table, AutotileFiles.tilesets(GameManifest.assetsDirFor(game)));
    }

    private void rememberTableTileset(Path table, Path tileset) {
        WorkspaceStore.WorkspaceState updated = workspaceState.withAutotileTileset(table, tileset);
        if (workspaceProblem != null) {
            workspaceState = updated;   // kept for this session only
            return;
        }
        try {
            workspaceStore.save(updated);
            workspaceState = updated;
        } catch (IOException | SecurityException e) {
            workspaceProblem = "Could not save the table's tileset: " + e.getMessage();
        }
    }

    private AutotilePanel.Host tableHost(ProjectInspector.GameProject game) {
        return new AutotilePanel.Host() {
            @Override
            public Path assetsDir() {
                return GameManifest.assetsDirFor(game);
            }

            @Override
            public Path tileset(Path table) {
                return tilesetForTable(game, table);
            }

            @Override
            public void tilesetChosen(Path table, Path tileset) {
                rememberTableTileset(table, tileset);
            }
        };
    }

    private void requestCloseTable(OpenTable table) {
        if (table.panel().dirty()) {
            pendingCloseTable = table;
            openConfirmation(ConfirmationAction.CLOSE_TABLE);
        } else {
            closeTable(table);
        }
    }

    private void closeTable(OpenTable table) {
        table.panel().dispose();
        openTables.remove(table);
        if (activeTable == table) {
            activeTable = null;
        }
    }

    private void requestCloseMap(OpenMap map) {
        if (map.panel().dirty()) {
            pendingCloseMap = map;
            openConfirmation(ConfirmationAction.CLOSE_MAP);
        } else {
            closeMap(map);
        }
    }

    private void closeMap(OpenMap map) {
        map.panel().dispose();
        openMaps.remove(map);
        if (activeMap == map) {
            activeMap = null;
        }
    }

    /** A deleted game's maps close without saving: their files are gone. */
    private void closeMapsOf(ProjectInspector.GameProject game) {
        for (OpenMap map : List.copyOf(openMaps)) {
            if (map.game().root().equals(game.root())) {
                closeMap(map);
            }
        }
        for (OpenTable table : List.copyOf(openTables)) {
            if (table.game().root().equals(game.root())) {
                closeTable(table);
            }
        }
        for (OpenAnimation animation : List.copyOf(openAnimations)) {
            if (animation.game().root().equals(game.root())) {
                closeAnimation(animation);
            }
        }
    }

    private void startNewMap(Path tileset) {
        newMapGame = selectedEcsGame;
        newMapDialog.open(GameManifest.assetsDirFor(newMapGame), tileset);
    }

    private void startNewTileset() {
        newMapGame = selectedEcsGame;
        newTilesetDialog.open(GameManifest.assetsDirFor(newMapGame));
    }

    private void drawMapDialogs() {
        if (newTableGame != null) {
            ProjectInspector.GameProject tableGame = newTableGame;
            newTableDialog.draw((table, tileset) -> {
                if (tileset != null) {
                    rememberTableTileset(table, tileset);
                }
                updateManifestFor(tableGame, "table");
                openTable(tableGame, table);
            });
        }
        if (newMapGame == null) {
            return;
        }
        ProjectInspector.GameProject game = newMapGame;
        newMapDialog.draw(new NewMapDialog.Host() {
            @Override
            public void created(Path mapFile) {
                updateManifestForMap(game);
                openMap(game, mapFile);
            }

            @Override
            public void newTileset() {
                tilesetForNewMap = true;
                newTilesetDialog.open(GameManifest.assetsDirFor(game));
            }
        });
        newTilesetDialog.draw(tilesetFile -> {
            if (tilesetForNewMap) {
                newMapDialog.open(GameManifest.assetsDirFor(game), tilesetFile);
            }
            tilesetForNewMap = false;
        });
    }

    /** A new map needs a manifest entry ({@code map.<name>}) before a scene can use it (as for scenes, F-045). */
    private void updateManifestForMap(ProjectInspector.GameProject game) {
        updateManifestFor(game, "map");
    }

    /** A new asset ({@code what}: "map" or "table") needs its manifest entry (F-056, F-057). */
    private void updateManifestFor(ProjectInspector.GameProject game, String what) {
        manifestProblem = null;
        try {
            taskRunner.updateManifest(projectInspection, game);
            manifestTaskVersion = taskRunner.taskVersion();
        } catch (IOException | IllegalArgumentException | IllegalStateException e) {
            manifestProblem = "The " + what + " was created, but the manifest was not updated (" + e.getMessage()
                    + "). Run: gradlew assetManifest -Pgame=" + game.name();
        }
    }

    private PreviewResolution previewResolutionFor(ProjectInspector.GameProject game) {
        PreviewResolution saved = workspaceState.previewResolution(game.root());
        return saved != null ? saved : PreviewResolution.fromSources(game.root());
    }

    // ---- Play from editor (F-047) ----

    private void play() {
        if (selectedEcsGame == null || !playFlow.canPlay() || pendingConfirmation != ConfirmationAction.NONE) {
            return;
        }
        playGame = selectedEcsGame;
        playFlow.play(selectedEcsGame.name(), sceneDirty, sceneSaveBlocked());
    }

    private void drawPlayControls() {
        if (playFlow.isPlaying()) {
            if (ImGui.button("Stop")) {
                playFlow.stop();
            }
        } else {
            ImGui.beginDisabled(!playFlow.canPlay());
            if (ImGui.button("Play")) {
                play();
            }
            ImGui.endDisabled();
        }
        if (gameLink != null) {
            drawLinkControls();
        }
        ImGui.sameLine();
        String status = playFlow.status();
        if (status != null) {
            ImGui.textDisabled(status);
        } else if (!playFlow.canPlay()) {
            ImGui.textDisabled("A task is running; Play waits for it to finish.");
        } else {
            ImGui.textDisabled(sceneSaveBlocked() ? "F5 runs the demo as saved" : "F5 saves and runs the game");
        }
    }

    // ---- Editor-game link (F-051) ----

    private boolean linkConnected() {
        return gameLink != null && gameLink.connected();
    }

    /** Takes the game's messages and notes, refreshes the Live list, and closes the link when the game ended. */
    private void updateLink() {
        if (gameLink == null) {
            return;
        }
        if (playFlow.state() != PlayFlow.State.PLAYING) {
            closeLink();
            return;
        }
        for (String note : gameLink.drainNotes()) {
            taskRunner.note(note);
        }
        for (LinkMessage message : gameLink.drain()) {
            if (message.type().equals("hello")) {
                nextEntitiesRequest = 0L;   // list the entities as soon as the game is linked
                if (inspectLive && live.selected() != LiveSession.NONE) {
                    gameLink.subscribe(live.selected(), LIVE_SNAPSHOT_HZ);
                }
            }
            live.handle(message);
        }
        if (gameLink.connected() && liveTab && worldOpen.get() && System.nanoTime() - nextEntitiesRequest >= 0L) {
            gameLink.requestEntities();
            nextEntitiesRequest = System.nanoTime() + LIVE_ENTITIES_PERIOD_NANOS;
        }
    }

    private void closeLink() {
        if (gameLink != null) {
            gameLink.close();
            gameLink = null;
        }
        live.reset();
        inspectLive = false;
        liveApplyMessage = null;
    }

    private void togglePause() {
        if (live.paused()) {
            gameLink.resume();
        } else {
            gameLink.pause();
        }
    }

    /** Pause/Resume, Step and Time scale beside Play/Stop; enabled while the game is linked. */
    private void drawLinkControls() {
        boolean linked = linkConnected();
        ImGui.sameLine();
        ImGui.beginDisabled(!linked);
        if (ImGui.button(live.paused() ? "Resume" : "Pause")) {
            togglePause();
        }
        ImGui.setItemTooltip("F6");
        ImGui.sameLine();
        ImGui.beginDisabled(!live.paused());
        if (ImGui.button("Step")) {
            gameLink.step();
        }
        ImGui.endDisabled();
        ImGui.setItemTooltip("F7: one frame while paused");
        ImGui.sameLine();
        if (!timeScaleEditing) {
            liveTimeScale[0] = live.timeScale();
        }
        ImGui.setNextItemWidth(130f);
        if (ImGui.sliderFloat("##timeScale", liveTimeScale, 0.1f, 4f, "time \u00d7%.1f")) {
            gameLink.timeScale(liveTimeScale[0]);
        }
        timeScaleEditing = ImGui.isItemActive();
        ImGui.setItemTooltip("Time scale of the running game");
        ImGui.endDisabled();
    }

    /** The World panel's Scene and Live tabs; true when Live is shown. */
    private boolean drawWorldTabs() {
        boolean showLive = liveTab;
        if (ImGui.beginTabBar("##worldTabs")) {
            if (ImGui.beginTabItem("Scene")) {
                showLive = false;
                ImGui.endTabItem();
            }
            if (ImGui.beginTabItem("Live")) {
                showLive = true;
                ImGui.endTabItem();
            }
            ImGui.endTabBar();
        }
        if (showLive && !liveTab) {
            nextEntitiesRequest = 0L;
        }
        liveTab = showLive;
        return showLive;
    }

    private void drawLiveEntities() {
        if (gameLink == null) {
            ImGui.text("The game is not running.");
            ImGui.textDisabled("Press F5 to play; its entities show here while it runs.");
            return;
        }
        if (!gameLink.connected()) {
            ImGui.text(live.status(gameLink.state()));
            ImGui.textDisabled(gameLink.state() == GameLink.State.WAITING
                    ? "Waiting for the game's dev tools to connect..."
                    : "The game closed the link; Stop or Play again.");
            return;
        }
        ImGui.setNextItemWidth(-1f);
        ImGui.inputTextWithHint("##liveFilter", "Filter: name, tag or component", liveFilterInput);
        if (ImGui.button("Refresh")) {
            nextEntitiesRequest = 0L;
        }
        ImGui.sameLine();
        ImGui.textDisabled(live.entities().size() + " running entities"
                + (live.truncated() ? " (first " + live.entities().size() + " shown)" : ""));
        ImGui.separator();
        String filter = liveFilterInput.get().trim().toLowerCase(Locale.ROOT);
        if (ImGui.beginChild("##liveEntities")) {
            for (LiveSession.LiveEntity e : live.entities()) {
                String label = e.label() + "   [" + String.join(", ", e.components()) + "]";
                if (!filter.isEmpty() && !label.toLowerCase(Locale.ROOT).contains(filter)) {
                    continue;
                }
                if (ImGui.selectable(label + "##live" + e.entity(), inspectLive && e.entity() == live.selected())) {
                    selectLive(e.entity());
                }
            }
        }
        ImGui.endChild();
    }

    private void selectLive(int entity) {
        live.select(entity);
        inspectLive = true;
        liveApplyMessage = null;
        gameLink.subscribe(entity, LIVE_SNAPSHOT_HZ);
    }

    /** Back to the scene Inspector: stops the live snapshots. */
    private void leaveLive() {
        if (!inspectLive) {
            return;
        }
        inspectLive = false;
        live.select(LiveSession.NONE);
        if (linkConnected()) {
            gameLink.subscribe(LiveSession.NONE, 0);
        }
    }

    /** The selected live entity: read-only values with a LIVE banner, and Apply to scene per component. */
    private void drawLiveInspector() {
        ImGui.textColored(WARNING_R, WARNING_G, WARNING_B, 1f, "LIVE - not saved");   // the editor font has no em dash
        ImGui.sameLine(0f, 16f);
        ImGui.textDisabled(live.status(gameLink.state()));
        String name = live.selectedName();
        ImGui.text("Entity " + (live.selected() & 0xFFFFF) + (name == null ? "" : " \"" + name + "\""));
        if (live.problem() != null) {
            ImGui.textColored(WARNING_R, WARNING_G, WARNING_B, 1f, live.problem());
        }
        LiveSession.Match match = LiveSession.match(sceneDocument, name);
        String blocked = match.reason();
        if (blocked != null) {
            ImGui.textDisabled("Apply to scene is off: " + blocked + ".");
        }
        if (liveApplyMessage != null) {
            ImGui.textWrapped(liveApplyMessage);
        }
        ImGui.separator();
        if (!live.valuesReceived()) {
            ImGui.textDisabled(gameLink.connected() ? "Waiting for the game's values..." : "No values.");
            return;
        }
        for (Map.Entry<String, String> component : live.values().entrySet()) {
            String type = component.getKey();
            ImGui.pushID(type);
            if (ImGui.collapsingHeader(type, ImGuiTreeNodeFlags.DefaultOpen)) {
                ImGui.beginDisabled(blocked != null);
                if (ImGui.smallButton("Apply to scene")) {
                    applyLive(match.entityId(), type, component.getValue());
                }
                ImGui.endDisabled();
                ImGui.setItemTooltip(LiveSession.TRANSFORM.equals(type)
                        ? "Copy the live position into the scene entity (one undo step)"
                        : "Copy the values that differ into the scene entity's component (one undo step)");
                drawLiveValues(type, component.getValue());
            }
            ImGui.popID();
        }
    }

    /** Read-only typed fields when the schema knows the component (F-049), else the JSON text. */
    private void drawLiveValues(String type, String payload) {
        Optional<ComponentSchemaDocument.ComponentTypeSchema> schema = componentSchema == null
                ? Optional.empty() : componentSchema.component(type);
        ImGui.beginDisabled(true);
        try {
            if (schema.isPresent()) {
                TypedFieldsPanel.draw(TypedFieldEditor.rows(schema.get(), payload, null));
            } else {
                ImGui.textWrapped(payload);
            }
        } catch (IllegalArgumentException e) {
            ImGui.textWrapped(payload);
        } finally {
            ImGui.endDisabled();
        }
    }

    private void applyLive(String entityId, String type, String payload) {
        try {
            LiveSession.Applied applied = LiveSession.apply(sceneDocument, componentSchema, entityId, type, payload);
            if (applied.reason() != null) {
                liveApplyMessage = "Nothing applied: " + applied.reason() + ".";
                return;
            }
            selectEntity(entityId);   // the undo step selects the entity it changed
            applyEdit(applied.document(), "Apply Live " + type, null);
            selectEntity(entityId);   // refresh the scene Inspector's fields
            if (sceneDocument.entity(entityId).components().containsKey(type)) {
                selectComponent(type);
            }
            liveApplyMessage = "Applied " + type + " to scene entity " + sceneDocument.entity(entityId).name()
                    + ". Ctrl+Z undoes it; save to keep it.";
        } catch (IllegalArgumentException e) {
            liveApplyMessage = "Nothing applied: " + e.getMessage();
        }
    }

    // ---- Scene Settings (F-046) ----

    private void drawSceneSettings() {
        SceneSettingsDocument settings = sceneDocument.settings();
        ImGui.separator();
        ImGui.text("Scene Settings");
        ImGui.sameLine();
        ImGui.textDisabled("(map, camera and music; applied by SceneLoader)");
        if (sceneManifestProblem != null) {
            ImGui.textColored(WARNING_R, WARNING_G, WARNING_B, 1f, sceneManifestProblem);
        }
        ImGui.pushItemWidth(260f);

        String map = manifestCombo("Map", "map", settings.map());
        if (!java.util.Objects.equals(map, settings.map())) {
            updateSettings(settings.withMap(map), "Set Map", null);
        }
        drawMapInfo(settings.map());

        ImGui.spacing();
        ImGui.text("Camera");
        ImBoolean positionSet = new ImBoolean(settings.cameraPositionSet());
        if (ImGui.checkbox("Start position", positionSet)) {
            updateSettings(settings.withCameraPosition(positionSet.get(), settings.cameraX(), settings.cameraY()), "Edit Camera Position", null);
        }
        if (settings.cameraPositionSet()) {
            ImGui.sameLine();
            float[] xy = {settings.cameraX(), settings.cameraY()};
            if (ImGui.inputFloat2("##cameraPosition", xy)) {
                updateSettings(settings.withCameraPosition(true, xy[0], xy[1]), "Edit Camera Position", "settings:cameraPosition");
            }
        }
        ImBoolean zoomSet = new ImBoolean(settings.zoom() != null);
        if (ImGui.checkbox("Zoom", zoomSet)) {
            updateSettings(settings.withZoom(zoomSet.get() ? 1f : null), "Edit Camera Zoom", null);
        }
        if (settings.zoom() != null) {
            ImGui.sameLine();
            ImFloat zoom = new ImFloat(settings.zoom());
            if (ImGui.inputFloat("##cameraZoom", zoom, 0.25f, 1f, "%.2f") && zoom.get() > 0f) {
                updateSettings(settings.withZoom(zoom.get()), "Edit Camera Zoom", "settings:zoom");
            }
        }
        SceneSettingsDocument.BoundsMode mode = settings.bounds();
        if (ImGui.beginCombo("Bounds", boundsLabel(mode))) {
            for (SceneSettingsDocument.BoundsMode option : SceneSettingsDocument.BoundsMode.values()) {
                if (ImGui.selectable(boundsLabel(option), option == mode) && option != mode) {
                    boolean custom = option == SceneSettingsDocument.BoundsMode.CUSTOM;
                    float w = custom && settings.boundsWidth() <= 0f ? 20f : settings.boundsWidth();
                    float h = custom && settings.boundsHeight() <= 0f ? 12f : settings.boundsHeight();
                    updateSettings(settings.withBounds(option, settings.boundsX(), settings.boundsY(), w, h), "Set Camera Bounds", null);
                }
            }
            ImGui.endCombo();
        }
        if (mode == SceneSettingsDocument.BoundsMode.CUSTOM) {
            float[] rect = {settings.boundsX(), settings.boundsY(), settings.boundsWidth(), settings.boundsHeight()};
            ImGui.setNextItemWidth(360f);
            if (ImGui.inputFloat4("x, y, width, height", rect)) {
                updateSettings(settings.withBounds(mode, rect[0], rect[1], rect[2], rect[3]), "Edit Camera Bounds", "settings:bounds");
            }
        }
        if (settings.problem() != null) {
            ImGui.textColored(WARNING_R, WARNING_G, WARNING_B, 1f, settings.problem());
        }

        ImGui.spacing();
        ImGui.text("Music");
        String music = manifestCombo("Track", "music", settings.music());
        if (!java.util.Objects.equals(music, settings.music())) {
            updateSettings(settings.withMusic(music, settings.musicFade(), settings.musicLoop()), "Set Music", null);
        }
        if (settings.music() != null) {
            ImFloat fade = new ImFloat(settings.musicFade());
            if (ImGui.inputFloat("Fade (s)", fade, 0.5f, 1f, "%.2f") && fade.get() >= 0f) {
                updateSettings(settings.withMusic(settings.music(), fade.get(), settings.musicLoop()), "Edit Music Fade", "settings:fade");
            }
            ImBoolean loop = new ImBoolean(settings.musicLoop());
            if (ImGui.checkbox("Loop", loop)) {
                updateSettings(settings.withMusic(settings.music(), settings.musicFade(), loop.get()), "Edit Music Loop", null);
            }
        }
        ImGui.popItemWidth();
    }

    /** A combo of "(none)" and the manifest IDs of one type; an ID missing from the manifest is shown and kept. */
    private String manifestCombo(String label, String type, String current) {
        List<String> ids = sceneManifest == null ? List.of() : sceneManifest.ids(type);
        boolean missing = current != null && !ids.contains(current);
        String preview = current == null ? "(none)" : missing ? "missing: " + current : current;
        String chosen = current;
        if (ImGui.beginCombo(label, preview)) {
            if (ImGui.selectable("(none)", current == null)) {
                chosen = null;
            }
            for (String id : ids) {
                if (ImGui.selectable(id, id.equals(current))) {
                    chosen = id;
                }
            }
            if (ids.isEmpty()) {
                ImGui.textDisabled("No " + type + " entries in the manifest.");
            }
            ImGui.endCombo();
        }
        return chosen;
    }

    private void drawMapInfo(String mapId) {
        if (mapId == null) {
            return;
        }
        GameManifest.Entry entry = sceneManifest == null ? null : sceneManifest.entry(mapId);
        if (entry == null) {
            ImGui.textColored(WARNING_R, WARNING_G, WARNING_B, 1f, "Map " + mapId + " is not in the manifest.");
            return;
        }
        ImGui.textDisabled("Asset group: " + entry.group());
        ImGui.sameLine();
        if (ImGui.smallButton("Edit map")) {
            openMap(selectedEcsGame, sceneManifest.assetsDir().resolve(entry.path()));
        }
        ImGui.setItemTooltip("Open the map in a Map tab (F-056)");
        if (!entry.group().equals("global")) {
            ImGui.sameLine();
            ImGui.textWrapped("- return \"" + entry.group() + "\" from the scene's assetGroup().");
        }
        if (!mapId.equals(mapLayersFor)) {
            mapLayersFor = mapId;
            mapLayersProblem = null;
            try {
                mapLayers = MapLayers.read(sceneManifest.assetsDir().resolve(entry.path()));
            } catch (IOException | RuntimeException e) {
                mapLayers = List.of();
                mapLayersProblem = e.getMessage();
            }
        }
        if (mapLayersProblem != null) {
            ImGui.textColored(WARNING_R, WARNING_G, WARNING_B, 1f, "Cannot read map layers: " + mapLayersProblem);
            return;
        }
        ImGui.textDisabled("Layers (edit them with Edit map):");
        int flags = ImGuiTableFlags.Borders | ImGuiTableFlags.RowBg | ImGuiTableFlags.SizingStretchProp;
        if (ImGui.beginTable("##mapLayers", 4, flags)) {
            ImGui.tableSetupColumn("Layer");
            ImGui.tableSetupColumn("Kind");
            ImGui.tableSetupColumn("Parallax (effective)");
            ImGui.tableSetupColumn("Offset");
            ImGui.tableHeadersRow();
            for (MapLayers.Layer layer : mapLayers) {
                ImGui.tableNextRow();
                ImGui.tableSetColumnIndex(0);
                ImGui.text("  ".repeat(layer.depth()) + layer.name());
                ImGui.tableSetColumnIndex(1);
                ImGui.textDisabled(layer.kind());
                ImGui.tableSetColumnIndex(2);
                String parallax = fmt(layer.parallaxX()) + ", " + fmt(layer.parallaxY());
                if (layer.effectiveParallaxX() != layer.parallaxX() || layer.effectiveParallaxY() != layer.parallaxY()) {
                    parallax += "  (" + fmt(layer.effectiveParallaxX()) + ", " + fmt(layer.effectiveParallaxY()) + ")";
                }
                ImGui.text(parallax);
                ImGui.tableSetColumnIndex(3);
                ImGui.text(fmt(layer.offsetX()) + ", " + fmt(layer.offsetY()));
            }
            ImGui.endTable();
        }
    }

    private static String fmt(float value) {
        return value == (int) value ? Integer.toString((int) value) : String.format(Locale.ROOT, "%.2f", value);
    }

    private static String boundsLabel(SceneSettingsDocument.BoundsMode mode) {
        return switch (mode) {
            case NONE -> "none";
            case MAP -> "map";
            case CUSTOM -> "custom";
        };
    }

    private void updateSettings(SceneSettingsDocument updated, String label, String mergeKey) {
        try {
            applyEdit(sceneDocument.withSettings(updated), label, mergeKey);
        } catch (IllegalArgumentException e) {
            sceneProblem = e.getMessage();
        }
    }

    private void loadSceneManifest(ProjectInspector.GameProject game) {
        sceneManifest = null;
        sceneManifestProblem = null;
        mapLayersFor = null;
        mapLayers = List.of();
        try {
            sceneManifest = GameManifest.read(game);
        } catch (IOException e) {
            sceneManifestProblem = "Map and music lists unavailable: " + e.getMessage();
        }
    }

    private void drawSceneState() {
        if (selectedEcsGame == null) {
            ImGui.textDisabled("No scene open");
        } else if (sceneSaveBlocked()) {
            ImGui.textColored(WARNING_R, WARNING_G, WARNING_B, 1f, history.dirty(sceneDocument)
                    ? "Built-in demo: edited, never saved" : "Built-in demo: changes are never saved");
        } else if (sceneDirty) {
            ImGui.textColored(WARNING_R, WARNING_G, WARNING_B, 1f, "Unsaved changes (Ctrl+S to save)");
        } else if (sceneFileExists) {
            ImGui.textColored(OK_R, OK_G, OK_B, 1f, "Saved");
        } else {
            ImGui.textDisabled("Not saved yet");
        }
    }

    private void drawInspector() {
        if (!inspectorOpen.get()) {
            return;
        }
        if (ImGui.begin("Inspector", inspectorOpen)) {
            if (ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows)) {
                activeMap = null;   // F-056: shortcuts go to the scene again
                activeTable = null;
                activeAnimation = null;
            }
            EcsSceneDocument.EntityDocument entity = sceneDocument.entity(selectedEntityId);
            if (inspectLive && gameLink != null) {
                drawLiveInspector();
            } else if (selectedEcsGame == null) {
                ImGui.text("No ECS World open.");
            } else if (entity == null) {
                ImGui.text("No entity selected.");
                ImGui.textDisabled("Select an entity in the World panel.");
            } else {
                ImGui.text("Entity");
                if (ImGui.inputText("Name", entityNameInput)) {
                    updateSelectedEntityMetadata("Edit Name", "name:");
                }
                if (ImGui.inputText("Tags (comma-separated)", entityTagsInput)) {
                    updateSelectedEntityMetadata("Edit Tags", "tags:");
                }
                if (ImGui.inputTextWithHint("Prefab", "none (inline entity)", entityPrefabInput)) {
                    updateSelectedEntityPlacement("Edit Prefab", "prefab:");
                }
                ImGui.setItemTooltip("Manifest prefab ID; listed components override the prefab's fields.");
                if (ImGui.inputFloat2("Position", entityPosition)) {
                    updateSelectedEntityPlacement("Edit Position", "position:");
                }
                ImGui.separator();
                ImGui.text("Components");
                ImGui.endDisabled();
                drawComponentSchemaStatus();
                for (String componentType : entity.components().keySet()) {
                    if (ImGui.selectable(componentType + "##component-" + componentType,
                            componentType.equals(selectedComponentType))) {
                        selectComponent(componentType);
                    }
                }
                if (componentSchema != null) {
                    ImGui.setNextItemWidth(ImGui.getContentRegionAvailX() * 0.5f);
                    if (ImGui.beginCombo("##componentChoice", "Choose component")) {
                        for (String name : componentSchema.componentNames()) {
                            if (!entity.components().containsKey(name) && ImGui.selectable(name)) {
                                componentTypeInput.set(name);
                            }
                        }
                        ImGui.endCombo();
                    }
                    ImGui.sameLine();
                }
                ImGui.setNextItemWidth(ImGui.getContentRegionAvailX() - ImGui.calcTextSize("Add Component").x
                        - ImGui.getStyle().getFramePaddingX() * 2f - ImGui.getStyle().getItemSpacingX());
                ImGui.inputTextWithHint("##newComponentType", "Component identifier", componentTypeInput);
                ImGui.sameLine();
                if (ImGui.button("Add Component")) {
                    addSelectedComponent();
                }
                if (selectedComponentType != null && entity.components().containsKey(selectedComponentType)) {
                    ImGui.separator();
                    drawSelectedComponent(entity);
                    if (ImGui.button("Remove Component")) {
                        removeSelectedComponent();
                    }
                }
            }
        }
        ImGui.end();
    }

    /** Typed fields when the schema knows the component (F-049), else the raw JSON payload. */
    private void drawSelectedComponent(EcsSceneDocument.EntityDocument entity) {
        Optional<ComponentSchemaDocument.ComponentTypeSchema> type = componentSchema == null
                ? Optional.empty() : componentSchema.component(selectedComponentType);
        boolean raw = type.isEmpty() || rawJsonComponents.contains(selectedComponentType);
        ImGui.text(selectedComponentType);
        if (type.isPresent()) {
            ImGui.sameLine();
            if (ImGui.smallButton(raw ? "Typed" : "Raw JSON")) {
                if (raw) {
                    rawJsonComponents.remove(selectedComponentType);
                } else {
                    rawJsonComponents.add(selectedComponentType);
                }
            }
            ImGui.setItemTooltip(raw ? "Show the fields with typed widgets" : "Edit the component's JSON text");
        }
        if (!raw) {
            String payload = entity.components().get(selectedComponentType);
            String prefabPayload = componentSchema.prefabComponents(entity.prefab()).get(selectedComponentType);
            try {
                List<TypedFieldEditor.Row> rows = TypedFieldEditor.rows(type.get(), payload, prefabPayload);
                TypedFieldsPanel.Edit edit = TypedFieldsPanel.draw(rows);
                if (edit != null) {
                    applyFieldEdit(entity, edit);
                }
                return;
            } catch (IllegalArgumentException e) {
                ImGui.textColored(WARNING_R, WARNING_G, WARNING_B, 1f, e.getMessage());
            }
        }
        if (ImGui.inputTextMultiline("##componentJson", componentJsonInput, -1f, 220f)) {
            updateSelectedComponentJson();
        }
    }

    private void applyFieldEdit(EcsSceneDocument.EntityDocument entity, TypedFieldsPanel.Edit edit) {
        String type = selectedComponentType;
        String payload = entity.components().get(type);
        try {
            String updatedPayload = edit.removes()
                    ? TypedFieldEditor.reset(payload, edit.field())
                    : TypedFieldEditor.set(payload, edit.field(), edit.valueJson());
            EcsSceneDocument updated = sceneDocument.updateComponent(entity.id(), type, updatedPayload);
            componentJsonInput.set(updated.entity(entity.id()).components().get(type));
            if (edit.removes()) {
                applyEdit(updated, "Reset " + type + "." + edit.field(), null);
            } else {
                applyEdit(updated, "Edit " + type + "." + edit.field(),
                        "field:" + entity.id() + ":" + type + ":" + edit.field());
            }
        } catch (IllegalArgumentException e) {
            sceneProblem = e.getMessage();
        }
    }

    private void drawComponentSchemaStatus() {
        String status;
        if (componentSchema == null) {
            status = isComponentSchemaTaskRunning() ? "Building component schema..." : "No component schema: fields are JSON.";
        } else if (componentSchemaStale) {
            status = "Component schema out of date.";
        } else {
            status = null;
        }
        if (status != null) {
            ImGui.textDisabled(status);
            ImGui.sameLine();
        }
        ImGui.beginDisabled(taskRunner.isRunning());
        if (ImGui.smallButton("Refresh schema")) {
            runComponentSchemaTask();
        }
        ImGui.endDisabled();
        ImGui.setItemTooltip("Rebuilds the component schema (gradlew :demos:<game>:core:componentSchema) after a "
                + "component or prefab changed");
    }

    private boolean isComponentSchemaTaskRunning() {
        return taskRunner.isRunning() && taskRunner.taskVersion() == componentSchemaTaskVersion;
    }

    /**
     * Reads the game's component schema (F-049). When it is missing or older than the game's code or prefabs and
     * {@code buildIfStale}, the schema task runs; the schema is read again when it finishes.
     */
    private void loadComponentSchema(ProjectInspector.GameProject game, boolean buildIfStale) {
        Path file = ComponentSchemaDocument.fileFor(game);
        componentSchemaProblem = null;
        try {
            componentSchemaStale = ComponentSchemaDocument.stale(file, game);
        } catch (IOException e) {
            componentSchemaStale = true;
        }
        if (Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            try {
                componentSchema = ComponentSchemaDocument.read(file);
            } catch (IOException e) {
                componentSchema = null;
                componentSchemaProblem = e.getMessage() + ". Component fields are shown as JSON.";
            }
        } else {
            componentSchema = null;
        }
        if (buildIfStale && componentSchemaStale && !taskRunner.isRunning()) {
            runComponentSchemaTask();
        }
    }

    private void runComponentSchemaTask() {
        if (selectedEcsGame == null || projectInspection == null) {
            return;
        }
        try {
            taskRunner.updateComponentSchema(projectInspection, selectedEcsGame);
            componentSchemaTaskVersion = taskRunner.taskVersion();
        } catch (IOException | IllegalArgumentException | IllegalStateException e) {
            componentSchemaProblem = "Could not build the component schema: " + e.getMessage();
        }
    }

    /** Field problems of the open scene, recomputed only when the scene or schema changed. */
    private List<String> fieldProblems() {
        if (selectedEcsGame == null || componentSchema == null) {
            return List.of();
        }
        if (fieldProblemsDocument != sceneDocument || fieldProblemsSchema != componentSchema) {
            fieldProblems = TypedFieldEditor.problems(componentSchema, sceneDocument);
            fieldProblemsDocument = sceneDocument;
            fieldProblemsSchema = componentSchema;
        }
        return fieldProblems;
    }

    private void drawTaskOutput() {
        if (!taskOutputOpen.get()) {
            return;
        }
        if (ImGui.begin("Task Output", taskOutputOpen)) {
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

    private ProblemSummary collectProblems() {
        List<String> candidates = new ArrayList<>();
        if (workspaceProblem != null) {
            candidates.add("Workspace state error (" + workspaceStore.file() + "): " + workspaceProblem);
        }
        if (projectOpenProblem != null) {
            candidates.add("Project: " + projectOpenProblem);
        }
        if (sceneProblem != null) {
            candidates.add("ECS World: " + sceneProblem);
        }
        if (projectManagementProblem != null) {
            candidates.add("Project management: " + projectManagementProblem);
        }
        if (manifestProblem != null) {
            candidates.add("Asset manifest: " + manifestProblem);
        }
        if (playFlow.problem() != null) {
            candidates.add("Play: " + playFlow.problem());
        }
        if (selectedEcsGame != null && sceneManifestProblem != null) {
            candidates.add("Scene Settings: " + sceneManifestProblem);
        }
        if (selectedEcsGame != null && sceneDocument.settings().problem() != null) {
            candidates.add("Scene Settings: " + sceneDocument.settings().problem());
        }
        if (selectedEcsGame != null && componentSchemaProblem != null) {
            candidates.add("Component schema: " + componentSchemaProblem);
        }
        for (String fieldProblem : fieldProblems()) {
            candidates.add("Component fields: " + fieldProblem);
        }
        if (selectedEcsGame != null) {
            candidates.addAll(sceneView.problems());
        }
        if (mapProblem != null) {
            candidates.add("Map: " + mapProblem);
        }
        for (OpenMap map : openMaps) {
            candidates.addAll(map.panel().problems());
        }
        for (OpenTable table : openTables) {
            candidates.addAll(table.panel().problems());
        }
        if (animationProblem != null) {
            candidates.add("Animation: " + animationProblem);
        }
        for (OpenAnimation animation : openAnimations) {
            candidates.addAll(animation.panel().problems());
        }
        candidates.addAll(gameCreationProblems);
        if (projectInspection != null && !projectInspection.supported()) {
            candidates.addAll(projectInspection.problems());
        }
        return ProblemSummary.collect(candidates);
    }

    private void drawProblems() {
        if (!problemsOpen.get()) {
            return;
        }
        if (ImGui.begin("Problems (" + problems.count() + ")" + PROBLEMS_WINDOW_ID, problemsOpen)) {
            for (String problem : problems.messages()) {
                ImGui.bullet();
                ImGui.sameLine();
                ImGui.textWrapped(problem);
            }
            if (problems.count() == 0) {
                if (projectInspection == null) {
                    ImGui.text("No project open.");
                    ImGui.textDisabled("Project validation is unavailable.");
                } else {
                    ImGui.text("No problems. Project root validated.");
                }
            }
        }
        ImGui.end();
    }

    private void drawStatusBar() {
        ImGuiViewport viewport = ImGui.getMainViewport();
        float height = ImGui.getFrameHeight();
        ImGui.setNextWindowPos(viewport.getWorkPosX(), viewport.getWorkPosY() + viewport.getWorkSizeY() - height);
        ImGui.setNextWindowSize(viewport.getWorkSizeX(), height);
        ImGui.setNextWindowViewport(viewport.getID());
        ImGui.pushStyleVar(ImGuiStyleVar.WindowRounding, 0f);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowBorderSize, 0f);
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 10f, ImGui.getStyle().getFramePaddingY());
        if (ImGui.begin("##EditorStatusBar", STATUS_BAR_FLAGS)) {
            drawSceneState();
            ImGui.sameLine(0f, 24f);
            int count = problems.count();
            if (count == 0) {
                ImGui.textDisabled("0 problems");
            } else {
                ImGui.textColored(WARNING_R, WARNING_G, WARNING_B, 1f,
                        count == 1 ? "1 problem" : count + " problems");
            }
            ImGui.sameLine(0f, 24f);
            ImGui.textDisabled("Task: " + taskRunner.status());
            if (gameLink != null) {
                ImGui.sameLine(0f, 24f);
                String linkStatus = live.status(gameLink.state());
                if (gameLink.connected()) {
                    ImGui.textColored(OK_R, OK_G, OK_B, 1f, linkStatus);
                } else {
                    ImGui.textDisabled(linkStatus);
                }
            }
        }
        ImGui.end();
        ImGui.popStyleVar(3);
    }

    private void updateWindowTitle() {
        String title = selectedEcsGame == null || activeSceneFile == null
                ? BASE_TITLE
                : BASE_TITLE + " - " + selectedEcsGame.name() + "/" + activeSceneFile.getFileName()
                        + (sceneDirty ? " *" : "");
        if (!title.equals(windowTitle)) {
            Gdx.graphics.setTitle(title);
            windowTitle = title;
        }
    }

    private void drawActionConfirmation() {
        if (pendingConfirmation == ConfirmationAction.NONE) {
            return;
        }
        if (!confirmationPopupOpened) {
            ImGui.openPopup("Confirm Editor Action");
            confirmationPopupOpened = true;
        }
        if (!ImGui.beginPopupModal("Confirm Editor Action")) {
            return;
        }

        switch (pendingConfirmation) {
            case DISCARD_SCENE -> {
                ImGui.text("Discard unsaved ECS World changes?");
                ImGui.text("The last saved scene file will remain unchanged.");
                if (ImGui.button("Discard Changes")) {
                    clearEcsWorld();
                    finishConfirmation();
                }
                ImGui.sameLine();
                if (ImGui.button("Keep Open")) {
                    finishConfirmation();
                }
            }
            case DELETE_SCENE -> {
                ImGui.text("Delete the saved ECS scene file? This cannot be undone.");
                ImGui.text(activeSceneFile == null ? "" : activeSceneFile.toString());
                if (sceneDirty) {
                    ImGui.text("Unsaved in-memory edits will also be discarded.");
                }
                if (ImGui.button("Delete Scene")) {
                    deleteActiveScene();
                    finishConfirmation();
                }
                ImGui.sameLine();
                if (ImGui.button("Cancel")) {
                    finishConfirmation();
                }
            }
            case DELETE_PROJECT -> {
                ImGui.text("Move this generated project to the Recycle Bin?");
                ImGui.text("Its generated entries will be removed from settings.gradle.");
                ImGui.text(gamePendingDelete == null ? "" : gamePendingDelete.root().toString());
                if (ImGui.button("Move to Recycle Bin")) {
                    deletePendingProject();
                    finishConfirmation();
                }
                ImGui.sameLine();
                if (ImGui.button("Cancel")) {
                    finishConfirmation();
                }
            }
            case CLOSE_MAP -> {
                MapEditorPanel panel = pendingCloseMap == null ? null : pendingCloseMap.panel();
                ImGui.text("The map has unsaved changes.");
                ImGui.text(panel == null ? "" : panel.file().toString());
                if (panel != null) {
                    for (String warning : panel.saveWarnings(pendingCloseMap.host().gameMaps())) {
                        ImGui.bulletText(warning);
                    }
                }
                if (ImGui.button("Save and Close")) {
                    if (panel != null && panel.save() == null) {
                        closeMap(pendingCloseMap);
                    }
                    finishConfirmation();
                }
                ImGui.sameLine();
                if (ImGui.button("Discard and Close")) {
                    if (pendingCloseMap != null) {
                        closeMap(pendingCloseMap);
                    }
                    finishConfirmation();
                }
                ImGui.sameLine();
                if (ImGui.button("Cancel")) {
                    finishConfirmation();
                }
            }
            case CLOSE_TABLE -> {
                AutotilePanel panel = pendingCloseTable == null ? null : pendingCloseTable.panel();
                ImGui.text("The autotile table has unsaved changes.");
                ImGui.text(panel == null ? "" : panel.file().toString());
                if (ImGui.button("Save and Close")) {
                    if (panel != null && panel.save() == null) {
                        closeTable(pendingCloseTable);
                    }
                    finishConfirmation();
                }
                ImGui.sameLine();
                if (ImGui.button("Discard and Close")) {
                    if (pendingCloseTable != null) {
                        closeTable(pendingCloseTable);
                    }
                    finishConfirmation();
                }
                ImGui.sameLine();
                if (ImGui.button("Cancel")) {
                    finishConfirmation();
                }
            }
            case CLOSE_ANIMATION -> {
                AnimationPanel panel = pendingCloseAnimation == null ? null : pendingCloseAnimation.panel();
                ImGui.text("The animation file has unsaved changes.");
                ImGui.text(panel == null ? "" : panel.file().toString());
                if (ImGui.button("Save and Close")) {
                    if (panel != null && panel.save() == null) {
                        closeAnimation(pendingCloseAnimation);
                    }
                    finishConfirmation();
                }
                ImGui.sameLine();
                if (ImGui.button("Discard and Close")) {
                    if (pendingCloseAnimation != null) {
                        closeAnimation(pendingCloseAnimation);
                    }
                    finishConfirmation();
                }
                ImGui.sameLine();
                if (ImGui.button("Cancel")) {
                    finishConfirmation();
                }
            }
            case EXIT -> {
                if (sceneDirty) {
                    ImGui.text("The ECS World has unsaved changes.");
                    ImGui.text(activeSceneFile == null ? "" : activeSceneFile.toString());
                }
                for (OpenMap map : openMaps) {
                    if (map.panel().dirty()) {
                        ImGui.text("Unsaved map: " + map.panel().file());
                        for (String warning : map.panel().saveWarnings(map.host().gameMaps())) {
                            ImGui.bulletText(warning);
                        }
                    }
                }
                for (OpenTable table : openTables) {
                    if (table.panel().dirty()) {
                        ImGui.text("Unsaved autotile table: " + table.panel().file());
                    }
                }
                for (OpenAnimation animation : openAnimations) {
                    if (animation.panel().dirty()) {
                        ImGui.text("Unsaved animation: " + animation.panel().file());
                    }
                }
                if (ImGui.button("Save and Exit")) {
                    if (sceneDirty) {
                        saveEcsWorld();
                    }
                    for (OpenMap map : openMaps) {
                        if (map.panel().dirty() && !map.panel().readOnly()) {
                            map.panel().save();
                        }
                    }
                    for (OpenTable table : openTables) {
                        if (table.panel().dirty() && !table.panel().readOnly()) {
                            table.panel().save();
                        }
                    }
                    for (OpenAnimation animation : openAnimations) {
                        if (animation.panel().dirty() && !animation.panel().readOnly()) {
                            animation.panel().save();
                        }
                    }
                    finishConfirmation();
                    if (sceneDirty || mapsDirty() || tablesDirty() || animationsDirty()) {
                        exitGuard.saveFailed();
                    } else {
                        exitGuard.saveSucceeded();
                        Gdx.app.exit();
                    }
                }
                ImGui.sameLine();
                if (ImGui.button("Discard and Exit")) {
                    exitGuard.discardConfirmed();
                    finishConfirmation();
                    Gdx.app.exit();
                }
                ImGui.sameLine();
                if (ImGui.button("Cancel")) {
                    exitGuard.cancel();
                    finishConfirmation();
                }
            }
            case NONE -> finishConfirmation();
        }
        ImGui.endPopup();
    }

    private static void applyTheme(ImGuiStyle style) {
        style.setWindowRounding(6f);
        style.setChildRounding(6f);
        style.setPopupRounding(6f);
        style.setFrameRounding(5f);
        style.setGrabRounding(5f);
        style.setScrollbarRounding(6f);
        style.setTabRounding(5f);
        style.setWindowBorderSize(1f);
        style.setFrameBorderSize(1f);
        style.setTabBorderSize(0f);
        style.setWindowPadding(10f, 10f);
        style.setFramePadding(8f, 5f);
        style.setItemSpacing(8f, 6f);

        setColor(style, ImGuiCol.Text, 0xE6E7EA, 1f);
        setColor(style, ImGuiCol.TextDisabled, 0xA3A8B0, 1f);
        setColor(style, ImGuiCol.WindowBg, 0x17191D, 1f);
        setColor(style, ImGuiCol.ChildBg, 0x17191D, 0f);
        setColor(style, ImGuiCol.PopupBg, 0x1A1C20, 0.98f);
        setColor(style, ImGuiCol.Border, 0x262930, 1f);
        setColor(style, ImGuiCol.BorderShadow, 0x000000, 0f);
        setColor(style, ImGuiCol.FrameBg, 0x0F1013, 1f);
        setColor(style, ImGuiCol.FrameBgHovered, 0x1F2227, 1f);
        setColor(style, ImGuiCol.FrameBgActive, 0x22252B, 1f);
        setColor(style, ImGuiCol.TitleBg, 0x131417, 1f);
        setColor(style, ImGuiCol.TitleBgActive, 0x131417, 1f);
        setColor(style, ImGuiCol.TitleBgCollapsed, 0x131417, 1f);
        setColor(style, ImGuiCol.MenuBarBg, 0x0B0C0E, 1f);
        setColor(style, ImGuiCol.ScrollbarBg, 0x131417, 1f);
        setColor(style, ImGuiCol.ScrollbarGrab, 0x30343B, 1f);
        setColor(style, ImGuiCol.ScrollbarGrabHovered, 0x3A3F47, 1f);
        setColor(style, ImGuiCol.ScrollbarGrabActive, 0x5A3520, 1f);
        setColor(style, ImGuiCol.CheckMark, 0xF07A3A, 1f);
        setColor(style, ImGuiCol.SliderGrab, 0xF07A3A, 1f);
        setColor(style, ImGuiCol.SliderGrabActive, 0xFFB089, 1f);
        setColor(style, ImGuiCol.Button, 0x22252B, 1f);
        setColor(style, ImGuiCol.ButtonHovered, 0x2C3037, 1f);
        setColor(style, ImGuiCol.ButtonActive, 0x5A3520, 1f);
        setColor(style, ImGuiCol.Header, 0x2A1C14, 1f);
        setColor(style, ImGuiCol.HeaderHovered, 0x1F2227, 1f);
        setColor(style, ImGuiCol.HeaderActive, 0x3A2418, 1f);
        setColor(style, ImGuiCol.Separator, 0x262930, 1f);
        setColor(style, ImGuiCol.SeparatorHovered, 0xF07A3A, 0.6f);
        setColor(style, ImGuiCol.SeparatorActive, 0xF07A3A, 1f);
        setColor(style, ImGuiCol.ResizeGrip, 0x30343B, 0.5f);
        setColor(style, ImGuiCol.ResizeGripHovered, 0xF07A3A, 0.6f);
        setColor(style, ImGuiCol.ResizeGripActive, 0xF07A3A, 1f);
        setColor(style, ImGuiCol.Tab, 0x131417, 1f);
        setColor(style, ImGuiCol.TabHovered, 0x2A1C14, 1f);
        setColor(style, ImGuiCol.TabSelected, 0x17191D, 1f);
        setColor(style, ImGuiCol.TabSelectedOverline, 0xF07A3A, 1f);
        setColor(style, ImGuiCol.TabDimmed, 0x131417, 1f);
        setColor(style, ImGuiCol.TabDimmedSelected, 0x17191D, 1f);
        setColor(style, ImGuiCol.TabDimmedSelectedOverline, 0x5A3520, 1f);
        setColor(style, ImGuiCol.DockingPreview, 0xF07A3A, 0.5f);
        setColor(style, ImGuiCol.DockingEmptyBg, 0x0F1013, 1f);
        setColor(style, ImGuiCol.TableHeaderBg, 0x1F2227, 1f);
        setColor(style, ImGuiCol.TableBorderStrong, 0x30343B, 1f);
        setColor(style, ImGuiCol.TableBorderLight, 0x22252B, 1f);
        setColor(style, ImGuiCol.TableRowBg, 0x000000, 0f);
        setColor(style, ImGuiCol.TableRowBgAlt, 0x1B1D22, 1f);
        setColor(style, ImGuiCol.TextSelectedBg, 0xF07A3A, 0.35f);
        setColor(style, ImGuiCol.ModalWindowDimBg, 0x000000, 0.55f);
    }

    private static void setColor(ImGuiStyle style, int color, int rgb, float alpha) {
        style.setColor(color, ((rgb >> 16) & 0xFF) / 255f, ((rgb >> 8) & 0xFF) / 255f, (rgb & 0xFF) / 255f, alpha);
    }

    private void requestCloseScene() {
        if (selectedEcsGame == null) {
            return;
        }
        if (sceneDirty) {
            openConfirmation(ConfirmationAction.DISCARD_SCENE);
        } else {
            clearEcsWorld();
        }
    }

    private void requestDeleteScene() {
        if (activeSceneFile == null || !sceneFileExists) {
            return;
        }
        openConfirmation(ConfirmationAction.DELETE_SCENE);
    }

    private void requestDeleteProject(ProjectInspector.GameProject game) {
        projectManagementProblem = null;
        if (taskRunner.isRunning()) {
            projectManagementProblem = "Stop the active Gradle task before deleting a project.";
            return;
        }
        if (selectedEcsGame != null && selectedEcsGame.root().equals(game.root())) {
            projectManagementProblem = sceneDirty
                    ? "Close or save the dirty ECS World before deleting this project."
                    : "Close the ECS World before deleting this project.";
            return;
        }
        gamePendingDelete = game;
        openConfirmation(ConfirmationAction.DELETE_PROJECT);
    }

    private void openConfirmation(ConfirmationAction action) {
        pendingConfirmation = action;
        confirmationPopupOpened = false;
    }

    private void finishConfirmation() {
        ImGui.closeCurrentPopup();
        pendingConfirmation = ConfirmationAction.NONE;
        gamePendingDelete = null;
        pendingCloseMap = null;
        confirmationPopupOpened = false;
    }

    private void deleteActiveScene() {
        if (activeSceneFile == null) {
            return;
        }
        try {
            ecsSceneStore.delete(activeSceneFile);
            clearEcsWorld();
        } catch (IOException e) {
            sceneProblem = "Could not delete " + activeSceneFile + ": " + e.getMessage();
        }
    }

    private void deletePendingProject() {
        if (gamePendingDelete == null || projectInspection == null) {
            return;
        }
        ProjectInspector.GameProject game = gamePendingDelete;
        Path repositoryRoot = projectInspection.root();
        try {
            generatedGameProjectManager.delete(projectInspection, game);
        } catch (IOException | IllegalArgumentException e) {
            projectManagementProblem = describeProjectFailure(e);
            return;
        }
        closeMapsOf(game);
        if (selectedEcsGame != null && selectedEcsGame.root().equals(game.root())) {
            clearEcsWorld();
        }
        try {
            projectInspection = projectInspector.inspect(repositoryRoot);
        } catch (IOException e) {
            projectManagementProblem = "Project moved to the Recycle Bin, but game discovery failed: "
                    + e.getMessage();
        }
    }

    private String describeProjectFailure(Exception failure) {
        StringBuilder message = new StringBuilder(failure.getMessage());
        for (Throwable suppressed : failure.getSuppressed()) {
            message.append(" Settings rollback also failed: ").append(suppressed.getMessage());
        }
        return message.toString();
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

    private void openEcsWorld(ProjectInspector.GameProject game) {
        Path sceneFile = EcsSceneDocumentStore.fileFor(game);
        if (sceneDirty) {
            sceneProblem = sceneFile.equals(activeSceneFile)
                    ? "Save the current ECS World before reloading it."
                    : "Save the current ECS World before switching games.";
            return;
        }
        try {
            EcsSceneDocument loaded = ecsSceneStore.load(sceneFile);
            selectedEcsGame = game;
            activeSceneFile = sceneFile;
            loadSceneManifest(game);
            loadComponentSchema(game, true);
            sceneView.open(GameManifest.assetsDirFor(game), previewResolutionFor(game));
            sceneDocument = loaded;
            history = new SceneHistory(loaded, SceneHistory.Selection.NONE);
            sceneFileExists = Files.isRegularFile(sceneFile, LinkOption.NOFOLLOW_LINKS);
            selectedEntityId = null;
            selectedComponentType = null;
            sceneDirty = false;
            sceneProblem = null;
            entityFilterInput.set("");
            worldOpen.set(true);
            focusWorldRequested = true;
        } catch (IOException e) {
            if (sceneFile.equals(activeSceneFile)) {
                clearEcsWorld();
            }
            sceneProblem = "Could not open " + sceneFile + ": " + e.getMessage();
        }
    }

    private void saveEcsWorld() {
        if (activeSceneFile == null) {
            return;
        }
        if (sceneSaveBlocked()) {
            sceneProblem = "Built-in demos are never saved; the scene was not saved.";
            return;
        }
        boolean created = !sceneFileExists;
        try {
            ecsSceneStore.save(activeSceneFile, sceneDocument);
            history.markSaved(sceneDocument);
            sceneDirty = false;
            sceneFileExists = true;
            sceneProblem = null;
        } catch (IOException e) {
            sceneProblem = "Could not save " + activeSceneFile + ": " + e.getMessage();
            return;
        }
        if (created) {
            updateManifestForScene();
        }
    }

    /** A new scene file needs a manifest entry ({@code scene.main}) before the game can load it (F-045). */
    private void updateManifestForScene() {
        manifestProblem = null;
        try {
            taskRunner.updateManifest(projectInspection, selectedEcsGame);
            manifestTaskVersion = taskRunner.taskVersion();
        } catch (IOException | IllegalArgumentException | IllegalStateException e) {
            manifestProblem = "The scene was saved, but the manifest was not updated (" + e.getMessage()
                    + "). Run: gradlew assetManifest -Pgame=" + selectedEcsGame.name();
        }
    }

    /** Built-in demos can be edited, but their scene is never saved (and creates no files). */
    private boolean sceneSaveBlocked() {
        return selectedEcsGame != null && selectedEcsGame.builtInDemo();
    }

    /** A tab title's state: read-only, or a built-in demo (edited or not). */
    static String tabState(boolean readOnly, String saveBlockedReason, boolean edited) {
        if (readOnly) {
            return " (read-only)";
        }
        if (saveBlockedReason != null) {
            return edited ? " (demo, not saved)" : " (demo)";
        }
        return "";
    }

    private void addSceneEntity() {
        EcsSceneDocument updated = sceneDocument.addEntity();
        selectedEntityId = updated.entities().get(updated.entities().size() - 1).id();
        selectedComponentType = null;
        entityNameInput.set("Entity");
        entityTagsInput.set("");
        entityPrefabInput.set("");
        entityPosition[0] = 0f;
        entityPosition[1] = 0f;
        componentTypeInput.set("");
        componentJsonInput.set("");
        applyEdit(updated, "Add Entity", null);
    }

    private void clearEcsWorld() {
        selectedEcsGame = null;
        activeSceneFile = null;
        sceneDocument = EcsSceneDocument.empty();
        history = new SceneHistory(sceneDocument, SceneHistory.Selection.NONE);
        selectedEntityId = null;
        selectedComponentType = null;
        sceneDirty = false;
        sceneFileExists = false;
        sceneProblem = null;
        componentSchema = null;
        componentSchemaProblem = null;
        componentSchemaStale = false;
        sceneView.close();
    }

    private void removeSelectedEntity() {
        if (selectedEntityId == null) {
            return;
        }
        EcsSceneDocument updated = sceneDocument.removeEntity(selectedEntityId);
        selectedEntityId = null;
        selectedComponentType = null;
        applyEdit(updated, "Remove Entity", null);
    }

    private void selectEntity(String entityId) {
        selectedEntityId = entityId;
        EcsSceneDocument.EntityDocument entity = sceneDocument.entity(entityId);
        entityNameInput.set(entity.name());
        entityTagsInput.set(String.join(", ", entity.tags()));
        entityPrefabInput.set(entity.prefab() == null ? "" : entity.prefab());
        entityPosition[0] = entity.x();
        entityPosition[1] = entity.y();
        selectedComponentType = entity.components().keySet().stream().findFirst().orElse(null);
        componentJsonInput.set(selectedComponentType == null
                ? ""
                : entity.components().get(selectedComponentType));
        sceneProblem = null;
        history.select(new SceneHistory.Selection(selectedEntityId, selectedComponentType));
    }

    private void selectComponent(String componentType) {
        selectedComponentType = componentType;
        EcsSceneDocument.EntityDocument entity = sceneDocument.entity(selectedEntityId);
        componentJsonInput.set(entity.components().get(componentType));
        sceneProblem = null;
        history.select(new SceneHistory.Selection(selectedEntityId, selectedComponentType));
    }

    private void updateSelectedEntityMetadata(String label, String keyPrefix) {
        if (selectedEntityId == null) {
            return;
        }
        List<String> tags = List.of(entityTagsInput.get().split(",", -1)).stream()
                .map(String::trim)
                .filter(tag -> !tag.isEmpty())
                .toList();
        try {
            EcsSceneDocument updated = sceneDocument.updateEntity(selectedEntityId, entityNameInput.get(), tags);
            applyEdit(updated, label, keyPrefix + selectedEntityId);
        } catch (IllegalArgumentException e) {
            sceneProblem = e.getMessage();
        }
    }

    private void updateSelectedEntityPlacement(String label, String keyPrefix) {
        if (selectedEntityId == null) {
            return;
        }
        try {
            applyEdit(sceneDocument.updatePlacement(selectedEntityId, entityPrefabInput.get(),
                    entityPosition[0], entityPosition[1]), label, keyPrefix + selectedEntityId);
        } catch (IllegalArgumentException e) {
            sceneProblem = e.getMessage();
        }
    }

    private void addSelectedComponent() {
        if (selectedEntityId == null) {
            return;
        }
        try {
            EcsSceneDocument updated = sceneDocument.addComponent(selectedEntityId, componentTypeInput.get());
            selectedComponentType = componentTypeInput.get().trim();
            componentJsonInput.set("{}");
            componentTypeInput.set("");
            applyEdit(updated, "Add " + selectedComponentType, null);
        } catch (IllegalArgumentException e) {
            sceneProblem = e.getMessage();
        }
    }

    private void updateSelectedComponentJson() {
        if (selectedEntityId == null || selectedComponentType == null) {
            return;
        }
        try {
            EcsSceneDocument updated = sceneDocument.updateComponent(
                    selectedEntityId, selectedComponentType, componentJsonInput.get());
            applyEdit(updated, "Edit " + selectedComponentType + " JSON",
                    "component:" + selectedEntityId + ":" + selectedComponentType);
        } catch (IllegalArgumentException e) {
            sceneProblem = e.getMessage();
        }
    }

    private void removeSelectedComponent() {
        if (selectedEntityId == null || selectedComponentType == null) {
            return;
        }
        try {
            String removed = selectedComponentType;
            EcsSceneDocument updated = sceneDocument.removeComponent(selectedEntityId, selectedComponentType);
            EcsSceneDocument.EntityDocument entity = updated.entity(selectedEntityId);
            selectedComponentType = entity.components().keySet().stream().findFirst().orElse(null);
            componentJsonInput.set(selectedComponentType == null
                    ? ""
                    : entity.components().get(selectedComponentType));
            applyEdit(updated, "Remove " + removed, null);
        } catch (IllegalArgumentException e) {
            sceneProblem = e.getMessage();
        }
    }

    /** Every scene edit goes through here (F-048): it becomes an undo step (merged by key while typing). */
    private void applyEdit(EcsSceneDocument updated, String label, String mergeKey) {
        history.record(updated, new SceneHistory.Selection(selectedEntityId, selectedComponentType), label, mergeKey);
        sceneDocument = updated;
        sceneDirty = !sceneSaveBlocked() && history.dirty(sceneDocument);
        sceneProblem = null;
    }

    private void undo() {
        if (history.canUndo()) {
            restore(history.undo());
        }
    }

    private void redo() {
        if (history.canRedo()) {
            restore(history.redo());
        }
    }

    /** Shows a state from the history: the document, its selection and the Inspector's fields. */
    private void restore(SceneHistory.Step step) {
        sceneDocument = step.document();
        sceneDirty = !sceneSaveBlocked() && history.dirty(sceneDocument);
        sceneProblem = null;
        SceneHistory.Selection selection = step.selection();
        if (selection.entityId() != null && sceneDocument.entity(selection.entityId()) != null) {
            selectEntity(selection.entityId());
            String component = selection.componentType();
            if (component != null && sceneDocument.entity(selection.entityId()).components().containsKey(component)) {
                selectComponent(component);
            }
        } else {
            selectedEntityId = null;
            selectedComponentType = null;
            componentJsonInput.set("");
        }
        history.select(new SceneHistory.Selection(selectedEntityId, selectedComponentType));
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
        if (taskVersion == manifestTaskVersion && exitCode != 0) {
            manifestProblem = "assetManifest failed (exit code " + exitCode + "); see Task Output. The scene "
                    + "file was saved; fix the problem and run: gradlew assetManifest -Pgame=<game>";
        }
        if (taskVersion == componentSchemaTaskVersion && selectedEcsGame != null) {
            if (exitCode == 0) {
                loadComponentSchema(selectedEcsGame, false);
            } else {
                componentSchemaProblem = "componentSchema failed (exit code " + exitCode + "); see Task Output. "
                        + "Component fields are shown as JSON.";
            }
        }
        if (exitCode != 0 || projectInspection == null || !projectInspection.supported()) {
            return;
        }
        if (selectedEcsGame != null) {
            loadSceneManifest(selectedEcsGame);   // a task may have added manifest entries (F-046 combos)
        }
        refreshAnimationsAfterTask(taskVersion);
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
        root = root.toAbsolutePath().normalize();
        if (sceneDirty && selectedEcsGame != null
                && !root.equals(selectedEcsGame.root().getParent().getParent())) {
            sceneProblem = "Save the current ECS World before switching projects.";
            projectOpenProblem = "The open project was not changed because the ECS World has unsaved edits.";
            return;
        }

        boolean switchingRepository = projectInspection == null || !root.equals(projectInspection.root());
        projectInspection = null;
        try {
            projectInspection = projectInspector.inspect(root);
        } catch (IOException | SecurityException e) {
            projectOpenProblem = "Could not open " + root + ": " + e.getMessage();
            return;
        }
        if (!projectInspection.supported()) {
            return;
        }
        if (switchingRepository) {
            clearEcsWorld();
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
            sceneView.dispose();
            for (OpenMap map : openMaps) {
                map.panel().dispose();
            }
            openMaps.clear();
            for (OpenTable table : openTables) {
                table.panel().dispose();
            }
            openTables.clear();
            for (OpenAnimation animation : openAnimations) {
                animation.panel().dispose();
            }
            openAnimations.clear();
            for (AnimationAssets assets : animationAssets.values()) {
                assets.dispose();
            }
            animationAssets.clear();
            newTilesetDialog.dispose();
            closeLink();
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
