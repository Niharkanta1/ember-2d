package dev.ember2d.editor.app;

import com.badlogic.gdx.ApplicationListener;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Graphics;
import com.badlogic.gdx.graphics.GL20;
import dev.ember2d.core.Log;
import dev.ember2d.editor.animation.AnimationAssets;
import dev.ember2d.editor.animation.AnimationFiles;
import dev.ember2d.editor.animation.AnimationPanel;
import dev.ember2d.editor.material.MaterialPanel;
import dev.ember2d.editor.particles.ParticlePanel;
import dev.ember2d.editor.particles.ParticlePresets;
import dev.ember2d.editor.material.MaterialTemplates;
import dev.ember2d.editor.material.NewMaterialDialog;
import dev.ember2d.editor.animation.MakeClipsDialog;
import dev.ember2d.editor.animation.NewAnimationDialog;
import dev.ember2d.editor.autotile.AutotileFiles;
import dev.ember2d.editor.autotile.AutotilePanel;
import dev.ember2d.editor.autotile.NewAutotileTableDialog;
import dev.ember2d.editor.input.InputPanel;
import dev.ember2d.editor.levelgen.Bake;
import dev.ember2d.editor.levelgen.GameSteps;
import dev.ember2d.editor.levelgen.GraphDocument;
import dev.ember2d.editor.levelgen.GraphTemplates;
import dev.ember2d.editor.levelgen.LevelGraphPanel;
import dev.ember2d.editor.levelgen.PinnedLevelSession;
import dev.ember2d.editor.levelgen.PlaySeed;
import dev.ember2d.editor.levelgen.RoomSetDocument;
import dev.ember2d.editor.levelgen.RoomSetPanel;
import dev.ember2d.editor.levelgen.WorldPanel;
import dev.ember2d.editor.map.MapEditorPanel;
import dev.ember2d.editor.map.MapFiles;
import dev.ember2d.editor.map.NewMapDialog;
import dev.ember2d.editor.map.NewTilesetDialog;
import dev.ember2d.editor.play.AndroidPlay;
import dev.ember2d.editor.play.AndroidTools;
import dev.ember2d.editor.play.DemoPlayCopy;
import dev.ember2d.editor.play.GameViewChannel;
import dev.ember2d.editor.play.GameViewPanel;
import dev.ember2d.editor.play.PlaySettings;
import dev.ember2d.editor.play.PlayTargets;
import dev.ember2d.editor.play.GameLink;
import dev.ember2d.editor.play.LinkMessage;
import dev.ember2d.editor.play.LinkProtocol;
import dev.ember2d.editor.play.LiveSession;
import dev.ember2d.editor.play.SystemPipelinePanel;
import dev.ember2d.editor.play.PlayFlow;
import dev.ember2d.editor.assets.AssetIndex;
import dev.ember2d.editor.assets.AssetItem;
import dev.ember2d.editor.assets.AssetRef;
import dev.ember2d.editor.assets.AssetReferenceIndex;
import dev.ember2d.editor.audio.AudioItem;
import dev.ember2d.editor.audio.AudioPanel;
import dev.ember2d.editor.audio.AudioPlayer;
import dev.ember2d.editor.assets.AssetRename;
import dev.ember2d.editor.assets.Opener;
import dev.ember2d.editor.assets.AssetsPanel;
import dev.ember2d.editor.health.ProjectHealth;
import dev.ember2d.editor.health.ProjectHealthPanel;
import dev.ember2d.editor.release.BuildPanel;
import dev.ember2d.editor.release.ReleaseTarget;
import dev.ember2d.editor.prefab.PrefabPanel;
import dev.ember2d.editor.prefab.PrefabReferences;
import dev.ember2d.editor.prefab.PrefabStore;
import dev.ember2d.editor.log.EditorLog;
import dev.ember2d.editor.log.FrameGuard;
import dev.ember2d.editor.log.ProblemLog;
import dev.ember2d.editor.project.GameManifest;
import dev.ember2d.editor.project.GeneratedGameProjectManager;
import dev.ember2d.editor.scene.SceneFiles;
import dev.ember2d.editor.project.GradleTaskRunner;
import dev.ember2d.editor.project.PreviewResolution;
import dev.ember2d.editor.project.GameTags;
import dev.ember2d.editor.project.ProjectInspector;
import dev.ember2d.editor.project.WorkspaceStore;
import dev.ember2d.editor.scene.ComponentSchemaDocument;
import dev.ember2d.editor.scene.EcsSceneDocument;
import dev.ember2d.editor.scene.EcsSceneDocumentStore;
import dev.ember2d.editor.scene.EntityFilter;
import dev.ember2d.editor.scene.SceneHistory;
import dev.ember2d.editor.scene.SceneSettingsDocument;
import dev.ember2d.editor.lighting.LightGizmos;
import dev.ember2d.editor.lighting.LightingPanel;
import dev.ember2d.editor.lighting.LightingPreview;
import dev.ember2d.editor.lighting.SceneLightingSection;
import dev.ember2d.editor.scene.TypedFieldEditor;
import dev.ember2d.editor.scene.TypedFieldsPanel;
import dev.ember2d.editor.sceneview.MapLayers;
import dev.ember2d.editor.sceneview.SceneViewPanel;
import dev.ember2d.editor.ui.Fonts;
import dev.ember2d.editor.ui.Icons;
import dev.ember2d.editor.ui.Theme;
import dev.ember2d.editor.ui.Toolbar;
import dev.ember2d.editor.uilayout.UiLayoutPanel;
import dev.ember2d.editor.uilayout.UiLayoutTemplates;
import dev.ember2d.tools.newgame.NewGame;
import imgui.ImGui;
import imgui.ImGuiIO;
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
import java.io.UncheckedIOException;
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
    private static final String WORKSPACE_WINDOW = "###Workspace";
    private static final String WORLD_WINDOW = "###World";
    private static final String SCENE_VIEW_WINDOW = "###Scene View";
    private static final String PREFABS_WINDOW = "###Prefabs";
    private static final String PREFAB_PREVIEW_WINDOW = "###Prefab Preview";
    private static final String ASSETS_WINDOW = "###Assets";
    private static final String ASSET_PREVIEW_WINDOW = "###Asset Preview";
    private static final String HEALTH_WINDOW_ID = "###ProjectHealth";
    private static final String LIGHTING_WINDOW_ID = "###Lighting";
    private static final String AUDIO_WINDOW = "###Audio";
    private static final String BUILD_WINDOW = "###Build";
    private static final String SCENE_WINDOW = "###Scene";
    private static final String INSPECTOR_WINDOW = "###Inspector";
    private static final String TASK_OUTPUT_WINDOW = "###Task Output";
    private static final String PIPELINE_WINDOW = "###" + SystemPipelinePanel.WINDOW;
    private static final String PROBLEMS_WINDOW_ID = "###Problems";
    private static final int HOST_WINDOW_FLAGS = ImGuiWindowFlags.NoDecoration | ImGuiWindowFlags.NoDocking
            | ImGuiWindowFlags.NoMove | ImGuiWindowFlags.NoSavedSettings
            | ImGuiWindowFlags.NoBringToFrontOnFocus | ImGuiWindowFlags.NoNavFocus;
    private static final int STATUS_BAR_FLAGS = ImGuiWindowFlags.NoDecoration | ImGuiWindowFlags.NoDocking
            | ImGuiWindowFlags.NoMove | ImGuiWindowFlags.NoSavedSettings | ImGuiWindowFlags.NoScrollbar
            | ImGuiWindowFlags.NoNavFocus;
    /** F-051: live Inspector refresh rate (the link allows at most 10 Hz) and the Live list refresh period. */
    private static final int LIVE_SNAPSHOT_HZ = 10;
    private static final long LIVE_ENTITIES_PERIOD_NANOS = 1_000_000_000L;

    private static final Log LOG = Log.get("editor");
    private static final Log PROJECT_LOG = Log.get("editor.project");
    private static final Log SCENE_LOG = Log.get("editor.scene");
    private static final Log PLAY_LOG = Log.get("editor.play");
    private static final Log LINK_LOG = Log.get("editor.link");

    private final ImGuiImplGlfw glfw = new ImGuiImplGlfw();
    /** F-069: the session log (null when it could not be opened), the frame guard and the Problems log. */
    private final EditorLog editorLog;
    private final String logProblem;
    private final FrameGuard frameGuard = new FrameGuard();
    private final ProblemLog problemLog = new ProblemLog();
    private final FrameGuard.Actions frameGuardActions = new FrameGuard.Actions() {
        @Override
        public void openLogFolder() {
            revealLog();
        }

        @Override
        public void saveAllAndExit() {
            saveAllDocuments();
            if (sceneDirty || mapsDirty() || tablesDirty() || animationsDirty() || materialsDirty() || particlesDirty()
                    || uiLayoutsDirty() || inputsDirty() || roomSetsDirty() || worldsDirty() || levelGraphsDirty()
                    || prefabsDirty()) {
                LOG.warn("Save All and Exit: some documents could not be saved; the editor stays open");
            } else {
                exitGuard.saveSucceeded();
                Gdx.app.exit();
            }
        }
    };
    private final ImGuiImplGl3 gl3 = new ImGuiImplGl3();
    private final WorkspaceStore workspaceStore = new WorkspaceStore(WorkspaceStore.defaultFile());
    private final ProjectInspector projectInspector = new ProjectInspector();
    private final GradleTaskRunner taskRunner = new GradleTaskRunner();
    private final GeneratedGameProjectManager generatedGameProjectManager = new GeneratedGameProjectManager();
    private final EcsSceneDocumentStore ecsSceneStore = new EcsSceneDocumentStore();
    private final ImString projectRootInput = new ImString(System.getProperty("user.dir", "."), 2048);
    // ---- Games list: tags and filter ----
    private final GamesPanel gamesPanel = new GamesPanel(GameTags.defaultFile(workspaceStore), new GamesPanel.Host() {
        @Override
        public boolean busy() {
            return taskRunner.isRunning();
        }

        @Override
        public boolean isOpen(ProjectInspector.GameProject game) {
            return selectedEcsGame != null && selectedEcsGame.root().equals(game.root());
        }

        @Override
        public void run(ProjectInspector.GameProject game) {
            runDesktopGame(game);
        }

        @Override
        public void openWorld(ProjectInspector.GameProject game) {
            openEcsWorld(game);
        }

        @Override
        public void delete(ProjectInspector.GameProject game) {
            requestDeleteProject(game);
        }
    });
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
    private final SceneLightingSection sceneLightingSection = new SceneLightingSection();   // F-060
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
        public void edit(EcsSceneDocument updated, String label, String mergeKey) {
            leaveLive();
            applyEdit(updated, label, mergeKey);
            // F-060: a gizmo drag changed a component; the Inspector's JSON shows the new values
            EcsSceneDocument.EntityDocument entity = selectedEntityId == null ? null
                    : sceneDocument.entity(selectedEntityId);
            if (entity != null && selectedComponentType != null
                    && entity.components().containsKey(selectedComponentType)) {
                selectComponent(selectedComponentType);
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
                LOG.warn(workspaceProblem, e);
            }
        }
    };
    // ---- F-053: Prefabs ----
    private final ImBoolean prefabsOpen = new ImBoolean(true);
    private final ImBoolean prefabPreviewOpen = new ImBoolean(false);
    private final SceneViewPanel prefabPreview = new SceneViewPanel();
    private PrefabPanel prefabs;
    private boolean inspectPrefab;     // the Inspector shows the selected prefab instead of the entity
    private boolean prefabActive;      // Ctrl+S and undo go to the prefab
    private boolean prefabTasksPending;
    private boolean prefabManifestPending;
    private boolean prefabTasksWaiting;
    // ---- F-054: Assets ----
    private final ImBoolean assetsOpen = new ImBoolean(true);
    private final ImBoolean assetPreviewOpen = new ImBoolean(false);
    private AssetsPanel assetBrowser;
    private String shownAssetSelection;
    private String assetDropProblem;
    // ---- F-055: references and Project Health ----
    private final ImBoolean healthOpen = new ImBoolean(true);
    // F-060: the Lighting panel and the Scene View's lighting state last written to workspace.json
    private final ImBoolean lightingPanelOpen = new ImBoolean(true);
    private final ImBoolean audioOpen = new ImBoolean(false);   // F-064
    private boolean audioFocusPending;
    private final ImBoolean buildOpen = new ImBoolean(false);   // F-066
    private boolean buildFocusPending;
    private final BuildPanel buildPanel = new BuildPanel();
    private final BuildPanel.Host buildHost = new BuildPanel.Host() {
        @Override
        public Path repoRoot() {
            return projectInspection == null || !projectInspection.supported() ? null : projectInspection.root();
        }

        @Override
        public ProjectInspector.GameProject game() {
            return selectedEcsGame;
        }

        @Override
        public int healthErrors() {
            return health == null ? 0 : (int) health.items().stream()
                    .filter(i -> ProjectHealth.isProblem(i, null)).count();
        }

        @Override
        public int unsavedDocuments() {
            return dirtyDocuments();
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
        public List<String> taskOutput() {
            return taskRunner.outputLines();
        }

        @Override
        public void cancelTask() {
            taskRunner.cancel();
        }

        @Override
        public long startBuild(ReleaseTarget target) throws IOException {
            taskRunner.runRelease(projectInspection, selectedEcsGame, target.gameTask());
            taskOutputOpen.set(true);
            return taskRunner.taskVersion();
        }

        @Override
        public String reveal(Path folder) {
            return AnimationFiles.reveal(folder);
        }
    };
    private final AudioPanel audioPanel = new AudioPanel(new AudioPlayer());
    private final AudioPanel.Host audioHost = new AudioPanel.Host() {
        @Override
        public Path gameRoot() {
            return selectedEcsGame == null || assetBrowser == null ? null : selectedEcsGame.root();
        }

        @Override
        public AssetIndex assets() {
            return assetBrowser == null ? null : assetBrowser.assets();
        }

        @Override
        public AssetReferenceIndex references() {
            return assetBrowser == null ? null : assetBrowser.references();
        }

        @Override
        public void drawAssetUses(List<AssetRef> uses) {
            for (int i = 0; i < uses.size(); i++) {
                AssetRef r = uses.get(i);
                if (ImGui.selectable(r.location() + "##audioUser" + i)) {
                    openUser(r.opener());
                }
            }
        }
    };
    private final LightingPanel lightingPanel = new LightingPanel();
    private WorkspaceStore.SceneViewLighting savedSceneViewLighting;
    private ProjectHealthPanel health;
    private int lastDirtyDocuments;
    private final ProjectHealthPanel.Host healthHost = new ProjectHealthPanel.Host() {
        @Override
        public void open(Opener opener) {
            openUser(opener);
        }

        @Override
        public void refresh() {
            if (assetBrowser != null) {
                assetBrowser.refreshQuietly();
            }
        }
    };
    private final AssetsPanel.Host assetsHost = new AssetsPanel.Host() {
        @Override
        public void open(AssetItem item, AssetsPanel.OpenTarget target) {
            openAsset(item, target);
        }

        @Override
        public boolean tasksBusy() {
            return taskRunner.isRunning();
        }

        @Override
        public void updateManifest() {
            runAssetManifest(selectedEcsGame);
        }

        @Override
        public void openUser(Opener opener) {
            EditorApplication.this.openUser(opener);
        }

        @Override
        public String renameBlocked(AssetItem item) {
            return renameBlockedReason(item);
        }

        @Override
        public void renamed(AssetRename.Plan plan, AssetRename.Result result) {
            afterRename(result);
        }

        @Override
        public void showAssets() {
            assetsOpen.set(true);
            assetPreviewOpen.set(true);
            ImGui.setWindowFocus(ASSET_PREVIEW_WINDOW);
        }
    };
    private final SceneViewPanel.Host prefabPreviewHost = new SceneViewPanel.Host() {
        @Override
        public void select(String entityId) {
        }

        @Override
        public void move(String entityId, float x, float y) {
        }

        @Override
        public void resolutionChanged(PreviewResolution resolution) {
        }
    };
    private final PrefabPanel.Host prefabHost = new PrefabPanel.Host() {
        @Override
        public ComponentSchemaDocument schema() {
            return componentSchema;
        }

        @Override
        public void prefabFilesChanged(boolean manifest) {
            prefabTasksPending = true;
            prefabManifestPending |= manifest;
            runPrefabTasks();
        }

        @Override
        public int renameInOpenScene(String from, String to) {
            int count = (int) sceneDocument.entities().stream().filter(e -> from.equals(e.prefab())).count();
            if (count > 0) {
                applyEdit(PrefabReferences.rename(sceneDocument, from, to), "Rename Prefab " + from, null);
                EcsSceneDocument.EntityDocument entity = sceneDocument.entity(selectedEntityId);
                if (entity != null) {
                    entityPrefabInput.set(entity.prefab() == null ? "" : entity.prefab());
                }
            }
            return count;
        }

        @Override
        public Path openSceneFile() {
            return activeSceneFile;
        }

        @Override
        public void inspect() {
            leaveLive();
            inspectPrefab = true;
            prefabActive = true;
            inspectorOpen.set(true);
        }
    };

    // ---- F-056: Map tabs ----
    /** A Map tab; {@code pinned} is set when it edits a pinned level's working map (F-076). */
    private record OpenMap(MapEditorPanel panel, ProjectInspector.GameProject game, MapEditorPanel.Host host,
                           PinnedLevelSession pinned) {
        OpenMap(MapEditorPanel panel, ProjectInspector.GameProject game, MapEditorPanel.Host host) {
            this(panel, game, host, null);
        }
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
    // ---- F-059: Material tabs ----
    private record OpenMaterial(MaterialPanel panel, ProjectInspector.GameProject game, MaterialPanel.Host host) {
    }

    private final List<OpenMaterial> openMaterials = new ArrayList<>();
    private final NewMaterialDialog newMaterialDialog = new NewMaterialDialog();
    private final java.util.Map<Path, GameManifest> materialManifests = new java.util.HashMap<>();
    private OpenMaterial activeMaterial;
    private OpenMaterial pendingCloseMaterial;
    private ProjectInspector.GameProject newMaterialGame;
    private OpenMaterial screenshotMaterial;
    // ---- F-061: Particle tabs ----
    private record OpenParticle(ParticlePanel panel, ProjectInspector.GameProject game, ParticlePanel.Host host) {
    }

    private final List<OpenParticle> openParticles = new ArrayList<>();
    private OpenParticle activeParticle;
    private OpenParticle pendingCloseParticle;
    private OpenParticle screenshotParticle;
    private ProjectInspector.GameProject newParticleGame;
    private final imgui.type.ImInt newParticlePreset = new imgui.type.ImInt();
    private final ImString newParticleName = new ImString(64);
    private String newParticleProblem;
    // ---- F-062: UI Layout tabs ----
    private record OpenUiLayout(UiLayoutPanel panel, ProjectInspector.GameProject game, UiLayoutPanel.Host host) {
    }

    private final List<OpenUiLayout> openUiLayouts = new ArrayList<>();
    private OpenUiLayout activeUiLayout;
    private OpenUiLayout pendingCloseUiLayout;
    private OpenUiLayout screenshotUiLayout;
    private ProjectInspector.GameProject newUiLayoutGame;
    private final imgui.type.ImInt newUiLayoutTemplate = new imgui.type.ImInt(1);
    private final ImString newUiLayoutName = new ImString(64);
    private String newUiLayoutProblem;
    // ---- F-063: Input tabs (one per game) ----
    private record OpenInput(InputPanel panel, ProjectInspector.GameProject game, InputPanel.Host host) {
    }

    private final List<OpenInput> openInputs = new ArrayList<>();
    private OpenInput activeInput;
    private OpenInput pendingCloseInput;

    /** F-074: Room Set tabs for {@code *.rooms.json}. */
    private record OpenRoomSet(RoomSetPanel panel, ProjectInspector.GameProject game) {
    }

    private final List<OpenRoomSet> openRoomSets = new ArrayList<>();
    /** The Room Set tab with the keyboard focus this frame (Ctrl+S, Ctrl+Z go to it), or null. */
    private OpenRoomSet activeRoomSet;
    private OpenRoomSet pendingCloseRoomSet;
    // F-082: World tabs for Tiled *.world files
    private record OpenWorld(WorldPanel panel, ProjectInspector.GameProject game) {
    }

    private final List<OpenWorld> openWorlds = new ArrayList<>();
    private OpenWorld activeWorld;
    private OpenWorld pendingCloseWorld;
    private OpenWorld screenshotWorld;
    private final Map<GameSteps, dev.ember2d.kit.procgen.StepRegistry> worldRegistries = new java.util.IdentityHashMap<>();

    /** F-075: Level Graph tabs for {@code *.graph.json}. */
    private record OpenLevelGraph(LevelGraphPanel panel, ProjectInspector.GameProject game) {
    }

    private final List<OpenLevelGraph> openLevelGraphs = new ArrayList<>();
    /** The Level Graph tab with the keyboard focus this frame (Ctrl+S, Ctrl+Z go to it), or null. */
    private OpenLevelGraph activeLevelGraph;
    private OpenLevelGraph pendingCloseLevelGraph;
    /** F-075 (I-1431): each game's own level generation steps for the preview, by game name. */
    private final Map<String, GameSteps> levelgenSteps = new java.util.HashMap<>();
    private final Map<String, String> levelgenStepsStatus = new java.util.HashMap<>();
    /** The game whose steps a Gradle run is building, or null; and that run's task version. */
    private String levelgenBuildGame;
    private long levelgenBuildTask = -1;
    /** F-075: the level Play this seed asks the next Play for, or null. */
    private dev.ember2d.kit.procgen.DevLevel playSeedLevel;
    private final dev.ember2d.editor.map.NewRoomDialog newRoomDialog = new dev.ember2d.editor.map.NewRoomDialog();
    private ProjectInspector.GameProject newRoomGame;
    private OpenInput screenshotInput;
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
    /** F-047 amendment: the init script that plays a demo's unsaved scene edits, or null to run as saved. */
    private Path playInitScript;
    /** The game whose temporary play copy exists (deleted on the next Play and on exit), or null. */
    private String playCopyGame;
    private String playEditsProblem;
    // ---- F-071: docked game view, Play on Emulator / Phone ----
    private static final String GAME_WINDOW = "###Game";
    private final ImBoolean gameOpen = new ImBoolean(false);
    private int gameFocusPending;   // frames left that bring the Game panel to the front
    private GameViewChannel gameView;
    private long gameViewStarted;
    private boolean gameViewDocked;
    private final GameViewPanel gameViewPanel = new GameViewPanel();
    private org.lwjgl.glfw.GLFWKeyCallback gameKeys;
    private org.lwjgl.glfw.GLFWCharCallback gameChars;
    private PlayTargets playTargets;
    private volatile ProjectInspector.Inspection androidProject;
    private volatile ProjectInspector.GameProject androidGame;
    private volatile String androidNote;
    private final AndroidPlay androidPlay = new AndroidPlay(AndroidTools.SYSTEM, new AndroidPlay.Host() {
        @Override
        public void note(String line) {
            taskRunner.note(line);
        }

        @Override
        public void startInstall(String serial) throws IOException {
            taskRunner.installAndroid(androidProject, androidGame, serial);
            String note = androidNote;
            if (note != null) {
                taskRunner.note(note);
            }
        }

        @Override
        public boolean taskRunning() {
            return taskRunner.isRunning();
        }

        @Override
        public Integer exitCode() {
            return taskRunner.exitCode();
        }

        @Override
        public void cancelTask() {
            taskRunner.cancel();
        }
    });
    private final PlayTargets.Host playTargetsHost = new PlayTargets.Host() {
        @Override
        public ProjectInspector.GameProject game() {
            return selectedEcsGame;
        }

        @Override
        public Path repoRoot() {
            return projectInspection == null ? null : projectInspection.root();
        }

        @Override
        public String busyReason() {
            if (androidPlay.active()) {
                return "Already playing on a device; Stop first.";
            }
            if (playFlow.isPlaying()) {
                return "The game is running; Stop it first.";
            }
            if (taskRunner.isRunning() || pendingConfirmation != ConfirmationAction.NONE) {
                return "A task is running; wait for it to finish.";
            }
            return null;
        }

        @Override
        public void playOn(AndroidPlay.Target target) {
            playOnDevice(target);
        }
    };
    private final GameViewPanel.Host gameViewHost = new GameViewPanel.Host() {
        @Override
        public GameViewChannel channel() {
            return gameView;
        }

        @Override
        public boolean docked() {
            return gameViewDocked;
        }

        @Override
        public void setDocked(boolean docked) {
            gameViewDocked = docked;
            PLAY_LOG.info(docked ? "Game docked" : "Game popped out");
        }

        @Override
        public long startedNanos() {
            return gameViewStarted;
        }
    };

    // ---- F-051: the link to the game started by Play ----
    private final LiveSession live = new LiveSession();
    private final ImString liveFilterInput = new ImString(256);
    private final float[] liveTimeScale = {1f};
    private GameLink gameLink;
    private boolean liveTab;
    private boolean inspectLive;
    private boolean timeScaleEditing;
    private long nextEntitiesRequest;
    /** F-052: View › System Pipeline; asks the linked game for its systems once a second while open. */
    private final ImBoolean systemPipelineOpen = new ImBoolean(false);
    private final SystemPipelinePanel systemPipeline = new SystemPipelinePanel();
    private long nextSystemsRequest;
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
                LINK_LOG.warn(linkProblem, e);
            }
            Map<String, String> environment = new java.util.LinkedHashMap<>();
            String viewProblem = openGameView(environment);   // F-071
            if (gameLink == null) {
                taskRunner.runDesktop(projectInspection, playGame, environment, playInitScript);
                notePlayEdits();
                taskRunner.note(linkProblem);
                if (viewProblem != null) {
                    taskRunner.note(viewProblem);
                }
                return;
            }
            environment.put(LinkProtocol.ENVIRONMENT, gameLink.environmentValue());
            try {
                taskRunner.runDesktop(projectInspection, playGame, environment, playInitScript);
            } catch (IOException | RuntimeException e) {
                closeLink();
                throw e;
            }
            notePlayEdits();
            if (viewProblem != null) {
                taskRunner.note(viewProblem);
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
    /** F-068: theme, UI scale and the panels last saved as open; null file when the layout is not kept. */
    private Theme.Kind themeKind = Theme.Kind.DARK;
    private int uiScale = 100;
    private List<String> savedPanels;
    private Path layoutFile;
    private boolean keepSettings = true;
    private ScreenshotRun screenshotRun;
    private boolean resetLayoutRequested;
    private boolean focusWorldRequested;
    private boolean worldFocused;
    private ProblemSummary problems = ProblemSummary.collect(List.of());
    private String windowTitle = BASE_TITLE;
    // F-070: the game's scene files, the Scene combo, the scene dialogs and Play This Scene
    static final String PLAY_SCENE_UNSUPPORTED =
            "This game does not set config.sceneForFile, so it can only start at its first scene.";
    private List<SceneFiles.Entry> sceneFiles = List.of();
    private Map<String, List<Path>> sceneClashes = Map.of();
    private final List<String> sceneCodeNotes = new ArrayList<>();
    private Path pendingSceneFile;
    private List<SceneFiles.CodeReference> pendingDeleteReferences = List.of();
    private SceneDialog sceneDialog = SceneDialog.NONE;
    private boolean sceneDialogOpened;
    private final ImString sceneNameInput = new ImString(128);
    private final ImInt sceneStartFrom = new ImInt(0);
    private boolean playSceneSupported;
    private String playSceneId;

    private enum SceneDialog {
        NONE, NEW, DUPLICATE, RENAME
    }

    private enum ConfirmationAction {
        NONE,
        DISCARD_SCENE,
        DELETE_SCENE,
        SWITCH_SCENE,
        DELETE_PROJECT,
        CLOSE_MAP,
        CLOSE_TABLE,
        CLOSE_ANIMATION,
        CLOSE_MATERIAL,
        CLOSE_PARTICLE,
        CLOSE_UI_LAYOUT,
        CLOSE_INPUT,
        CLOSE_ROOM_SET,
        CLOSE_WORLD,
        CLOSE_LEVEL_GRAPH,
        EXIT
    }

    /** An editor without a session log (tests and tools). */
    public EditorApplication() {
        this(null, null);
    }

    /**
     * @param editorLog  the session log started by {@code EditorMain}, or null
     * @param logProblem why the log could not be opened (shown in Problems), or null
     */
    public EditorApplication(EditorLog editorLog, String logProblem) {
        this.editorLog = editorLog;
        this.logProblem = logProblem;
    }

    /** Runs the editor for {@code --screenshot} (F-068); call before the application starts. */
    public void screenshotRun(ScreenshotRun run) {
        this.screenshotRun = run;
        this.keepSettings = false;
    }

    @Override
    public void create() {
        if (!(Gdx.graphics instanceof Lwjgl3Graphics graphics)) {
            throw new IllegalStateException("The Ember2D editor requires the LWJGL3 desktop backend");
        }
        ImGui.createContext();
        contextCreated = true;
        ImGuiIO io = ImGui.getIO();
        loadWorkspace();   // its ui block picks the theme, scale and open panels (F-068)
        configureLayoutFile(io);
        io.addConfigFlags(ImGuiConfigFlags.DockingEnable);
        // F-069: a panel that throws mid-window must not end the editor; ImGui closes what it left open.
        io.setConfigErrorRecovery(true);
        io.setConfigErrorRecoveryEnableAssert(false);
        Fonts.load(io, framebufferDensity());
        applyUi(workspaceState.ui());
        glfw.init(graphics.getWindow().getWindowHandle(), true);
        glfwInitialized = true;
        installGameKeyForwarding(graphics.getWindow().getWindowHandle());   // F-071
        playTargets = new PlayTargets(PlaySettings.load(keepSettings
                ? workspaceStore.file().resolveSibling("play.json") : null), AndroidTools.SYSTEM);
        gl3.init(null);
        gl3Initialized = true;
        com.badlogic.gdx.Graphics.DisplayMode mode = Gdx.graphics.getDisplayMode();
        com.badlogic.gdx.graphics.glutils.GLVersion gl = Gdx.graphics.getGLVersion();
        EditorLog.logDisplay(mode.width + "x" + mode.height + "@" + mode.refreshRate + "Hz, density "
                + Gdx.graphics.getDensity(), gl.getMajorVersion() + "." + gl.getMinorVersion() + " "
                + gl.getRendererString() + " (" + gl.getVendorString() + ")");
        if (screenshotRun != null) {
            openForScreenshots(screenshotRun);
        }
    }

    private void openForScreenshots(ScreenshotRun run) {
        openProject(run.project().toString());
        ProjectInspector.GameProject game = projectInspection == null ? null : projectInspection.games().stream()
                .filter(g -> g.name().equals(run.game())).findFirst().orElse(null);
        if (game == null) {
            LOG.warn("Screenshots: game " + run.game() + " not found in " + run.project());
            return;
        }
        openEcsWorld(game);
        if (run.scene() != null) {
            Path file = sceneFiles.stream().filter(e -> e.id().equals(run.scene())).map(SceneFiles.Entry::file)
                    .findFirst().orElse(null);
            if (file == null) {
                LOG.warn("Screenshots: scene " + run.scene() + " not found in " + game.name());
            } else {
                openScene(game, file, true, false);
            }
        }
        if (run.sceneViewLighting()) {
            sceneView.setLightingOn(true);
        }
        if (run.sceneViewParticles()) {
            sceneView.setParticlesOn(true);
            sceneView.warmUpParticles(2f);   // F-061: the picture shows running effects, not their first frame
        }
        if (run.particle() != null) {
            openParticleById(game, run.particle());
            screenshotParticle = activeParticle;
            if (activeParticle != null) {
                activeParticle.panel().preview().warmUp(2f);
            }
        }
        if (run.uiLayout() != null) {
            openUiLayoutById(game, run.uiLayout());
            screenshotUiLayout = activeUiLayout;
            if (activeUiLayout != null) {
                activeUiLayout.panel().setProfileOverride(run.profile());
            }
        }
        if (run.playDocked()) {   // F-071: Play docked; the picture waits for the game's frames
            playTargets.settings().setDocked(true);
            play();
        }
        if (run.build() != null) {   // F-066
            openBuild(run.build());
        }
        if (run.audio()) {   // F-064
            audioOpen.set(true);
            audioPanel.refresh(audioHost);
            audioPanel.select(run.audioSelect());
            audioFocusPending = true;
        }
        if (run.world() != null) {   // F-082
            openWorld(game, GameManifest.assetsDirFor(game).resolve(run.world()));
            screenshotWorld = openWorlds.isEmpty() ? null : openWorlds.get(openWorlds.size() - 1);
        }
        if (run.input()) {
            openInput(game, inputFile(game));
            screenshotInput = activeInput;
        }
        if (run.material() != null) {
            openMaterialById(game, run.material());
            screenshotMaterial = activeMaterial;
            if (activeMaterial != null) {
                activeMaterial.panel().preview().setPlaying(false);
                activeMaterial.panel().preview().setTime(1f);
            }
        }
    }

    /** After a drawn frame in a screenshot run: applies the next look, or writes the picture when it settled. */
    private void screenshotFrame() {
        ScreenshotRun.Shot shot = screenshotRun.current();
        if (shot == null) {
            Gdx.app.exit();
            return;
        }
        if (screenshotRun.playDocked() && !screenshotRun.playDockedReady(gameView == null ? 0 : gameView.received(),
                System.nanoTime())) {
            return;   // F-071: the game is still building or starting
        }
        if (screenshotWorld != null && !screenshotWorld.panel().checked()) {
            return;   // F-082: the progression check runs in the background
        }
        if ((screenshotRun.sceneViewLighting() || screenshotRun.sceneViewParticles()) && taskRunner.isRunning()) {
            return;   // F-060, F-061: the component schema the lit preview and the particles need is being written
        }
        if (screenshotRun.starting()) {
            themeKind = shot.theme();
            uiScale = shot.scale();
            Theme.apply(ImGui.getStyle(), themeKind, uiScale / 100f);
        }
        if (!screenshotRun.frameDrawn()) {
            return;
        }
        int w = Gdx.graphics.getBackBufferWidth();
        int h = Gdx.graphics.getBackBufferHeight();
        com.badlogic.gdx.graphics.Pixmap pixmap = com.badlogic.gdx.graphics.Pixmap.createFromFrameBuffer(0, 0, w, h);
        try {
            Path file = screenshotRun.folder().resolve(shot.file());
            Files.createDirectories(file.getParent());
            com.badlogic.gdx.graphics.PixmapIO.writePNG(Gdx.files.absolute(file.toAbsolutePath().toString()), pixmap,
                    java.util.zip.Deflater.DEFAULT_COMPRESSION, true);
            LOG.info("Screenshot " + file.toAbsolutePath());
        } catch (IOException | RuntimeException e) {
            LOG.error("Screenshot " + shot.file() + " failed", e);
        } finally {
            pixmap.dispose();
        }
        screenshotRun.taken();
    }

    /**
     * F-068: ImGui keeps the dock layout in {@code layout.ini} beside {@code workspace.json}; the default layout is
     * built only when it is missing (or by Reset Layout).
     */
    private void configureLayoutFile(ImGuiIO io) {
        io.setIniFilename(null);
        if (!keepSettings) {
            return;
        }
        Path file = workspaceStore.file().resolveSibling("layout.ini");
        try {
            Files.createDirectories(file.getParent());
            io.setIniFilename(file.toString());
            layoutFile = file;
            dockLayoutInitialized = Files.isRegularFile(file);
        } catch (IOException | SecurityException e) {
            LOG.warn("The dock layout will not be kept: " + e.getMessage(), e);
        }
    }

    /** The open panels by name, for {@code workspace.json} (F-068). */
    private Map<String, ImBoolean> panelToggles() {
        Map<String, ImBoolean> panels = new java.util.LinkedHashMap<>();
        panels.put("Workspace", workspaceOpen);
        panels.put("World", worldOpen);
        panels.put("Scene", sceneOpen);
        panels.put("Scene View", sceneViewOpen);
        panels.put("Prefabs", prefabsOpen);
        panels.put("Prefab Preview", prefabPreviewOpen);
        panels.put("Assets", assetsOpen);
        panels.put("Asset Preview", assetPreviewOpen);
        panels.put("Inspector", inspectorOpen);
        panels.put("System Pipeline", systemPipelineOpen);
        panels.put("Task Output", taskOutputOpen);
        panels.put("Problems", problemsOpen);
        panels.put("Project Health", healthOpen);
        panels.put("Lighting", lightingPanelOpen);
        panels.put("Audio", audioOpen);
        panels.put("Build", buildOpen);
        panels.put("Game", gameOpen);
        return panels;
    }

    private List<String> openPanels() {
        List<String> open = new ArrayList<>();
        panelToggles().forEach((name, toggle) -> {
            if (toggle.get()) {
                open.add(name);
            }
        });
        return open;
    }

    /** Applies the theme, scale and open panels of the {@code ui} block. */
    private void applyUi(WorkspaceStore.UiSettings ui) {
        themeKind = Theme.Kind.of(ui.theme());
        uiScale = ui.scale();
        Theme.apply(ImGui.getStyle(), themeKind, uiScale / 100f);
        if (ui.panels() != null) {
            panelToggles().forEach((name, toggle) -> toggle.set(ui.panels().contains(name)));
        }
        savedPanels = openPanels();
    }

    private void setTheme(Theme.Kind kind) {
        themeKind = kind;
        Theme.apply(ImGui.getStyle(), themeKind, uiScale / 100f);
        LOG.info("Theme " + kind.id());
        saveUi(workspaceState.ui().withTheme(kind.id()));
    }

    /** Sets the UI scale to the nearest offered step (80 to 150 %). */
    private void setScale(int percent) {
        List<Integer> scales = WorkspaceStore.UiSettings.SCALES;
        int nearest = scales.get(0);
        for (int scale : scales) {
            if (Math.abs(scale - percent) < Math.abs(nearest - percent)) {
                nearest = scale;
            }
        }
        uiScale = nearest;
        Theme.apply(ImGui.getStyle(), themeKind, uiScale / 100f);
        LOG.info("UI scale " + uiScale + " %");
        saveUi(workspaceState.ui().withScale(uiScale));
    }

    private void stepScale(int direction) {
        List<Integer> scales = WorkspaceStore.UiSettings.SCALES;
        int index = Math.max(0, scales.indexOf(uiScale)) + direction;
        setScale(scales.get(Math.max(0, Math.min(scales.size() - 1, index))));
    }

    /** Saves the open panels when they changed (closing a tab, the View menu, Reset Layout). */
    private void rememberOpenPanels() {
        List<String> open = openPanels();
        if (!open.equals(savedPanels)) {
            savedPanels = open;
            saveUi(workspaceState.ui().withPanels(open));
        }
    }

    @Override
    public void render() {
        float[] clear = Theme.clearColor();
        Gdx.gl.glClearColor(clear[0], clear[1], clear[2], 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);

        gl3.newFrame();
        glfw.newFrame();
        ImGui.newFrame();
        frameGuard.run(this::drawFrame);
        frameGuard.drawDialog(frameGuardActions);
        updateWindowTitle();
        ImGui.render();
        gl3.renderDrawData(ImGui.getDrawData());
        if (screenshotRun != null) {
            screenshotFrame();
        }
    }

    /** One frame's updates and panels, each under the frame guard's name for it (F-069). */
    private void drawFrame() {
        frameGuard.panel("Update", () -> {
            refreshProjectAfterTask();
            refreshReferencesAfterSave();
            playFlow.update();
            updateLink();
            updateGameView();
            if (!ImGui.isAnyItemActive()) {
                history.closeStep();   // typing into a field is one undo step until it loses focus (F-048)
                if (prefabs != null) {
                    prefabs.closeStep();
                }
            }
            problems = collectProblems();
            problemLog.update(problems.messages());
            handleShortcuts();
            rememberOpenPanels();
            rememberSceneViewLighting();
        });
        frameGuard.panel("Menu Bar", this::drawMenuBar);
        frameGuard.panel("Toolbar", this::drawToolbar);
        frameGuard.panel("Dock Space", this::drawDockspace);
        frameGuard.panel("Workspace", this::drawWorkspace);
        frameGuard.panel("World", this::drawWorld);
        frameGuard.panel("Scene", this::drawScene);
        frameGuard.panel("Scene View", this::drawSceneView);
        frameGuard.panel("Prefabs", this::drawPrefabs);
        frameGuard.panel("Prefab Preview", this::drawPrefabPreview);
        frameGuard.panel("Assets", this::drawAssets);
        frameGuard.panel("Asset Preview", this::drawAssetPreview);
        frameGuard.panel("Maps", this::drawMaps);
        frameGuard.panel("Autotile Tables", this::drawTables);
        frameGuard.panel("Animations", this::drawAnimations);
        frameGuard.panel("Materials", this::drawMaterials);
        frameGuard.panel("Particle Effects", this::drawParticles);
        frameGuard.panel("UI Layouts", this::drawUiLayouts);
        frameGuard.panel("Input", this::drawInputs);
        frameGuard.panel("Room Sets", this::drawRoomSets);
        frameGuard.panel("Worlds", this::drawWorlds);
        frameGuard.panel("Level Graphs", this::drawLevelGraphs);
        frameGuard.panel("Inspector", this::drawInspector);
        frameGuard.panel("System Pipeline", this::drawSystemPipeline);
        frameGuard.panel("Task Output", this::drawTaskOutput);
        frameGuard.panel("Problems", this::drawProblems);
        frameGuard.panel("Project Health", this::drawHealth);
        frameGuard.panel("Lighting", this::drawLightingPanel);
        frameGuard.panel("Audio", this::drawAudioPanel);
        frameGuard.panel("Build", this::drawBuildPanel);
        frameGuard.panel("Game", this::drawGamePanel);
        frameGuard.panel("Status Bar", this::drawStatusBar);
        frameGuard.panel("Dialogs", () -> {
            drawAbout();
            drawMapDialogs();
            if (prefabs != null) {
                prefabs.drawDialogs(prefabHost);
            }
            runPrefabTasks();
            if (assetBrowser != null) {
                assetBrowser.drawDialogs(assetsHost);
            }
            drawAnimationDialogs();
            drawMaterialDialogs();
            drawParticleDialog();
            drawUiLayoutDialog();
            if (focusWorldRequested) {
                ImGui.setWindowFocus(WORLD_WINDOW);
                focusWorldRequested = false;
            }
            if (exitGuard.isConfirming() && pendingConfirmation == ConfirmationAction.NONE) {
                openConfirmation(ConfirmationAction.EXIT);
            }
            drawActionConfirmation();
            drawSceneDialog();
        });
    }

    /** Shows the session log in the file manager (Help › Open Log Folder, the error dialog). */
    private void revealLog() {
        Path file = editorLog == null ? EditorLog.defaultDirectory().resolve("editor.log") : editorLog.file();
        String problem = AnimationFiles.reveal(Files.exists(file) ? file : file.getParent());
        if (problem != null) {
            LOG.warn(problem);
        }
    }

    /**
     * Called by the window listener when the user closes the window (close button or Alt+F4).
     * Returns {@code true} when the window may close; otherwise the save/discard/cancel prompt opens
     * on the next frame (F-044).
     */
    public boolean closeRequested() {
        return exitGuard.requestExit(sceneDirty || mapsDirty() || tablesDirty() || animationsDirty() || materialsDirty()
                || particlesDirty() || uiLayoutsDirty() || inputsDirty() || roomSetsDirty() || worldsDirty()
                || levelGraphsDirty() || prefabsDirty()) == ExitGuard.Decision.ALLOW;
    }

    private void requestApplicationExit() {
        if (closeRequested()) {
            Gdx.app.exit();
        }
    }

    private void handleShortcuts() {
        if (pendingConfirmation != ConfirmationAction.NONE || inputListening()) {
            return;   // F-063: Listen takes the next key itself
        }
        if (gameViewPanel.wantsKeyboard()) {   // F-071: keys go to the docked game; only Shift+F5 stays the editor's
            if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Shift | ImGuiKey.F5)) {
                stopGame();
            }
            return;
        }
        if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.Equal)
                || ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.KeypadAdd)) {
            stepScale(1);
        }
        if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.Minus)
                || ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.KeypadSubtract)) {
            stepScale(-1);
        }
        if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey._0)) {
            setScale(100);
        }
        if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.S)) {
            if (activeLevelGraph != null) {
                activeLevelGraph.panel().save();
            } else if (activeRoomSet != null) {
                activeRoomSet.panel().save();
            } else if (activeWorld != null) {
                activeWorld.panel().save();
            } else if (activeInput != null) {
                activeInput.panel().requestSave(activeInput.host());
            } else if (activeUiLayout != null) {
                activeUiLayout.panel().requestSave(activeUiLayout.host());
            } else if (activeParticle != null) {
                activeParticle.panel().requestSave(activeParticle.host());
            } else if (activeMaterial != null) {
                activeMaterial.panel().requestSave(activeMaterial.host());
            } else if (activeAnimation != null) {
                activeAnimation.panel().requestSave();
            } else if (activeTable != null) {
                activeTable.panel().requestSave();
            } else if (activeMap != null) {
                activeMap.panel().requestSave(activeMap.host());
            } else if (prefabActive && prefabs != null) {
                prefabs.save(prefabHost);
            } else if (selectedEcsGame != null && sceneDirty) {
                saveEcsWorld();
            }
        }
        if (activeLevelGraph != null) {
            if (!ImGui.getIO().getWantTextInput()) {
                if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.Z)) {
                    activeLevelGraph.panel().undo();
                }
                if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.Y)
                        || ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.ImGuiMod_Shift | ImGuiKey.Z)) {
                    activeLevelGraph.panel().redo();
                }
            }
        } else if (activeRoomSet != null) {
            if (!ImGui.getIO().getWantTextInput()) {
                if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.Z)) {
                    activeRoomSet.panel().undo();
                }
                if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.Y)
                        || ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.ImGuiMod_Shift | ImGuiKey.Z)) {
                    activeRoomSet.panel().redo();
                }
            }
        } else if (activeWorld != null) {
            if (!ImGui.getIO().getWantTextInput()) {
                if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.Z)) {
                    activeWorld.panel().undo();
                }
                if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.Y)
                        || ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.ImGuiMod_Shift | ImGuiKey.Z)) {
                    activeWorld.panel().redo();
                }
            }
        } else if (activeInput != null) {
            if (!ImGui.getIO().getWantTextInput()) {
                if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.Z)) {
                    activeInput.panel().undo();
                }
                if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.Y)
                        || ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.ImGuiMod_Shift | ImGuiKey.Z)) {
                    activeInput.panel().redo();
                }
            }
        } else if (activeUiLayout != null) {
            if (!ImGui.getIO().getWantTextInput()) {
                if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.Z)) {
                    activeUiLayout.panel().undo();
                }
                if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.Y)
                        || ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.ImGuiMod_Shift | ImGuiKey.Z)) {
                    activeUiLayout.panel().redo();
                }
            }
        } else if (activeParticle != null) {
            if (!ImGui.getIO().getWantTextInput()) {
                if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.Z)) {
                    activeParticle.panel().undo();
                }
                if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.Y)
                        || ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.ImGuiMod_Shift | ImGuiKey.Z)) {
                    activeParticle.panel().redo();
                }
            }
        } else if (activeMaterial != null) {
            if (!ImGui.getIO().getWantTextInput()) {
                if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.Z)) {
                    activeMaterial.panel().undo();
                }
                if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.Y)
                        || ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.ImGuiMod_Shift | ImGuiKey.Z)) {
                    activeMaterial.panel().redo();
                }
            }
        } else if (activeAnimation != null) {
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
        } else if (prefabActive && prefabs != null) {
            if (!ImGui.getIO().getWantTextInput()) {
                if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.Z)) {
                    prefabs.undo();
                }
                if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.Y)
                        || ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.ImGuiMod_Shift | ImGuiKey.Z)) {
                    prefabs.redo();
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
        if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Ctrl | ImGuiKey.F5)) {
            playThisScene();
        }
        if (ImGui.isKeyChordPressed(ImGuiKey.ImGuiMod_Shift | ImGuiKey.F5)) {
            stopGame();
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
            if (ImGui.menuItem("New Scene...", "", false, canCreateScenes())) {
                openSceneDialog(SceneDialog.NEW);
            }
            if (ImGui.beginMenu("Open Scene", selectedEcsGame != null)) {
                drawSceneChoices(true);
                ImGui.endMenu();
            }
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
            if (ImGui.beginMenu("Open Material", selectedEcsGame != null)) {
                Path assets = GameManifest.assetsDirFor(selectedEcsGame);
                List<Path> files = materialFiles(assets);
                for (Path f : files) {
                    if (ImGui.menuItem(AnimationFiles.relative(assets, f))) {
                        openMaterial(selectedEcsGame, f);
                    }
                }
                if (files.isEmpty()) {
                    ImGui.textDisabled("No *.material.json in the game's assets.");
                }
                ImGui.endMenu();
            }
            if (ImGui.beginMenu("Open Built-in Material")) {
                for (String id : List.of(dev.ember2d.render.MaterialLibrary.WIND,
                        dev.ember2d.render.MaterialLibrary.DISSOLVE, dev.ember2d.render.MaterialLibrary.SCROLL,
                        dev.ember2d.render.MaterialLibrary.WATER)) {
                    if (ImGui.menuItem(id)) {
                        openBuiltInMaterial(selectedEcsGame, id);
                    }
                }
                ImGui.endMenu();
            }
            if (ImGui.menuItem("New Material...", "", false, canCreateMaps)) {
                startNewMaterial(selectedEcsGame, null);
            }
            boolean materialSavable = activeMaterial != null && activeMaterial.panel().dirty();
            if (ImGui.menuItem("Save Material", "Ctrl+S", false, materialSavable)) {
                activeMaterial.panel().requestSave(activeMaterial.host());
            }
            if (ImGui.menuItem("Close Material", "", false, activeMaterial != null)) {
                requestCloseMaterial(activeMaterial);
            }
            ImGui.separator();
            if (ImGui.beginMenu("Open Particle Effect", selectedEcsGame != null)) {
                Path assets = GameManifest.assetsDirFor(selectedEcsGame);
                List<Path> files = particleFiles(assets);
                for (Path f : files) {
                    if (ImGui.menuItem(AnimationFiles.relative(assets, f))) {
                        openParticle(selectedEcsGame, f);
                    }
                }
                if (files.isEmpty()) {
                    ImGui.textDisabled("No *.p files in the game's assets.");
                }
                ImGui.endMenu();
            }
            if (ImGui.menuItem("New Particle Effect...", "", false, canCreateMaps)) {
                startNewParticle(selectedEcsGame);
            }
            boolean particleSavable = activeParticle != null && activeParticle.panel().dirty();
            if (ImGui.menuItem("Save Particle Effect", "Ctrl+S", false, particleSavable)) {
                activeParticle.panel().requestSave(activeParticle.host());
            }
            if (ImGui.menuItem("Close Particle Effect", "", false, activeParticle != null)) {
                requestCloseParticle(activeParticle);
            }
            ImGui.separator();
            if (ImGui.beginMenu("Open UI Layout", selectedEcsGame != null)) {
                Path assets = GameManifest.assetsDirFor(selectedEcsGame);
                List<Path> files = uiLayoutFiles(assets);
                for (Path f : files) {
                    if (ImGui.menuItem(AnimationFiles.relative(assets, f))) {
                        openUiLayout(selectedEcsGame, f);
                    }
                }
                if (files.isEmpty()) {
                    ImGui.textDisabled("No *.ui.json files in the game's assets.");
                }
                ImGui.endMenu();
            }
            if (ImGui.menuItem("New UI Layout...", "", false, canCreateMaps)) {
                startNewUiLayout(selectedEcsGame);
            }
            boolean uiLayoutSavable = activeUiLayout != null && activeUiLayout.panel().dirty();
            if (ImGui.menuItem("Save UI Layout", "Ctrl+S", false, uiLayoutSavable)) {
                activeUiLayout.panel().requestSave(activeUiLayout.host());
            }
            if (ImGui.menuItem("Close UI Layout", "", false, activeUiLayout != null)) {
                requestCloseUiLayout(activeUiLayout);
            }
            ImGui.separator();
            if (ImGui.menuItem("Open Input Bindings", "", false, selectedEcsGame != null
                    && Files.isRegularFile(inputFile(selectedEcsGame)))) {
                openInput(selectedEcsGame, inputFile(selectedEcsGame));
            }
            boolean inputSavable = activeInput != null && activeInput.panel().dirty();
            if (ImGui.menuItem("Save Input Bindings", "Ctrl+S", false, inputSavable)) {
                activeInput.panel().requestSave(activeInput.host());
            }
            if (ImGui.menuItem("Close Input Bindings", "", false, activeInput != null)) {
                requestCloseInput(activeInput);
            }
            ImGui.separator();
            if (ImGui.menuItem("New Room...", "", false, canCreateMaps)) {
                newRoomGame = selectedEcsGame;
                newRoomDialog.open(GameManifest.assetsDirFor(newRoomGame));
            }
            if (ImGui.beginMenu("Open Room Set", selectedEcsGame != null)) {
                Path roomAssets = GameManifest.assetsDirFor(selectedEcsGame);
                List<Path> sets = roomSetFiles(roomAssets);
                for (Path set : sets) {
                    if (ImGui.menuItem(dev.ember2d.editor.map.MapFiles.relative(roomAssets, set))) {
                        openRoomSet(selectedEcsGame, set);
                    }
                }
                if (sets.isEmpty()) {
                    ImGui.textDisabled("No *.rooms.json files in the game's assets.");
                }
                ImGui.endMenu();
            }
            if (ImGui.menuItem("New Room Set...", "", false, canCreateMaps)) {
                newRoomSet(selectedEcsGame);
            }
            boolean roomSetSavable = activeRoomSet != null && activeRoomSet.panel().dirty();
            if (ImGui.menuItem("Save Room Set", "Ctrl+S", false, roomSetSavable)) {
                activeRoomSet.panel().save();
            }
            if (ImGui.menuItem("Close Room Set", "", false, activeRoomSet != null)) {
                requestCloseRoomSet(activeRoomSet);
            }
            if (ImGui.beginMenu("Open World", selectedEcsGame != null)) {   // F-082
                Path worldAssets = GameManifest.assetsDirFor(selectedEcsGame);
                List<Path> worlds = assetFiles(worldAssets, ".world");
                for (Path world : worlds) {
                    if (ImGui.menuItem(dev.ember2d.editor.map.MapFiles.relative(worldAssets, world))) {
                        openWorld(selectedEcsGame, world);
                    }
                }
                if (worlds.isEmpty()) {
                    ImGui.textDisabled("No *.world files in the game's assets.");
                }
                ImGui.endMenu();
            }
            boolean worldSavable = activeWorld != null && activeWorld.panel().dirty();
            if (ImGui.menuItem("Save World", "Ctrl+S", false, worldSavable)) {
                activeWorld.panel().save();
            }
            if (ImGui.menuItem("Close World", "", false, activeWorld != null)) {
                requestCloseWorld(activeWorld);
            }
            ImGui.separator();
            if (ImGui.beginMenu("Open Level Graph", selectedEcsGame != null)) {
                Path graphAssets = GameManifest.assetsDirFor(selectedEcsGame);
                List<Path> graphs = assetFiles(graphAssets, ".graph.json");
                for (Path graph : graphs) {
                    if (ImGui.menuItem(dev.ember2d.editor.map.MapFiles.relative(graphAssets, graph))) {
                        openLevelGraph(selectedEcsGame, graph);
                    }
                }
                if (graphs.isEmpty()) {
                    ImGui.textDisabled("No *.graph.json files in the game's assets.");
                }
                ImGui.endMenu();
            }
            if (ImGui.beginMenu("New Level Graph", canCreateMaps)) {
                for (GraphTemplates.Template t : GraphTemplates.all()) {
                    if (ImGui.menuItem(t.title)) {
                        newLevelGraph(selectedEcsGame, t);
                    }
                    if (ImGui.isItemHovered()) {
                        ImGui.setTooltip(t.help);
                    }
                }
                ImGui.endMenu();
            }
            if (ImGui.beginMenu("Open Pipeline as Graph", canCreateMaps)) {
                Path genAssets = GameManifest.assetsDirFor(selectedEcsGame);
                List<Path> pipelines = assetFiles(genAssets, ".gen.json");
                for (Path pipeline : pipelines) {
                    if (ImGui.menuItem(dev.ember2d.editor.map.MapFiles.relative(genAssets, pipeline))) {
                        openPipelineAsGraph(selectedEcsGame, pipeline);
                    }
                }
                if (pipelines.isEmpty()) {
                    ImGui.textDisabled("No *.gen.json pipelines in the game's assets.");
                }
                ImGui.endMenu();
            }
            boolean graphSavable = activeLevelGraph != null && activeLevelGraph.panel().dirty();
            if (ImGui.menuItem("Save Level Graph", "Ctrl+S", false, graphSavable)) {
                activeLevelGraph.panel().save();
            }
            if (ImGui.menuItem("Close Level Graph", "", false, activeLevelGraph != null)) {
                requestCloseLevelGraph(activeLevelGraph);
            }
            ImGui.separator();
            if (ImGui.menuItem("Import Assets...", "", false, assetBrowser != null && !assetBrowser.writeBlocked())) {
                assetsOpen.set(true);
                assetBrowser.startImport();
            }
            ImGui.separator();
            if (ImGui.menuItem("Exit", "Alt+F4", false, true)) {
                requestApplicationExit();
            }
            ImGui.endMenu();
        }
        if (activeInput != null && ImGui.beginMenu("Edit")) {
            InputPanel input = activeInput.panel();
            String undoLabel = input.undoLabel();
            String redoLabel = input.redoLabel();
            if (ImGui.menuItem(undoLabel == null ? "Undo" : "Undo " + undoLabel, "Ctrl+Z", false,
                    input.canUndo())) {
                input.undo();
            }
            if (ImGui.menuItem(redoLabel == null ? "Redo" : "Redo " + redoLabel, "Ctrl+Y", false,
                    input.canRedo())) {
                input.redo();
            }
            ImGui.endMenu();
        } else if (activeInput == null && activeUiLayout != null && ImGui.beginMenu("Edit")) {
            UiLayoutPanel layout = activeUiLayout.panel();
            String undoLabel = layout.undoLabel();
            String redoLabel = layout.redoLabel();
            if (ImGui.menuItem(undoLabel == null ? "Undo" : "Undo " + undoLabel, "Ctrl+Z", false,
                    layout.canUndo())) {
                layout.undo();
            }
            if (ImGui.menuItem(redoLabel == null ? "Redo" : "Redo " + redoLabel, "Ctrl+Y", false,
                    layout.canRedo())) {
                layout.redo();
            }
            ImGui.endMenu();
        } else if (activeUiLayout == null && activeParticle != null && ImGui.beginMenu("Edit")) {
            ParticlePanel particle = activeParticle.panel();
            String undoLabel = particle.undoLabel();
            String redoLabel = particle.redoLabel();
            if (ImGui.menuItem(undoLabel == null ? "Undo" : "Undo " + undoLabel, "Ctrl+Z", false,
                    particle.canUndo())) {
                particle.undo();
            }
            if (ImGui.menuItem(redoLabel == null ? "Redo" : "Redo " + redoLabel, "Ctrl+Y", false,
                    particle.canRedo())) {
                particle.redo();
            }
            ImGui.endMenu();
        } else if (activeParticle == null && activeMaterial != null && ImGui.beginMenu("Edit")) {
            MaterialPanel material = activeMaterial.panel();
            String undoLabel = material.undoLabel();
            String redoLabel = material.redoLabel();
            if (ImGui.menuItem(undoLabel == null ? "Undo" : "Undo " + undoLabel, "Ctrl+Z", false,
                    material.canUndo())) {
                material.undo();
            }
            if (ImGui.menuItem(redoLabel == null ? "Redo" : "Redo " + redoLabel, "Ctrl+Y", false,
                    material.canRedo())) {
                material.redo();
            }
            ImGui.endMenu();
        } else if (activeMaterial == null && activeAnimation != null && ImGui.beginMenu("Edit")) {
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
        } else if (activeMaterial == null && activeAnimation == null && activeTable != null && ImGui.beginMenu("Edit")) {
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
        } else if (activeMaterial == null && activeAnimation == null && activeTable == null && activeMap != null && ImGui.beginMenu("Edit")) {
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
        } else if (activeMaterial == null && activeAnimation == null && activeTable == null && activeMap == null && prefabActive
                && prefabs != null && ImGui.beginMenu("Edit")) {
            String undoLabel = prefabs.undoLabel();
            String redoLabel = prefabs.redoLabel();
            if (ImGui.menuItem(undoLabel == null ? "Undo" : "Undo " + undoLabel, "Ctrl+Z", false, prefabs.canUndo())) {
                prefabs.undo();
            }
            if (ImGui.menuItem(redoLabel == null ? "Redo" : "Redo " + redoLabel, "Ctrl+Y", false, prefabs.canRedo())) {
                prefabs.redo();
            }
            ImGui.endMenu();
        } else if (activeMaterial == null && activeAnimation == null && activeTable == null && activeMap == null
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
            // F-060: a light or occluder at the Scene View's centre
            boolean lightsRegistered = SceneViewPanel.hasLightComponents(componentSchema);
            if (ImGui.menuItem("Add Light", "", false, sceneOpenForEditing && lightsRegistered)) {
                addLightingEntity(true);
            }
            if (ImGui.menuItem("Add Occluder", "", false, sceneOpenForEditing && lightsRegistered)) {
                addLightingEntity(false);
            }
            if (sceneOpenForEditing && !lightsRegistered) {
                ImGui.setItemTooltip(SceneViewPanel.NOT_SET_UP);
            }
            if (ImGui.menuItem("Remove Selected Entity", "Delete", false,
                    sceneOpenForEditing && selectedEntityId != null)) {
                removeSelectedEntity();
            }
            ImGui.separator();
            if (ImGui.menuItem("Play", "F5", false, selectedEcsGame != null && playFlow.canPlay()
                    && !androidPlay.active())) {
                play();
            }
            if (ImGui.menuItem("Play This Scene", "Ctrl+F5", false, canPlayThisScene())) {
                playThisScene();
            }
            if (selectedEcsGame != null && !playSceneSupported) {
                ImGui.setItemTooltip(PLAY_SCENE_UNSUPPORTED);
            }
            playTargets.drawMenu(playTargetsHost);   // F-071
            if (ImGui.menuItem("Stop", "Shift+F5", false, playFlow.isPlaying() || androidPlay.active())) {
                stopGame();
            }
            ImGui.separator();
            if (ImGui.menuItem("Rename Scene...", "", false, canCreateScenes() && sceneFileExists)) {
                openSceneDialog(SceneDialog.RENAME);
            }
            if (ImGui.menuItem("Duplicate Scene...", "", false, canCreateScenes())) {
                openSceneDialog(SceneDialog.DUPLICATE);
            }
            if (ImGui.menuItem("Delete Scene...", "", false,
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
            ImGui.menuItem("Prefabs", "", prefabsOpen);
            ImGui.menuItem("Prefab Preview", "", prefabPreviewOpen);
            ImGui.menuItem("Assets", "", assetsOpen);
            ImGui.menuItem("Asset Preview", "", assetPreviewOpen);
            ImGui.menuItem("Inspector", "", inspectorOpen);
            ImGui.menuItem("System Pipeline", "", systemPipelineOpen);
            ImGui.menuItem("Task Output", "", taskOutputOpen);
            ImGui.menuItem("Problems", "", problemsOpen);
            ImGui.menuItem("Project Health", "", healthOpen);
            ImGui.menuItem("Lighting", "", lightingPanelOpen);
            ImGui.menuItem("Audio", "", audioOpen);
            ImGui.menuItem("Build", "", buildOpen);
            ImGui.menuItem("Game", "", gameOpen);
            if (activeMap != null) {
                ImGui.separator();
                MapEditorPanel map = activeMap.panel();
                if (ImGui.menuItem("Tile Shapes", "", map.tileShapesShown())) {
                    map.showTileShapes(!map.tileShapesShown());
                }
            }
            ImGui.separator();
            if (ImGui.beginMenu(Icons.label(themeKind == Theme.Kind.DARK ? Icons.MOON : Icons.SUN, "Theme"))) {
                if (ImGui.menuItem("Dark", "", themeKind == Theme.Kind.DARK)) {
                    setTheme(Theme.Kind.DARK);
                }
                if (ImGui.menuItem("Light", "", themeKind == Theme.Kind.LIGHT)) {
                    setTheme(Theme.Kind.LIGHT);
                }
                ImGui.endMenu();
            }
            if (ImGui.beginMenu("UI Scale")) {
                for (int scale : WorkspaceStore.UiSettings.SCALES) {
                    if (ImGui.menuItem(scale + " %", scale == 100 ? "Ctrl+0" : "", scale == uiScale)) {
                        setScale(scale);
                    }
                }
                ImGui.separator();
                if (ImGui.menuItem("Larger", "Ctrl+=")) {
                    stepScale(1);
                }
                if (ImGui.menuItem("Smaller", "Ctrl+-")) {
                    stepScale(-1);
                }
                ImGui.endMenu();
            }
            ImGui.separator();
            if (ImGui.menuItem("Reset Layout")) {
                resetLayoutRequested = true;
            }
            ImGui.endMenu();
        }
        if (ImGui.beginMenu("Tasks")) {
            drawTasksMenu();
            ImGui.endMenu();
        }
        if (ImGui.beginMenu("Help")) {
            ImGui.menuItem("About", "", aboutOpen);
            ImGui.separator();
            if (ImGui.menuItem("Open Log Folder")) {
                revealLog();
            }
            if (ImGui.menuItem("Copy Log Path", "", false, editorLog != null)) {
                ImGui.setClipboardText(editorLog.file().toAbsolutePath().toString());
            }
            boolean verbose = workspaceState.ui().verboseLog();
            if (ImGui.menuItem("Verbose Logging", "", verbose, editorLog != null)) {
                editorLog.setVerbose(!verbose);
                LOG.info("Verbose logging " + (verbose ? "off" : "on"));
                saveUi(workspaceState.ui().withVerboseLog(!verbose));
            }
            ImGui.endMenu();
        }
        ImGui.endMainMenuBar();
    }

    private void drawDockspace() {
        ImGuiViewport viewport = ImGui.getMainViewport();
        float statusBarHeight = ImGui.getFrameHeight();
        float toolbarHeight = Toolbar.height();
        float hostX = viewport.getWorkPosX();
        float hostY = viewport.getWorkPosY() + toolbarHeight;
        float hostWidth = viewport.getWorkSizeX();
        float hostHeight = Math.max(1f, viewport.getWorkSizeY() - statusBarHeight - toolbarHeight);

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
            prefabsOpen.set(true);
            assetsOpen.set(true);
            inspectorOpen.set(true);
            taskOutputOpen.set(true);
            problemsOpen.set(true);
            healthOpen.set(true);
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
        imgui.internal.ImGui.dockBuilderDockWindow(PREFABS_WINDOW, leftNode.get());
        imgui.internal.ImGui.dockBuilderDockWindow(ASSETS_WINDOW, leftNode.get());
        imgui.internal.ImGui.dockBuilderDockWindow(SCENE_WINDOW, sceneNode.get());
        imgui.internal.ImGui.dockBuilderDockWindow(SCENE_VIEW_WINDOW, sceneNode.get());
        imgui.internal.ImGui.dockBuilderDockWindow(GAME_WINDOW, sceneNode.get());
        imgui.internal.ImGui.dockBuilderDockWindow(PREFAB_PREVIEW_WINDOW, sceneNode.get());
        imgui.internal.ImGui.dockBuilderDockWindow(ASSET_PREVIEW_WINDOW, sceneNode.get());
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
        for (OpenMaterial material : openMaterials) {
            imgui.internal.ImGui.dockBuilderDockWindow(materialWindowId(material.panel()), sceneNode.get());
        }
        for (OpenParticle particle : openParticles) {
            imgui.internal.ImGui.dockBuilderDockWindow(particleWindowId(particle.panel()), sceneNode.get());
        }
        for (OpenUiLayout layout : openUiLayouts) {
            imgui.internal.ImGui.dockBuilderDockWindow(uiLayoutWindowId(layout.panel()), sceneNode.get());
        }
        for (OpenInput input : openInputs) {
            imgui.internal.ImGui.dockBuilderDockWindow(inputWindowId(input.panel()), sceneNode.get());
        }
        for (OpenRoomSet set : openRoomSets) {
            imgui.internal.ImGui.dockBuilderDockWindow(roomSetWindowId(set.panel()), sceneNode.get());
        }
        for (OpenWorld world : openWorlds) {
            imgui.internal.ImGui.dockBuilderDockWindow(worldWindowId(world.panel()), sceneNode.get());
        }
        for (OpenLevelGraph graph : openLevelGraphs) {
            imgui.internal.ImGui.dockBuilderDockWindow(levelGraphWindowId(graph.panel()), sceneNode.get());
        }
        imgui.internal.ImGui.dockBuilderDockWindow(INSPECTOR_WINDOW, inspectorNode.get());
        imgui.internal.ImGui.dockBuilderDockWindow(PIPELINE_WINDOW, inspectorNode.get());
        imgui.internal.ImGui.dockBuilderDockWindow(TASK_OUTPUT_WINDOW, bottomNode.get());
        imgui.internal.ImGui.dockBuilderDockWindow(PROBLEMS_WINDOW_ID, bottomNode.get());
        imgui.internal.ImGui.dockBuilderDockWindow(HEALTH_WINDOW_ID, bottomNode.get());
        imgui.internal.ImGui.dockBuilderDockWindow(LIGHTING_WINDOW_ID, bottomNode.get());
        imgui.internal.ImGui.dockBuilderDockWindow(AUDIO_WINDOW, bottomNode.get());
        imgui.internal.ImGui.dockBuilderDockWindow(BUILD_WINDOW, bottomNode.get());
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
        if (ImGui.begin(Icons.title(Icons.WORKSPACE, "Workspace", WORKSPACE_WINDOW), workspaceOpen)) {
            ImGui.setNextItemWidth(-1f);
            ImGui.inputTextWithHint("##projectRoot", "Path to Ember2D repository", projectRootInput);
            ImGui.beginDisabled(taskRunner.isRunning());
            if (ImGui.button("Open Repository")) {
                openProject(projectRootInput.get());
            }
            ImGui.endDisabled();
            if (!ImGui.collapsingHeader("Recent Projects (" + workspaceState.recentProjects().size()
                    + ")###recentProjects", ImGuiTreeNodeFlags.DefaultOpen)) {
                // collapsed
            } else if (workspaceState.recentProjects().isEmpty()) {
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
                if (ImGui.collapsingHeader("Games (" + projectInspection.games().size() + ")###games",
                        ImGuiTreeNodeFlags.DefaultOpen)) {
                    ImGui.textDisabled(projectInspection.root().toString());
                    gamesPanel.draw(projectInspection.games());
                }
                if (ImGui.collapsingHeader("Create Game###createGame")) {
                    drawCreateGameForm();
                }
            }
        }
        ImGui.end();
    }

    private void drawWorld() {
        if (!worldOpen.get()) {
            worldFocused = false;
            return;
        }
        if (ImGui.begin(Icons.title(Icons.WORLD, "World", WORLD_WINDOW), worldOpen)) {
            if (ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows)) {
                activeMap = null;   // F-056: shortcuts go to the scene again
                activeTable = null;
                activeMaterial = null;
                activeParticle = null;
                activeUiLayout = null;
                activeInput = null;
                activeAnimation = null;
                prefabActive = false;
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
        if (ImGui.begin(Icons.title(Icons.LIST, "Scene", SCENE_WINDOW), sceneOpen)) {
            if (ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows)) {
                activeMap = null;   // F-056: shortcuts go to the scene again
                activeTable = null;
                activeMaterial = null;
                activeParticle = null;
                activeUiLayout = null;
                activeInput = null;
                activeAnimation = null;
                prefabActive = false;
            }
            if (projectInspection == null || !projectInspection.supported()) {
                ImGui.text("No project open.");
                ImGui.textDisabled("Open an Ember2D repository in the Workspace panel.");
            } else if (selectedEcsGame == null) {
                ImGui.text("No ECS World open.");
                ImGui.textDisabled("Choose Open ECS World beside a game in the Workspace panel.");
            } else {
                ImGui.text("ECS World: " + selectedEcsGame.name());
                drawSceneSelector();
                ImGui.textDisabled(activeSceneFile.toString());
                ImGui.text(sceneDocument.entities().size() + " entities");
                ImGui.sameLine(0f, 24f);
                drawSceneState();
                drawPlayControls();
                ImGui.separator();
                if (sceneSaveBlocked()) {
                    Theme.warning(DEMO_NOT_SAVED);
                    ImGui.textWrapped("Built-in demo-* games are part of the framework and are never changed by the "
                            + "editor: edit freely to see how things work, then close or reload to drop the changes. "
                            + "Create a game in the Workspace panel to author and save a scene.");
                } else {
                    ImGui.textWrapped("Games load this file with new SceneLoader(...).load(world(), \""
                            + currentSceneId() + "\", sprites); games created by the editor do so in MainScene. "
                            + "Play (F5) saves and runs the game from its first scene; Play This Scene (Ctrl+F5) "
                            + "starts at this one. Saving while it runs reloads the scene. Edit entities in the World panel and "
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
        if (screenshotRun != null && (screenshotRun.sceneViewLighting() || screenshotRun.sceneViewParticles())) {
            ImGui.setNextWindowFocus();   // F-060, F-061: the picture shows the Scene View tab
        }
        boolean visible = ImGui.begin(Icons.title(Icons.PREVIEW, "Scene View", SCENE_VIEW_WINDOW), sceneViewOpen);
        ImGui.popStyleVar();
        if (visible) {
            if (ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows)) {
                activeMap = null;
                activeTable = null;
                activeMaterial = null;
                activeParticle = null;
                activeUiLayout = null;
                activeInput = null;
                activeAnimation = null;
                prefabActive = false;
            }
            if (selectedEcsGame == null) {
                ImGui.textDisabled("Open an ECS World to see its scene here.");
            } else {
                sceneView.draw(sceneDocument, componentSchema, selectedEntityId, false, sceneViewHost);
            }
        }
        ImGui.end();
    }

    // ---- Prefabs (F-053) ----

    private boolean prefabsDirty() {
        return prefabs != null && prefabs.dirty();
    }

    private void drawPrefabs() {
        if (!prefabsOpen.get()) {
            return;
        }
        if (ImGui.begin(Icons.title(Icons.PREFAB, "Prefabs", PREFABS_WINDOW), prefabsOpen)) {
            if (ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows)) {
                activeMap = null;
                activeTable = null;
                activeMaterial = null;
                activeParticle = null;
                activeUiLayout = null;
                activeInput = null;
                activeAnimation = null;
                prefabActive = true;
            }
            if (prefabs == null) {
                ImGui.text("No ECS World open.");
                ImGui.textDisabled("Choose Open ECS World beside a game in the Workspace panel.");
            } else {
                prefabs.drawList(prefabHost);
            }
        }
        ImGui.end();
    }

    private void drawPrefabPreview() {
        if (!prefabPreviewOpen.get()) {
            return;
        }
        ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 4f, 4f);
        boolean visible = ImGui.begin(Icons.title(Icons.PREVIEW, "Prefab Preview", PREFAB_PREVIEW_WINDOW),
                prefabPreviewOpen);
        ImGui.popStyleVar();
        if (visible) {
            if (ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows)) {
                activeMap = null;
                activeTable = null;
                activeMaterial = null;
                activeParticle = null;
                activeUiLayout = null;
                activeInput = null;
                activeAnimation = null;
                prefabActive = true;
            }
            EcsSceneDocument preview = prefabs == null ? null : prefabs.previewScene();
            if (preview == null) {
                ImGui.textDisabled("Select a prefab in the Prefabs panel to see it here.");
            } else {
                prefabPreview.draw(preview, componentSchema, null, true, prefabPreviewHost);
            }
        }
        ImGui.end();
    }

    // ---- F-054: Assets ----

    private void drawAssets() {
        if (!assetsOpen.get()) {
            return;
        }
        if (ImGui.begin(Icons.title(Icons.ASSETS, "Assets", ASSETS_WINDOW), assetsOpen)) {
            if (ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows)) {
                activeMap = null;
                activeTable = null;
                activeMaterial = null;
                activeParticle = null;
                activeUiLayout = null;
                activeInput = null;
                activeAnimation = null;
                prefabActive = false;
            }
            if (assetBrowser == null) {
                ImGui.text("No ECS World open.");
                ImGui.textDisabled("Choose Open ECS World beside a game in the Workspace panel.");
            } else {
                assetBrowser.drawBrowser(assetsHost);
                String selected = assetBrowser.selected();
                if (selected != null && !selected.equals(shownAssetSelection)) {
                    AssetItem item = assetBrowser.item(selected);
                    if (item != null && AssetsPanel.openTarget(item) == null) {
                        assetPreviewOpen.set(true);
                        ImGui.setWindowFocus(ASSET_PREVIEW_WINDOW);
                    }
                }
                shownAssetSelection = selected;
            }
        }
        ImGui.end();
    }

    private void drawAssetPreview() {
        if (!assetPreviewOpen.get()) {
            return;
        }
        if (ImGui.begin(Icons.title(Icons.IMAGE, "Asset Preview", ASSET_PREVIEW_WINDOW), assetPreviewOpen)) {
            if (assetBrowser == null) {
                ImGui.textDisabled("Open an ECS World, then select a file in the Assets panel.");
            } else {
                assetBrowser.drawPreview(assetsHost);
            }
        }
        ImGui.end();
    }

    /** Opens a map, clip set or state machine, autotile table or prefab from the Assets panel (F-054). */
    private void openAsset(AssetItem item, AssetsPanel.OpenTarget target) {
        ProjectInspector.GameProject game = selectedEcsGame;
        if (game == null || target == null) {
            return;
        }
        Path file = GameManifest.assetsDirFor(game).resolve(item.path());
        switch (target) {
            case MAP -> openMap(game, file);
            case ANIMATION -> openAnimation(game, file);
            case MATERIAL -> openMaterial(game, file);
            case PARTICLE -> openParticle(game, file);
            case UI_LAYOUT -> openUiLayout(game, file);
            case INPUT -> openInput(game, file);   // F-063
            case LEVEL_GRAPH -> openLevelGraph(game, file);   // F-075
            case ROOM_SET -> openRoomSet(game, file);   // F-074
            case WORLD -> openWorld(game, file);   // F-082
            case PINNED_LEVEL -> openPinnedLevel(game, file);   // F-076
            case AUDIO -> {   // F-064
                audioOpen.set(true);
                audioPanel.refresh(audioHost);
                audioPanel.select(item.id());
                audioFocusPending = true;
            }
            case SCENE -> requestOpenScene(file);   // F-070
            case AUTOTILE -> openTable(game, file);
            case PREFAB -> {
                String path = item.path();
                if (prefabs != null && path.startsWith("prefabs/") && path.endsWith(".json")) {
                    prefabs.select(path.substring("prefabs/".length(), path.length() - ".json".length()));
                    prefabsOpen.set(true);
                    ImGui.setWindowFocus(PREFABS_WINDOW);
                    prefabHost.inspect();
                }
            }
            default -> {
            }
        }
    }

    // ---- F-055: references, rename and Project Health ----

    private String sceneRelativePath() {
        return GameManifest.assetsDirFor(selectedEcsGame).relativize(activeSceneFile).toString().replace('\\', '/');
    }

    private int dirtyDocuments() {
        int n = sceneDirty ? 1 : 0;
        for (OpenMap map : openMaps) {
            n += map.panel().dirty() ? 1 : 0;
        }
        for (OpenTable table : openTables) {
            n += table.panel().dirty() ? 1 : 0;
        }
        for (OpenAnimation animation : openAnimations) {
            n += animation.panel().dirty() ? 1 : 0;
        }
        for (OpenMaterial material : openMaterials) {
            n += material.panel().dirty() ? 1 : 0;
        }
        for (OpenParticle particle : openParticles) {
            n += particle.panel().dirty() ? 1 : 0;
        }
        for (OpenUiLayout layout : openUiLayouts) {
            n += layout.panel().dirty() ? 1 : 0;
        }
        for (OpenInput input : openInputs) {
            n += input.panel().dirty() ? 1 : 0;
        }
        for (OpenRoomSet set : openRoomSets) {
            n += set.panel().dirty() ? 1 : 0;
        }
        for (OpenWorld world : openWorlds) {
            n += world.panel().dirty() ? 1 : 0;
        }
        for (OpenLevelGraph graph : openLevelGraphs) {
            n += graph.panel().dirty() ? 1 : 0;
        }
        return n + (prefabsDirty() ? 1 : 0);
    }

    /** After a save (fewer unsaved documents than last frame), reads the assets and references again. */
    private void refreshReferencesAfterSave() {
        int dirty = dirtyDocuments();
        if (dirty < lastDirtyDocuments && assetBrowser != null) {
            assetBrowser.refreshQuietly();
        }
        lastDirtyDocuments = dirty;
    }

    private void drawHealth() {
        if (!healthOpen.get()) {
            return;
        }
        int count = health == null ? 0 : health.problemCount();
        if (ImGui.begin(Icons.title(Icons.HEALTH, "Project Health (" + count + ")", HEALTH_WINDOW_ID), healthOpen)) {
            if (health == null || assetBrowser == null) {
                ImGui.text("No ECS World open.");
                ImGui.textDisabled("Choose Open ECS World beside a game in the Workspace panel.");
            } else {
                health.update(assetBrowser.assets(), assetBrowser.references(), componentSchemaProblem);
                health.draw(healthHost);
            }
        }
        ImGui.end();
    }

    /** Opens the user of a reference (F-055): an entity, a prefab, a map, an animation, or a file in Assets. */
    private void openUser(Opener opener) {
        ProjectInspector.GameProject game = selectedEcsGame;
        if (game == null || opener == null) {
            return;
        }
        Path assets = GameManifest.assetsDirFor(game);
        switch (opener.kind()) {
            case SCENE_ENTITY -> {
                if (activeSceneFile != null && opener.file().equals(sceneRelativePath())
                        && sceneDocument.entity(opener.key()) != null) {
                    selectEntity(opener.key());
                    worldOpen.set(true);
                    inspectorOpen.set(true);
                    ImGui.setWindowFocus(WORLD_WINDOW);
                } else {
                    showAssetFile(opener.file());
                }
            }
            case PREFAB -> {
                if (prefabs != null) {
                    prefabs.select(opener.key());
                    prefabsOpen.set(true);
                    ImGui.setWindowFocus(PREFABS_WINDOW);
                    prefabHost.inspect();
                }
            }
            case MAP -> openMap(game, assets.resolve(opener.file()));
            case ANIMATION -> openAnimation(game, assets.resolve(opener.file()));
            case MATERIAL -> openMaterial(game, assets.resolve(opener.file()));
            default -> showAssetFile(opener.file());
        }
    }

    private void showAssetFile(String path) {
        if (assetBrowser != null) {
            assetBrowser.select(path);
            assetsHost.showAssets();
        }
    }

    /** Why the Assets panel cannot rename now (F-055, decision 4A), or null. */
    private String renameBlockedReason(AssetItem item) {
        if (selectedEcsGame == null || selectedEcsGame.builtInDemo()) {
            return "Built-in demos are never changed.";
        }
        if (taskRunner.isRunning()) {
            return "A task or the game is running.";
        }
        if (dirtyDocuments() > 0) {
            return "Save or revert the open scene, prefabs, maps, tables, animations, materials, particle effects and "
                    + "UI layouts first.";
        }
        Path file = GameManifest.assetsDirFor(selectedEcsGame).resolve(item.path()).toAbsolutePath().normalize();
        for (OpenMap map : openMaps) {
            if (file.equals(map.panel().file().toAbsolutePath().normalize())) {
                return "Close its Map tab first.";
            }
        }
        for (OpenTable table : openTables) {
            if (file.equals(table.panel().file().toAbsolutePath().normalize())) {
                return "Close its Autotile tab first.";
            }
        }
        for (OpenAnimation animation : openAnimations) {
            if (file.equals(animation.panel().file().toAbsolutePath().normalize())) {
                return "Close its Animation tab first.";
            }
        }
        for (OpenMaterial material : openMaterials) {
            if (file.equals(material.panel().file())) {
                return "Close its Material tab first.";
            }
        }
        for (OpenParticle particle : openParticles) {
            if (file.equals(particle.panel().file())) {
                return "Close its Particle tab first.";
            }
        }
        for (OpenUiLayout layout : openUiLayouts) {
            if (file.equals(layout.panel().file())) {
                return "Close its UI Layout tab first.";
            }
        }
        for (OpenInput input : openInputs) {
            if (file.equals(input.panel().file())) {
                return "Close its Input tab first.";
            }
        }
        for (OpenRoomSet set : openRoomSets) {
            if (file.equals(set.panel().file())) {
                return "Close its Room Set tab first.";
            }
        }
        for (OpenWorld world : openWorlds) {
            if (file.equals(world.panel().file())) {
                return "Close its World tab first.";
            }
        }
        for (OpenLevelGraph graph : openLevelGraphs) {
            if (file.equals(graph.panel().file())) {
                return "Close its Level Graph tab first.";
            }
        }
        return null;
    }

    /** After a rename wrote files: the scene, prefabs and previews read them again. */
    private void afterRename(AssetRename.Result result) {
        ProjectInspector.GameProject game = selectedEcsGame;
        if (game == null || result.written().isEmpty()) {
            return;
        }
        Path assets = GameManifest.assetsDirFor(game);
        loadSceneManifest(game);
        if (activeSceneFile != null && result.written().contains(sceneRelativePath())) {
            try {
                String selected = selectedEntityId;
                sceneDocument = ecsSceneStore.load(activeSceneFile);
                history = new SceneHistory(sceneDocument, SceneHistory.Selection.NONE);
                sceneDirty = false;
                selectedEntityId = null;
                if (selected != null && sceneDocument.entity(selected) != null) {
                    selectEntity(selected);
                }
            } catch (IOException | RuntimeException e) {
                sceneProblem = "The rename changed the scene file, but it could not be read again: " + e.getMessage();
                LOG.warn(sceneProblem, e);
            }
        }
        if (prefabs != null) {
            prefabs.refresh();
        }
        sceneView.open(assets, previewResolutionFor(game));
        applySceneViewLighting(game);
        prefabPreview.open(assets, previewResolutionFor(game));
    }

    /** Files dropped on the editor window (F-054): imported into the open game's assets. */
    public void filesDropped(String[] files) {
        if (files == null || files.length == 0) {
            return;
        }
        if (assetBrowser == null) {
            assetDropProblem = "Open an ECS World before dropping files to import them.";
            return;
        }
        if (assetBrowser.writeBlocked()) {
            assetDropProblem = "Built-in demos are never changed; the dropped files were not imported.";
            return;
        }
        assetDropProblem = null;
        List<Path> paths = new ArrayList<>();
        for (String f : files) {
            paths.add(Path.of(f));
        }
        assetsOpen.set(true);
        assetBrowser.filesDropped(paths);
    }

    /** Why the Tasks menu cannot run a task for the open game, or null. */
    private String assetTaskBlockedReason() {
        if (selectedEcsGame == null || projectInspection == null) {
            return "Open an ECS World first.";
        }
        if (selectedEcsGame.builtInDemo()) {
            return "Built-in demos are never changed.";
        }
        if (taskRunner.isRunning()) {
            return "A task or the game is running.";
        }
        return null;
    }

    private void drawTasksMenu() {
        String blocked = assetTaskBlockedReason();
        if (ImGui.menuItem("Update Manifest", "", false, blocked == null)) {
            runAssetManifest(selectedEcsGame);
        }
        taskTooltip(blocked);
        if (ImGui.menuItem("Make Clips...", "", false, blocked == null)) {
            startMakeClips(selectedEcsGame);
        }
        taskTooltip(blocked);
        boolean tiledTypes = selectedEcsGame != null && GradleTaskRunner.hasTiledTypes(selectedEcsGame);
        if (ImGui.menuItem("Tiled Types", "", false, blocked == null && tiledTypes)) {
            runTiledTypes(selectedEcsGame);
        }
        taskTooltip(blocked != null ? blocked
                : tiledTypes ? null : "This game has no tiledTypes task (core/build.gradle).");
        ImGui.separator();
        if (ImGui.beginMenu("Build", selectedEcsGame != null)) {   // F-066
            for (ReleaseTarget t : ReleaseTarget.values()) {
                if (ImGui.menuItem(t.label() + "...")) {
                    openBuild(t);
                }
            }
            ImGui.endMenu();
        }
        String cleanBlocked = selectedEcsGame == null ? "Open a game first."
                : taskRunner.isRunning() || androidPlay.active() ? "A task is running; wait for it or stop it." : null;
        if (ImGui.menuItem("Clean Build Files", "", false, cleanBlocked == null)) {   // F-066 amendment
            cleanGameBuild(selectedEcsGame);
        }
        taskTooltip(cleanBlocked != null ? cleanBlocked : "Deletes the build/ folders of " + selectedEcsGame.name()
                + " (Gradle clean); releases/ is kept. The next Play compiles from scratch.");
    }

    /** Tasks › Clean Build Files: Gradle clean for the open game's modules. */
    private void cleanGameBuild(ProjectInspector.GameProject game) {
        try {
            taskRunner.cleanGame(projectInspection, game);
            taskOutputOpen.set(true);
        } catch (IOException | IllegalArgumentException | IllegalStateException e) {
            manifestProblem = "Build files were not cleaned (" + e.getMessage() + ").";
            LOG.warn(manifestProblem, e);
        }
    }

    private static void taskTooltip(String reason) {
        if (reason != null && ImGui.isItemHovered(imgui.flag.ImGuiHoveredFlags.AllowWhenDisabled)) {
            ImGui.setTooltip(reason);
        }
    }

    /** Tasks › Update Manifest and the Assets panel's button (F-054). */
    private void runAssetManifest(ProjectInspector.GameProject game) {
        if (game == null || projectInspection == null || game.builtInDemo() || taskRunner.isRunning()) {
            return;
        }
        manifestProblem = null;
        try {
            taskRunner.updateManifest(projectInspection, game);
            manifestTaskVersion = taskRunner.taskVersion();
        } catch (IOException | IllegalArgumentException | IllegalStateException e) {
            manifestProblem = "The manifest was not updated (" + e.getMessage() + "). Run: gradlew assetManifest -Pgame="
                    + game.name();
            LOG.warn(manifestProblem, e);
        }
    }

    /** Tasks › Tiled Types (F-054). */
    private void runTiledTypes(ProjectInspector.GameProject game) {
        manifestProblem = null;
        try {
            taskRunner.updateTiledTypes(projectInspection, game);
        } catch (IOException | IllegalArgumentException | IllegalStateException e) {
            manifestProblem = "Tiled types were not written (" + e.getMessage() + ").";
            LOG.warn(manifestProblem, e);
        }
    }

    /**
     * Runs assetManifest (when files were added, renamed or removed), tiledTypes and componentSchema after prefab
     * files changed (F-053), as one Gradle run. While another task or the game runs, it waits.
     */
    private void runPrefabTasks() {
        if (!prefabTasksPending || prefabs == null || selectedEcsGame == null || projectInspection == null) {
            return;
        }
        if (taskRunner.isRunning()) {
            if (!prefabTasksWaiting) {
                prefabs.note("Saved. The manifest, Tiled types and component schema update when the running task "
                        + "or game stops.");
                prefabTasksWaiting = true;
            }
            return;
        }
        try {
            taskRunner.updatePrefabOutputs(projectInspection, selectedEcsGame, prefabManifestPending);
            componentSchemaTaskVersion = taskRunner.taskVersion();
            if (prefabManifestPending) {
                manifestTaskVersion = taskRunner.taskVersion();
            }
            if (prefabTasksWaiting) {
                prefabs.note(null);
            }
        } catch (IOException | IllegalArgumentException | IllegalStateException e) {
            componentSchemaProblem = "The prefab was saved, but its Gradle tasks did not start (" + e.getMessage()
                    + "). Run: gradlew assetManifest -Pgame=" + selectedEcsGame.name() + " and "
                    + selectedEcsGame.gradlePath() + ":core:tiledTypes";
            LOG.warn(componentSchemaProblem, e);
        }
        prefabTasksPending = false;
        prefabManifestPending = false;
        prefabTasksWaiting = false;
    }

    // ---- Map tabs (F-056) ----

    private static String mapWindowId(MapEditorPanel panel) {
        return "###map:" + panel.file();
    }

    private void drawMaps() {
        OpenMap close = null;
        for (OpenMap map : List.copyOf(openMaps)) {
            MapEditorPanel panel = map.panel();
            String title = (map.pinned() != null ? Icons.label(Icons.MAP, "Pinned: ") + map.pinned().file()
                    .getFileName() : Icons.label(Icons.MAP, "Map: ") + panel.file().getFileName())
                    + (panel.dirty() ? " *" : "")
                    + tabState(panel.readOnly(), panel.saveBlockedReason(), panel.edited()) + mapWindowId(panel);
            if (sceneDockId != 0) {
                ImGui.setNextWindowDockID(sceneDockId, ImGuiCond.FirstUseEver);
            }
            ImBoolean open = new ImBoolean(true);
            ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 4f, 4f);
            boolean visible = ImGui.begin(title, open);
            ImGui.popStyleVar();
            if (visible) {
                if (map.pinned() != null) {
                    ProjectInspector.GameProject game = map.game();
                    map.pinned().drawHeader(panel.dirty(), panel.saveBlockedReason(), file -> {
                        updateManifestFor(game, "baked map");
                        openMap(game, file);
                    });
                }
                panel.draw(map.host());
                if (panel.focused()) {
                    activeMap = map;
                    activeTable = null;
                    activeMaterial = null;
                    activeParticle = null;
                    activeUiLayout = null;
                    activeInput = null;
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
            Log.get("editor.map").info("Opened map " + map.panel().file());
            activeMap = map;
            mapProblem = null;
        } catch (IOException | RuntimeException e) {
            mapProblem = "Could not open " + normalized + ": " + e.getMessage();
            LOG.warn(mapProblem, e);
        }
    }

    /**
     * F-076: a pinned level ({@code *.level.json}) in a Map tab: the level generated with the game's steps and the
     * changes applied, as a working map; saving the tab writes the changes to the file.
     */
    private void openPinnedLevel(ProjectInspector.GameProject game, Path file) {
        Path normalized = file.toAbsolutePath().normalize();
        for (OpenMap map : openMaps) {
            if (map.pinned() != null && map.pinned().file().equals(normalized)) {
                ImGui.setWindowFocus(mapWindowId(map.panel()));
                activeMap = map;
                return;
            }
        }
        PinnedLevelSession session = null;
        try {
            session = PinnedLevelSession.open(normalized, () -> roomSetManifest(game), levelgenSteps(game).registry());
            MapEditorPanel panel = MapEditorPanel.open(session.workMap(), previewResolutionFor(game),
                    game.builtInDemo() ? DEMO_NOT_SAVED : null);
            panel.afterSave(session::save);
            OpenMap map = new OpenMap(panel, game, mapHost(game), session);
            openMaps.add(map);
            Log.get("editor.levelgen").info("Opened pinned level " + normalized + " (" + session.orphans().size()
                    + " orphaned change(s))");
            activeMap = map;
            mapProblem = null;
        } catch (IOException | RuntimeException e) {
            if (session != null) {
                session.dispose();
            }
            mapProblem = "Could not open the pinned level " + normalized.getFileName() + ": " + e.getMessage();
            LOG.warn(mapProblem, e);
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
            public List<String> prefabIds() {
                return mapPrefabIds(game);
            }

            @Override
            public ComponentSchemaDocument componentSchema() {
                return mapComponentSchema(game);
            }

            @Override
            public com.badlogic.gdx.graphics.g2d.TextureRegion region(String regionId) {
                return mapRegion(game, regionId);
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
                    LOG.warn(workspaceProblem, e);
                }
            }
        };
    }

    // ---- F-074: map objects ----

    private record CachedIds(long at, List<String> ids) {
    }

    private record CachedSchema(java.nio.file.attribute.FileTime modified, ComponentSchemaDocument schema) {
    }

    private final Map<Path, CachedIds> mapPrefabIds = new java.util.HashMap<>();
    private final Map<Path, CachedSchema> mapSchemas = new java.util.HashMap<>();
    private final Map<String, java.util.Optional<com.badlogic.gdx.graphics.g2d.TextureRegion>> mapRegions =
            new java.util.HashMap<>();

    /** The game's prefab ids, read again at most every two seconds. */
    private List<String> mapPrefabIds(ProjectInspector.GameProject game) {
        Path root = game.root().toAbsolutePath().normalize();
        CachedIds cached = mapPrefabIds.get(root);
        long now = System.currentTimeMillis();
        if (cached == null || now - cached.at() > 2000L) {
            List<String> ids;
            try {
                ids = new PrefabStore(GameManifest.assetsDirFor(game),
                        GeneratedGameProjectManager.RecycleBin.desktop()).ids();
            } catch (IOException e) {
                ids = List.of();
            }
            cached = new CachedIds(now, List.copyOf(ids));
            mapPrefabIds.put(root, cached);
        }
        return cached.ids();
    }

    /** The game's component schema file, read again when it changes; null when it was never built. */
    private ComponentSchemaDocument mapComponentSchema(ProjectInspector.GameProject game) {
        if (selectedEcsGame != null && selectedEcsGame.root().equals(game.root()) && componentSchema != null) {
            return componentSchema;
        }
        Path file = ComponentSchemaDocument.fileFor(game);
        try {
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                return null;
            }
            java.nio.file.attribute.FileTime modified = Files.getLastModifiedTime(file);
            CachedSchema cached = mapSchemas.get(file);
            if (cached == null || !cached.modified().equals(modified)) {
                cached = new CachedSchema(modified, ComponentSchemaDocument.read(file));
                mapSchemas.put(file, cached);
            }
            return cached.schema();
        } catch (IOException e) {
            return null;
        }
    }

    /** A region of the game's textures or atlases ({@code atlas/region}) for prefab sprites on the map canvas. */
    private com.badlogic.gdx.graphics.g2d.TextureRegion mapRegion(ProjectInspector.GameProject game, String id) {
        AnimationAssets assets = animationAssetsFor(game);
        if (assets == null) {
            return null;
        }
        // the generation changes when the assets are reloaded (and their textures disposed)
        String key = game.root().toAbsolutePath().normalize() + "|" + assets.generation() + "|" + id;
        java.util.Optional<com.badlogic.gdx.graphics.g2d.TextureRegion> cached = mapRegions.get(key);
        if (cached != null) {
            return cached.orElse(null);
        }
        com.badlogic.gdx.graphics.g2d.TextureRegion region = null;
        {
            try {
                int slash = id.indexOf('/');
                if (slash < 0) {
                    region = assets.region(id);
                } else {
                    region = assets.get(id.substring(0, slash), com.badlogic.gdx.graphics.g2d.TextureAtlas.class)
                            .findRegion(id.substring(slash + 1));
                }
            } catch (RuntimeException e) {
                region = null;   // not drawn; the scene and prefab checks report broken sprites
            }
        }
        mapRegions.put(key, java.util.Optional.ofNullable(region));
        return region;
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
                if (!java.util.Objects.equals(animationProblem, e.getMessage())) {
                    LOG.warn("Animation assets unavailable: " + e.getMessage(), e);   // asked for every frame
                }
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
            String title = Icons.label(Icons.ANIMATION,
                    AnimationFiles.isAsm(panel.file()) ? "State Machine: " : "Clips: ")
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
                    activeMaterial = null;
                    activeParticle = null;
                    activeUiLayout = null;
                    activeInput = null;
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
                activeMaterial = null;
                activeParticle = null;
                activeUiLayout = null;
                activeInput = null;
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
        Log.get("editor.animation").info("Opened animation " + animation.panel().file());
        activeAnimation = animation;
        activeTable = null;
        activeMaterial = null;
        activeParticle = null;
        activeUiLayout = null;
        activeInput = null;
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
                    LOG.warn(workspaceProblem, e);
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
                LOG.warn(animationProblem, ex);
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

    // ---- F-059: Material tabs ----

    private static String materialWindowId(MaterialPanel panel) {
        return "###material:" + panel.key();
    }

    /** The game's manifest for its Material tabs, read once until a task changes it; null when unreadable. */
    private GameManifest materialManifest(ProjectInspector.GameProject game) {
        if (game == null) {
            return null;
        }
        Path root = game.root().toAbsolutePath().normalize();
        GameManifest manifest = materialManifests.get(root);
        if (manifest == null) {
            try {
                manifest = GameManifest.read(game);
                materialManifests.put(root, manifest);
            } catch (IOException e) {
                return null;
            }
        }
        return manifest;
    }

    /** The game's {@code *.material.json} files, sorted. */
    private static List<Path> materialFiles(Path assetsDir) {
        if (!Files.isDirectory(assetsDir)) {
            return List.of();
        }
        try (java.util.stream.Stream<Path> walk = Files.walk(assetsDir)) {
            return walk.filter(p -> p.getFileName().toString().toLowerCase(java.util.Locale.ROOT)
                    .endsWith(".material.json")).sorted().toList();
        } catch (IOException | java.io.UncheckedIOException e) {
            return List.of();
        }
    }

    private void drawMaterials() {
        OpenMaterial close = null;
        for (OpenMaterial material : List.copyOf(openMaterials)) {
            MaterialPanel panel = material.panel();
            String title = Icons.label(Icons.LAYERS, "Material: ") + panel.title() + (panel.dirty() ? " *" : "")
                    + (panel.builtInId() != null ? " (built-in)"
                            : tabState(panel.readOnly(), panel.saveBlockedReason(), panel.edited()))
                    + materialWindowId(panel);
            if (sceneDockId != 0) {
                ImGui.setNextWindowDockID(sceneDockId, ImGuiCond.FirstUseEver);
            }
            if (screenshotRun != null && material == screenshotMaterial) {
                ImGui.setNextWindowFocus();   // F-059: the screenshot shows this tab
            }
            ImBoolean open = new ImBoolean(true);
            ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 4f, 4f);
            boolean visible = ImGui.begin(title, open);
            ImGui.popStyleVar();
            if (visible) {
                panel.draw(material.host());
                if (panel.focused()) {
                    activeMaterial = material;
                    activeParticle = null;
                    activeUiLayout = null;
                    activeInput = null;
                    activeAnimation = null;
                    activeTable = null;
                    activeMap = null;
                    prefabActive = false;
                }
            }
            ImGui.end();
            if (!open.get()) {
                close = material;
            }
        }
        if (close != null) {
            requestCloseMaterial(close);
        }
    }

    private boolean materialsDirty() {
        for (OpenMaterial material : openMaterials) {
            if (material.panel().dirty()) {
                return true;
            }
        }
        return false;
    }

    private void focusMaterial(OpenMaterial material) {
        ImGui.setWindowFocus(materialWindowId(material.panel()));
        activeMaterial = material;
        activeParticle = null;
        activeUiLayout = null;
        activeInput = null;
        activeAnimation = null;
        activeTable = null;
        activeMap = null;
    }

    /** Opens a game material in a tab (File › Open Material, Assets, the Inspector). */
    private void openMaterial(ProjectInspector.GameProject game, Path file) {
        Path normalized = file.toAbsolutePath().normalize();
        for (OpenMaterial material : openMaterials) {
            if (normalized.equals(material.panel().file())) {
                focusMaterial(material);
                return;
            }
        }
        MaterialPanel panel = MaterialPanel.open(normalized, game.builtInDemo() ? DEMO_NOT_SAVED : null,
                GameManifest.assetsDirFor(game));
        OpenMaterial material = new OpenMaterial(panel, game, materialHost(game));
        openMaterials.add(material);
        Log.get("editor.material").info("Opened material " + normalized);
        focusMaterial(material);
    }

    /** Opens a built-in material read-only (File › Open Built-in Material, the Inspector). */
    private void openBuiltInMaterial(ProjectInspector.GameProject game, String id) {
        for (OpenMaterial material : openMaterials) {
            if (id.equals(material.panel().builtInId())) {
                focusMaterial(material);
                return;
            }
        }
        MaterialPanel panel = MaterialPanel.builtIn(id, game == null ? null : GameManifest.assetsDirFor(game));
        OpenMaterial material = new OpenMaterial(panel, game, materialHost(game));
        openMaterials.add(material);
        Log.get("editor.material").info("Opened built-in material " + id);
        focusMaterial(material);
    }

    /** Opens the material a {@code Sprite.materialId} names: built in, or a manifest entry of the game. */
    private void openMaterialById(ProjectInspector.GameProject game, String id) {
        if (MaterialTemplates.isBuiltIn(id)) {
            openBuiltInMaterial(game, id);
            return;
        }
        GameManifest manifest = materialManifest(game);
        GameManifest.Entry entry = manifest == null ? null : manifest.entry(id);
        if (entry == null) {
            sceneProblem = "No material " + id + " in the game's manifest (run Update Manifest).";
            return;
        }
        openMaterial(game, GameManifest.assetsDirFor(game).resolve(entry.path()));
    }

    private MaterialPanel.Host materialHost(ProjectInspector.GameProject game) {
        return new MaterialPanel.Host() {
            @Override
            public Path assetsDir() {
                return game == null ? null : GameManifest.assetsDirFor(game);
            }

            @Override
            public String materialIdFor(Path file) {
                Path assets = GameManifest.assetsDirFor(game).toAbsolutePath().normalize();
                String rel = assets.relativize(file.toAbsolutePath().normalize()).toString().replace('\\', '/');
                GameManifest manifest = materialManifest(game);
                if (manifest != null) {
                    for (GameManifest.Entry e : manifest.entries()) {
                        if (e.path().equals(rel)) {
                            return e.id();
                        }
                    }
                }
                return dev.ember2d.tools.assets.ManifestTool.idFor(assets, rel, java.util.Set.of());
            }

            @Override
            public Path fileFor(String assetId) {
                GameManifest manifest = materialManifest(game);
                GameManifest.Entry entry = manifest == null ? null : manifest.entry(assetId);
                return entry == null ? null : GameManifest.assetsDirFor(game).resolve(entry.path());
            }

            @Override
            public List<String> idsOfType(String type) {
                GameManifest manifest = materialManifest(game);
                return manifest == null ? List.of() : manifest.ids(type).stream().sorted().toList();
            }

            @Override
            public String externalShaderEditor() {
                return workspaceState.ui().externalShaderEditor();
            }

            @Override
            public void saved(Path file) {
                if (game != null && selectedEcsGame != null && game.root().equals(selectedEcsGame.root())) {
                    sceneView.refresh();   // F-050: the Scene View draws the saved material
                }
            }

            @Override
            public void copyAsNew(String builtInId) {
                startNewMaterial(game, MaterialTemplates.forBuiltIn(builtInId));
            }

            @Override
            public float pixelsPerUnit() {
                return game == null ? 16f : previewResolutionFor(game).pixelsPerUnit();
            }
        };
    }

    private void startNewMaterial(ProjectInspector.GameProject game, MaterialTemplates.Template template) {
        if (game == null || game.builtInDemo()) {
            return;
        }
        newMaterialGame = game;
        newMaterialDialog.open(GameManifest.assetsDirFor(game), template);
    }

    private void drawMaterialDialogs() {
        if (newMaterialGame != null) {
            ProjectInspector.GameProject game = newMaterialGame;
            newMaterialDialog.draw(created -> {
                Log.get("editor.material").info("Created material " + created.material() + " ("
                        + created.materialId() + ")");
                updateManifestFor(game, "material");
                openMaterial(game, created.material());
            });
        }
    }

    private void requestCloseMaterial(OpenMaterial material) {
        if (material.panel().dirty()) {
            pendingCloseMaterial = material;
            openConfirmation(ConfirmationAction.CLOSE_MATERIAL);
        } else {
            closeMaterial(material);
        }
    }

    private void closeMaterial(OpenMaterial material) {
        material.panel().dispose();
        openMaterials.remove(material);
        if (activeMaterial == material) {
            activeMaterial = null;
            activeParticle = null;
        }
    }

    /** Under a Sprite's fields: Edit Material for its {@code materialId} (F-059). */
    private void drawMaterialLink(List<TypedFieldEditor.Row> rows) {
        if (!"Sprite".equals(selectedComponentType) || selectedEcsGame == null) {
            return;
        }
        for (TypedFieldEditor.Row row : rows) {
            if (!"materialId".equals(row.name()) || row.valueJson() == null) {
                continue;
            }
            String v = row.valueJson().trim();
            if (v.length() < 3 || !v.startsWith("\"") || !v.endsWith("\"")) {
                return;
            }
            String id = v.substring(1, v.length() - 1);
            boolean builtIn = MaterialTemplates.isBuiltIn(id);
            if (ImGui.smallButton(Icons.label(Icons.LAYERS, builtIn ? "Open Material" : "Edit Material"))) {
                openMaterialById(selectedEcsGame, id);
            }
            ImGui.setItemTooltip("Opens " + id + " in a Material tab");
            return;
        }
    }

    // ---- F-061: Particle tabs ----

    private static String particleWindowId(ParticlePanel panel) {
        return "###particle:" + panel.file();
    }

    private static List<Path> particleFiles(Path assets) {
        try (java.util.stream.Stream<Path> walk = Files.walk(assets)) {
            return walk.filter(p -> p.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".p"))
                    .filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)).sorted().toList();
        } catch (IOException | java.io.UncheckedIOException e) {
            return List.of();
        }
    }

    private void drawParticles() {
        OpenParticle close = null;
        for (OpenParticle particle : List.copyOf(openParticles)) {
            ParticlePanel panel = particle.panel();
            String title = Icons.label(Icons.SUN, "Particles: ") + panel.title() + (panel.dirty() ? " *" : "")
                    + tabState(panel.readOnly(), panel.saveBlockedReason(), panel.edited())
                    + particleWindowId(panel);
            if (sceneDockId != 0) {
                ImGui.setNextWindowDockID(sceneDockId, ImGuiCond.FirstUseEver);
            }
            if (screenshotRun != null && particle == screenshotParticle) {
                ImGui.setNextWindowFocus();   // F-061: the screenshot shows this tab
            }
            ImBoolean open = new ImBoolean(true);
            ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 4f, 4f);
            boolean visible = ImGui.begin(title, open);
            ImGui.popStyleVar();
            if (visible) {
                panel.draw(particle.host());
                if (panel.focused()) {
                    activeParticle = particle;
                    activeUiLayout = null;
                    activeInput = null;
                    activeMaterial = null;
                    activeAnimation = null;
                    activeTable = null;
                    activeMap = null;
                    prefabActive = false;
                }
            }
            ImGui.end();
            if (!open.get()) {
                close = particle;
            }
        }
        if (close != null) {
            requestCloseParticle(close);
        }
    }

    private boolean particlesDirty() {
        for (OpenParticle particle : openParticles) {
            if (particle.panel().dirty()) {
                return true;
            }
        }
        return false;
    }

    private void focusParticle(OpenParticle particle) {
        ImGui.setWindowFocus(particleWindowId(particle.panel()));
        activeParticle = particle;
        activeUiLayout = null;
        activeInput = null;
        activeMaterial = null;
        activeAnimation = null;
        activeTable = null;
        activeMap = null;
    }

    /** Opens a particle effect in a tab (File › Open Particle Effect, Assets, the Inspector, New Particle Effect). */
    private void openParticle(ProjectInspector.GameProject game, Path file) {
        Path normalized = file.toAbsolutePath().normalize();
        for (OpenParticle particle : openParticles) {
            if (normalized.equals(particle.panel().file())) {
                focusParticle(particle);
                return;
            }
        }
        ParticlePanel panel = ParticlePanel.open(normalized, game.builtInDemo() ? DEMO_NOT_SAVED : null);
        OpenParticle particle = new OpenParticle(panel, game, particleHost(game));
        openParticles.add(particle);
        Log.get("editor.particles").info("Opened particle effect " + normalized);
        focusParticle(particle);
    }

    /** Opens the effect a {@code ParticleSource.effect} names (a manifest ID, {@code fx.<name>}). */
    private void openParticleById(ProjectInspector.GameProject game, String id) {
        GameManifest.Entry entry = particleEntry(game, id);
        if (entry == null) {
            sceneProblem = "No particle effect " + id + " in the game's manifest (run Update Manifest).";
            return;
        }
        openParticle(game, GameManifest.assetsDirFor(game).resolve(entry.path()));
    }

    private GameManifest.Entry particleEntry(ProjectInspector.GameProject game, String id) {
        GameManifest manifest = materialManifest(game);
        GameManifest.Entry entry = manifest == null ? null : manifest.entry(id);
        return entry != null && "particle".equals(entry.type()) ? entry : null;
    }

    private ParticlePanel.Host particleHost(ProjectInspector.GameProject game) {
        return new ParticlePanel.Host() {
            @Override
            public Path assetsDir() {
                return GameManifest.assetsDirFor(game);
            }

            @Override
            public String effectIdFor(Path file) {
                Path assets = GameManifest.assetsDirFor(game).toAbsolutePath().normalize();
                String rel = assets.relativize(file.toAbsolutePath().normalize()).toString().replace('\\', '/');
                GameManifest manifest = materialManifest(game);
                if (manifest != null) {
                    for (GameManifest.Entry e : manifest.entries()) {
                        if (e.path().equals(rel)) {
                            return e.id();
                        }
                    }
                }
                return dev.ember2d.tools.assets.ManifestTool.idFor(assets, rel, java.util.Set.of());
            }

            @Override
            public float pixelsPerUnit() {
                return previewResolutionFor(game).pixelsPerUnit();
            }

            @Override
            public float viewWidth() {
                return previewResolutionFor(game).worldWidth(1f);
            }

            @Override
            public float viewHeight() {
                return previewResolutionFor(game).worldHeight(1f);
            }

            @Override
            public void saved(Path file) {
                if (selectedEcsGame != null && game.root().equals(selectedEcsGame.root())) {
                    sceneView.refresh();   // F-061: the Scene View plays the saved effect
                }
            }
        };
    }

    private void startNewParticle(ProjectInspector.GameProject game) {
        if (game == null || game.builtInDemo()) {
            return;
        }
        newParticleGame = game;
        newParticleName.set("");
        newParticleProblem = null;   // the dialog opens on the next frame, outside the menu
    }

    /** File › New Particle Effect… (F-061, decision 4A): a preset copied into {@code fx/}, then the manifest. */
    private void drawParticleDialog() {
        if (newParticleGame != null && !ImGui.isPopupOpen("New Particle Effect###newParticle")) {
            ImGui.openPopup("New Particle Effect###newParticle");
        }
        if (!ImGui.beginPopupModal("New Particle Effect###newParticle", imgui.flag.ImGuiWindowFlags.AlwaysAutoResize)) {
            return;
        }
        ProjectInspector.GameProject game = newParticleGame;
        if (game == null) {
            ImGui.closeCurrentPopup();
            ImGui.endPopup();
            return;
        }
        Path assets = GameManifest.assetsDirFor(game);
        ImGui.text("Copies a preset into " + ParticlePresets.FOLDER + "/ and adds it to the manifest as fx.<name>.");
        ImGui.setNextItemWidth(ImGui.getFontSize() * 10f);
        ImGui.combo("Preset", newParticlePreset, ParticlePresets.names().toArray(new String[0]));
        ImGui.setNextItemWidth(ImGui.getFontSize() * 14f);
        ImGui.inputTextWithHint("Name", "embers", newParticleName);
        String name = newParticleName.get().trim();
        String problem = name.isEmpty() ? null : ParticlePresets.nameProblem(name, assets);
        if (problem != null) {
            Theme.warning(problem);
        } else if (!name.isEmpty()) {
            ImGui.textDisabled(ParticlePresets.FOLDER + "/" + name + ".p  ->  fx." + name);
        }
        if (newParticleProblem != null) {
            Theme.error(newParticleProblem);
        }
        ImGui.beginDisabled(name.isEmpty() || problem != null);
        if (ImGui.button("Create")) {
            String preset = ParticlePresets.names().get(newParticlePreset.get());
            try {
                Path created = ParticlePresets.create(preset, name, assets);
                Log.get("editor.particles").info("Created particle effect " + created + " from preset " + preset);
                newParticleGame = null;
                ImGui.closeCurrentPopup();
                updateManifestFor(game, "particle effect");
                openParticle(game, created);
            } catch (IOException | RuntimeException e) {
                newParticleProblem = "Not created: " + e.getMessage();
                Log.get("editor.particles").warn(newParticleProblem, e);
            }
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        if (ImGui.button("Cancel")) {
            newParticleGame = null;
            ImGui.closeCurrentPopup();
        }
        ImGui.endPopup();
    }

    private void requestCloseParticle(OpenParticle particle) {
        if (particle.panel().dirty()) {
            pendingCloseParticle = particle;
            openConfirmation(ConfirmationAction.CLOSE_PARTICLE);
        } else {
            closeParticle(particle);
        }
    }

    private void closeParticle(OpenParticle particle) {
        particle.panel().dispose();
        openParticles.remove(particle);
        if (activeParticle == particle) {
            activeParticle = null;
        }
    }

    /** Under a ParticleSource's fields: Edit effect for its {@code effect} ID (F-061). */
    private void drawParticleLink(List<TypedFieldEditor.Row> rows) {
        if (!"ParticleSource".equals(selectedComponentType) || selectedEcsGame == null) {
            return;
        }
        for (TypedFieldEditor.Row row : rows) {
            if (!"effect".equals(row.name()) || row.valueJson() == null) {
                continue;
            }
            String v = row.valueJson().trim();
            if (v.length() < 3 || !v.startsWith("\"") || !v.endsWith("\"")) {
                return;
            }
            String id = v.substring(1, v.length() - 1);
            boolean known = particleEntry(selectedEcsGame, id) != null;
            ImGui.beginDisabled(!known);
            if (ImGui.smallButton(Icons.label(Icons.SUN, "Edit effect"))) {
                openParticleById(selectedEcsGame, id);
            }
            ImGui.endDisabled();
            if (!known) {
                ImGui.sameLine();
                Theme.warning(id + " is not a particle effect in the manifest");
            } else {
                ImGui.setItemTooltip("Opens " + id + " in a Particle tab");
            }
            return;
        }
    }

    // ---- F-062: UI Layout tabs ----

    private static String uiLayoutWindowId(UiLayoutPanel panel) {
        return "###uilayout:" + panel.file();
    }

    private static List<Path> uiLayoutFiles(Path assets) {
        try (java.util.stream.Stream<Path> walk = Files.walk(assets)) {
            return walk.filter(p -> p.getFileName().toString().toLowerCase(java.util.Locale.ROOT)
                            .endsWith(UiLayoutTemplates.SUFFIX))
                    .filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)).sorted().toList();
        } catch (IOException | java.io.UncheckedIOException e) {
            return List.of();
        }
    }

    private void drawUiLayouts() {
        OpenUiLayout close = null;
        for (OpenUiLayout layout : List.copyOf(openUiLayouts)) {
            UiLayoutPanel panel = layout.panel();
            String title = Icons.label(Icons.LAYERS, "UI: ") + panel.title() + (panel.dirty() ? " *" : "")
                    + tabState(panel.readOnly(), panel.saveBlockedReason(), panel.edited())
                    + uiLayoutWindowId(panel);
            if (sceneDockId != 0) {
                ImGui.setNextWindowDockID(sceneDockId, ImGuiCond.FirstUseEver);
            }
            if (screenshotRun != null && layout == screenshotUiLayout) {
                ImGui.setNextWindowFocus();   // F-062: the screenshot shows this tab
            }
            ImBoolean open = new ImBoolean(true);
            ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 4f, 4f);
            boolean visible = ImGui.begin(title, open);
            ImGui.popStyleVar();
            if (visible) {
                panel.draw(layout.host());
                if (panel.focused()) {
                    activeUiLayout = layout;
                    activeInput = null;
                    activeParticle = null;
                    activeMaterial = null;
                    activeAnimation = null;
                    activeTable = null;
                    activeMap = null;
                    prefabActive = false;
                }
            }
            ImGui.end();
            if (!open.get()) {
                close = layout;
            }
        }
        if (close != null) {
            requestCloseUiLayout(close);
        }
    }

    private boolean uiLayoutsDirty() {
        for (OpenUiLayout layout : openUiLayouts) {
            if (layout.panel().dirty()) {
                return true;
            }
        }
        return false;
    }

    private void focusUiLayout(OpenUiLayout layout) {
        ImGui.setWindowFocus(uiLayoutWindowId(layout.panel()));
        activeUiLayout = layout;
        activeInput = null;
        activeParticle = null;
        activeMaterial = null;
        activeAnimation = null;
        activeTable = null;
        activeMap = null;
    }

    /** Opens a UI layout in a tab (File › Open UI Layout, Assets, New UI Layout). */
    private void openUiLayout(ProjectInspector.GameProject game, Path file) {
        Path normalized = file.toAbsolutePath().normalize();
        for (OpenUiLayout layout : openUiLayouts) {
            if (normalized.equals(layout.panel().file())) {
                focusUiLayout(layout);
                return;
            }
        }
        UiLayoutPanel panel = UiLayoutPanel.open(normalized, game.builtInDemo() ? DEMO_NOT_SAVED : null);
        OpenUiLayout layout = new OpenUiLayout(panel, game, uiLayoutHost(game));
        openUiLayouts.add(layout);
        Log.get("editor.uilayout").info("Opened UI layout " + normalized);
        focusUiLayout(layout);
    }

    /** Opens the layout with a manifest ID ({@code ui.<name>}); the screenshot run. */
    private void openUiLayoutById(ProjectInspector.GameProject game, String id) {
        GameManifest manifest = materialManifest(game);
        GameManifest.Entry entry = manifest == null ? null : manifest.entry(id);
        if (entry == null || !"ui".equals(entry.type())) {
            sceneProblem = "No UI layout " + id + " in the game's manifest (run Update Manifest).";
            return;
        }
        openUiLayout(game, GameManifest.assetsDirFor(game).resolve(entry.path()));
    }

    private UiLayoutPanel.Host uiLayoutHost(ProjectInspector.GameProject game) {
        return new UiLayoutPanel.Host() {
            @Override
            public Path assetsDir() {
                return GameManifest.assetsDirFor(game);
            }

            @Override
            public Path gameRoot() {
                return game.root();
            }

            @Override
            public String layoutIdFor(Path file) {
                Path assets = GameManifest.assetsDirFor(game).toAbsolutePath().normalize();
                String rel = assets.relativize(file.toAbsolutePath().normalize()).toString().replace('\\', '/');
                GameManifest manifest = materialManifest(game);
                if (manifest != null) {
                    for (GameManifest.Entry e : manifest.entries()) {
                        if (e.path().equals(rel)) {
                            return e.id();
                        }
                    }
                }
                return null;
            }

            @Override
            public UiLayoutPanel.PreviewSettings settings() {
                WorkspaceStore.UiLayoutPreview p = workspaceState.uiLayoutPreview(game.root());
                return new UiLayoutPanel.PreviewSettings(p.profile(), p.portrait(), p.language(), p.freeWidth(),
                        p.freeHeight());
            }

            @Override
            public void settingsChanged(UiLayoutPanel.PreviewSettings s) {
                saveUiLayoutPreview(game, new WorkspaceStore.UiLayoutPreview(s.profile(), s.portrait(), s.language(),
                        s.freeWidth(), s.freeHeight()));
            }

            @Override
            public void saved(Path file) {
                Log.get("editor.uilayout").info("UI layout saved; a running game restarts its scene (hot reload)");
            }
        };
    }

    /** F-062: the UI Layout tab's profile, orientation and language, remembered per game. */
    private void saveUiLayoutPreview(ProjectInspector.GameProject game, WorkspaceStore.UiLayoutPreview value) {
        WorkspaceStore.WorkspaceState updated = workspaceState.withUiLayoutPreview(game.root(), value);
        workspaceState = updated;
        if (workspaceProblem != null || !keepSettings) {
            return;   // never overwrite a workspace file that could not be read
        }
        try {
            workspaceStore.save(updated);
        } catch (IOException | SecurityException e) {
            workspaceProblem = "Could not save the UI layout preview settings: " + e.getMessage();
            LOG.warn(workspaceProblem, e);
        }
    }

    private void startNewUiLayout(ProjectInspector.GameProject game) {
        if (game == null || game.builtInDemo()) {
            return;
        }
        newUiLayoutGame = game;
        newUiLayoutName.set("");
        newUiLayoutProblem = null;   // the dialog opens on the next frame, outside the menu
    }

    /** File › New UI Layout… (F-062): a template written to {@code ui/<name>.ui.json}, then the manifest. */
    private void drawUiLayoutDialog() {
        if (newUiLayoutGame != null && !ImGui.isPopupOpen("New UI Layout###newUiLayout")) {
            ImGui.openPopup("New UI Layout###newUiLayout");
        }
        if (!ImGui.beginPopupModal("New UI Layout###newUiLayout", imgui.flag.ImGuiWindowFlags.AlwaysAutoResize)) {
            return;
        }
        ProjectInspector.GameProject game = newUiLayoutGame;
        if (game == null) {
            ImGui.closeCurrentPopup();
            ImGui.endPopup();
            return;
        }
        Path assets = GameManifest.assetsDirFor(game);
        ImGui.text("Writes " + UiLayoutTemplates.FOLDER + "/<name>" + UiLayoutTemplates.SUFFIX
                + " and adds it to the manifest as ui.<name>.");
        ImGui.setNextItemWidth(ImGui.getFontSize() * 10f);
        ImGui.combo("Template", newUiLayoutTemplate, UiLayoutTemplates.names().toArray(new String[0]));
        ImGui.setNextItemWidth(ImGui.getFontSize() * 14f);
        ImGui.inputTextWithHint("Name", "main_menu", newUiLayoutName);
        String name = newUiLayoutName.get().trim();
        String problem = name.isEmpty() ? null : UiLayoutTemplates.nameProblem(name, assets);
        if (problem != null) {
            Theme.warning(problem);
        } else if (!name.isEmpty()) {
            ImGui.textDisabled(UiLayoutTemplates.FOLDER + "/" + name + UiLayoutTemplates.SUFFIX + "  ->  ui." + name);
        }
        if (newUiLayoutProblem != null) {
            Theme.error(newUiLayoutProblem);
        }
        ImGui.beginDisabled(name.isEmpty() || problem != null);
        if (ImGui.button("Create")) {
            String template = UiLayoutTemplates.names().get(newUiLayoutTemplate.get());
            try {
                Path created = UiLayoutTemplates.create(template, name, assets);
                Log.get("editor.uilayout").info("Created UI layout " + created + " from template " + template);
                newUiLayoutGame = null;
                ImGui.closeCurrentPopup();
                updateManifestFor(game, "UI layout");
                openUiLayout(game, created);
            } catch (IOException | RuntimeException e) {
                newUiLayoutProblem = "Not created: " + e.getMessage();
                Log.get("editor.uilayout").warn(newUiLayoutProblem, e);
            }
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        if (ImGui.button("Cancel")) {
            newUiLayoutGame = null;
            ImGui.closeCurrentPopup();
        }
        ImGui.endPopup();
    }

    // ---- F-063: the Input tab ----

    private static String inputWindowId(InputPanel panel) {
        return "###input:" + panel.file();
    }

    /** The game's input file: {@code input.json} at the root of its assets. */
    private static Path inputFile(ProjectInspector.GameProject game) {
        return GameManifest.assetsDirFor(game).resolve("input.json");
    }

    private void drawInputs() {
        OpenInput close = null;
        for (OpenInput input : List.copyOf(openInputs)) {
            InputPanel panel = input.panel();
            String title = Icons.label(Icons.SETTINGS, "Input: ") + panel.title() + (panel.dirty() ? " *" : "")
                    + tabState(panel.readOnly(), panel.saveBlockedReason(), panel.edited())
                    + inputWindowId(panel);
            if (sceneDockId != 0) {
                ImGui.setNextWindowDockID(sceneDockId, ImGuiCond.FirstUseEver);
            }
            if (screenshotRun != null && input == screenshotInput) {
                ImGui.setNextWindowFocus();   // F-063: the screenshot shows this tab
            }
            ImBoolean open = new ImBoolean(true);
            ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 4f, 4f);
            boolean visible = ImGui.begin(title, open);
            ImGui.popStyleVar();
            if (visible) {
                panel.draw(input.host());
                if (panel.focused()) {
                    activeInput = input;
                    activeUiLayout = null;
                    activeParticle = null;
                    activeMaterial = null;
                    activeAnimation = null;
                    activeTable = null;
                    activeMap = null;
                    prefabActive = false;
                }
            }
            ImGui.end();
            if (!open.get()) {
                close = input;
            }
        }
        if (close != null) {
            requestCloseInput(close);
        }
    }

    private boolean inputsDirty() {
        for (OpenInput input : openInputs) {
            if (input.panel().dirty()) {
                return true;
            }
        }
        return false;
    }

    /** Whether an Input tab is waiting for Listen's key or mouse button (the shortcuts are off). */
    private boolean inputListening() {
        for (OpenInput input : openInputs) {
            if (input.panel().listening()) {
                return true;
            }
        }
        return false;
    }

    private void focusInput(OpenInput input) {
        ImGui.setWindowFocus(inputWindowId(input.panel()));
        activeInput = input;
        activeUiLayout = null;
        activeParticle = null;
        activeMaterial = null;
        activeAnimation = null;
        activeTable = null;
        activeMap = null;
    }

    /** Opens a game's input bindings in its Input tab (File › Open Input Bindings, Assets); one tab per game. */
    private void openInput(ProjectInspector.GameProject game, Path file) {
        Path normalized = file.toAbsolutePath().normalize();
        for (OpenInput input : openInputs) {
            if (normalized.equals(input.panel().file())) {
                focusInput(input);
                return;
            }
        }
        InputPanel panel = InputPanel.open(normalized, game.name(), game.builtInDemo() ? DEMO_NOT_SAVED : null);
        OpenInput input = new OpenInput(panel, game, file1 -> Log.get("editor.input")
                .info("Input bindings saved; a running game reads them again (hot reload)"));
        openInputs.add(input);
        Log.get("editor.input").info("Opened input bindings " + normalized);
        focusInput(input);
    }

    private void requestCloseInput(OpenInput input) {
        if (input.panel().dirty()) {
            pendingCloseInput = input;
            openConfirmation(ConfirmationAction.CLOSE_INPUT);
        } else {
            closeInput(input);
        }
    }

    private void closeInput(OpenInput input) {
        input.panel().dispose();
        openInputs.remove(input);
        if (activeInput == input) {
            activeInput = null;
        }
    }

    private void requestCloseUiLayout(OpenUiLayout layout) {
        if (layout.panel().dirty()) {
            pendingCloseUiLayout = layout;
            openConfirmation(ConfirmationAction.CLOSE_UI_LAYOUT);
        } else {
            closeUiLayout(layout);
        }
    }

    private void closeUiLayout(OpenUiLayout layout) {
        layout.panel().dispose();
        openUiLayouts.remove(layout);
        if (activeUiLayout == layout) {
            activeUiLayout = null;
        }
    }

    // ---- F-074: Room Set tabs ----

    private static String roomSetWindowId(RoomSetPanel panel) {
        return "###roomset:" + panel.file();
    }

    /** Every {@code *.rooms.json} in the game's assets. */
    private static List<Path> roomSetFiles(Path assets) {
        if (!Files.isDirectory(assets)) {
            return List.of();
        }
        try (java.util.stream.Stream<Path> files = Files.walk(assets)) {
            return files.filter(f -> f.getFileName().toString().endsWith(".rooms.json"))
                    .filter(f -> Files.isRegularFile(f, LinkOption.NOFOLLOW_LINKS)).sorted().toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    private void drawRoomSets() {
        activeRoomSet = null;
        OpenRoomSet close = null;
        for (OpenRoomSet set : List.copyOf(openRoomSets)) {
            RoomSetPanel panel = set.panel();
            String title = Icons.label(Icons.LAYERS, "Room Set: ") + panel.file().getFileName()
                    + (panel.dirty() ? " *" : "") + tabState(false, panel.saveBlockedReason(), panel.edited())
                    + roomSetWindowId(panel);
            if (sceneDockId != 0) {
                ImGui.setNextWindowDockID(sceneDockId, ImGuiCond.FirstUseEver);
            }
            ImBoolean open = new ImBoolean(true);
            ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 4f, 4f);
            boolean visible = ImGui.begin(title, open);
            ImGui.popStyleVar();
            if (visible) {
                ProjectInspector.GameProject game = set.game();
                panel.draw(() -> roomSetManifest(game));
                if (panel.focused()) {
                    activeRoomSet = set;
                }
            }
            ImGui.end();
            if (!open.get()) {
                close = set;
            }
        }
        if (close != null) {
            requestCloseRoomSet(close);
        }
    }

    private record CachedManifest(java.nio.file.attribute.FileTime modified, GameManifest manifest) {
    }

    private final Map<Path, CachedManifest> roomSetManifests = new java.util.HashMap<>();

    /** The game's manifest for its Room Set tabs, read again when the file changes. */
    private GameManifest roomSetManifest(ProjectInspector.GameProject game) {
        Path file = GameManifest.assetsDirFor(game).resolve("manifest.json");
        try {
            java.nio.file.attribute.FileTime modified = Files.getLastModifiedTime(file);
            CachedManifest cached = roomSetManifests.get(file);
            if (cached == null || !cached.modified().equals(modified)) {
                cached = new CachedManifest(modified, GameManifest.read(game));
                roomSetManifests.put(file, cached);
            }
            return cached.manifest();
        } catch (IOException e) {
            return null;
        }
    }

    private boolean roomSetsDirty() {
        for (OpenRoomSet set : openRoomSets) {
            if (set.panel().dirty()) {
                return true;
            }
        }
        return false;
    }

    /** Opens a room set in its Room Set tab (File › Open Room Set); one tab per file. */
    private void openRoomSet(ProjectInspector.GameProject game, Path file) {
        Path normalized = file.toAbsolutePath().normalize();
        for (OpenRoomSet set : openRoomSets) {
            if (normalized.equals(set.panel().file())) {
                ImGui.setWindowFocus(roomSetWindowId(set.panel()));
                return;
            }
        }
        try {
            RoomSetPanel panel = RoomSetPanel.open(normalized, game.builtInDemo() ? DEMO_NOT_SAVED : null);
            openRoomSets.add(new OpenRoomSet(panel, game));
            Log.get("editor.levelgen").info("Opened room set " + normalized);
            ImGui.setWindowFocus(roomSetWindowId(panel));
        } catch (IOException e) {
            manifestProblem = "Could not open the room set: " + e.getMessage();
            LOG.warn(manifestProblem, e);
        }
    }

    /**
     * Bake to Room's "Add to" (F-076): an open Room Set tab gets the rooms as an edit (saved with the tab); a closed
     * set file is changed and saved at once, then opened.
     */
    private void addBakedRooms(ProjectInspector.GameProject game, Path roomSet, List<String> ids) {
        Path normalized = roomSet.toAbsolutePath().normalize();
        try {
            for (OpenRoomSet set : openRoomSets) {
                if (normalized.equals(set.panel().file())) {
                    Bake.addToRoomSet(set.panel().document(), ids);
                    ImGui.setWindowFocus(roomSetWindowId(set.panel()));
                    return;
                }
            }
            RoomSetDocument doc = RoomSetDocument.load(normalized);
            if (Bake.addToRoomSet(doc, ids) > 0) {
                doc.save();
            }
            openRoomSet(game, normalized);
        } catch (IOException | RuntimeException e) {
            manifestProblem = "The rooms were baked, but not added to " + normalized.getFileName() + ": "
                    + e.getMessage();
            LOG.warn(manifestProblem, e);
        }
    }

    /** File › New Room Set…: {@code rooms/set.rooms.json} (or set2, set3, ...), then its tab. */
    private void newRoomSet(ProjectInspector.GameProject game) {
        Path dir = GameManifest.assetsDirFor(game).resolve("rooms");
        Path file = dir.resolve("set.rooms.json");
        for (int i = 2; Files.exists(file); i++) {
            file = dir.resolve("set" + i + ".rooms.json");
        }
        try {
            Files.createDirectories(dir);
            dev.ember2d.editor.map.MapFiles.writeAll(Map.of(file,
                    RoomSetDocument.emptySet().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            updateManifestFor(game, "room set");
            openRoomSet(game, file);
        } catch (IOException e) {
            manifestProblem = "Could not create the room set: " + e.getMessage();
            LOG.warn(manifestProblem, e);
        }
    }

    private void requestCloseRoomSet(OpenRoomSet set) {
        if (set.panel().dirty()) {
            pendingCloseRoomSet = set;
            openConfirmation(ConfirmationAction.CLOSE_ROOM_SET);
        } else {
            closeRoomSet(set);
        }
    }

    private void closeRoomSet(OpenRoomSet set) {
        set.panel().dispose();
        openRoomSets.remove(set);
        if (activeRoomSet == set) {
            activeRoomSet = null;
        }
    }

    // ---- F-082: World tabs ----

    private static String worldWindowId(WorldPanel panel) {
        return "###world:" + panel.file();
    }

    private void drawWorlds() {
        activeWorld = null;
        OpenWorld close = null;
        for (OpenWorld world : List.copyOf(openWorlds)) {
            WorldPanel panel = world.panel();
            String title = Icons.label(Icons.WORLD, "World: ") + panel.file().getFileName()
                    + (panel.dirty() ? " *" : "") + tabState(false, panel.saveBlockedReason(), panel.edited())
                    + worldWindowId(panel);
            if (sceneDockId != 0) {
                ImGui.setNextWindowDockID(sceneDockId, ImGuiCond.FirstUseEver);
            }
            if (screenshotRun != null && world == screenshotWorld) {
                ImGui.setNextWindowFocus();   // F-082: the screenshot shows this tab
            }
            ImBoolean open = new ImBoolean(true);
            ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 4f, 4f);
            boolean visible = ImGui.begin(title, open);
            ImGui.popStyleVar();
            if (visible) {
                panel.draw(worldHost(world.game()));
                if (panel.focused()) {
                    activeWorld = world;
                }
            }
            ImGui.end();
            if (!open.get()) {
                close = world;
            }
        }
        if (close != null) {
            requestCloseWorld(close);
        }
    }

    private WorldPanel.Host worldHost(ProjectInspector.GameProject game) {
        return new WorldPanel.Host() {
            @Override
            public GameManifest manifest() {
                return roomSetManifest(game);
            }

            @Override
            public dev.ember2d.kit.procgen.StepRegistry steps() {
                return worldRegistries.computeIfAbsent(levelgenSteps(game), GameSteps::registry);
            }

            @Override
            public void openMap(Path file) {
                EditorApplication.this.openMap(game, file);
            }

            @Override
            public void roomCreated(Path file) {
                updateManifestFor(game, "room");
                EditorApplication.this.openMap(game, file);
            }

            @Override
            public String tiledPath() {
                return workspaceState.tiledPath();
            }
        };
    }

    private boolean worldsDirty() {
        for (OpenWorld world : openWorlds) {
            if (world.panel().dirty()) {
                return true;
            }
        }
        return false;
    }

    /** Opens a world in its World tab (File › Open World, or the Assets panel); one tab per file. */
    private void openWorld(ProjectInspector.GameProject game, Path file) {
        Path normalized = file.toAbsolutePath().normalize();
        for (OpenWorld world : openWorlds) {
            if (normalized.equals(world.panel().file())) {
                ImGui.setWindowFocus(worldWindowId(world.panel()));
                return;
            }
        }
        try {
            WorldPanel panel = WorldPanel.open(normalized, game.builtInDemo() ? DEMO_NOT_SAVED : null, game.root(),
                    GameManifest.assetsDirFor(game), previewResolutionFor(game));
            openWorlds.add(new OpenWorld(panel, game));
            Log.get("editor.levelgen").info("Opened world " + normalized);
            ImGui.setWindowFocus(worldWindowId(panel));
        } catch (IOException e) {
            manifestProblem = "Could not open the world: " + e.getMessage();
            LOG.warn(manifestProblem, e);
        }
    }

    private void requestCloseWorld(OpenWorld world) {
        if (world.panel().dirty()) {
            pendingCloseWorld = world;
            openConfirmation(ConfirmationAction.CLOSE_WORLD);
        } else {
            closeWorld(world);
        }
    }

    private void closeWorld(OpenWorld world) {
        world.panel().dispose();
        openWorlds.remove(world);
        if (activeWorld == world) {
            activeWorld = null;
        }
        if (pendingCloseWorld == world) {
            pendingCloseWorld = null;
        }
    }

    // ---- F-075: Level Graph tabs ----

    private static String levelGraphWindowId(LevelGraphPanel panel) {
        return "###levelgraph:" + panel.file();
    }

    /** Every file in the game's assets whose name ends with a suffix ({@code .graph.json}, {@code .gen.json}). */
    private static List<Path> assetFiles(Path assets, String suffix) {
        if (!Files.isDirectory(assets)) {
            return List.of();
        }
        try (java.util.stream.Stream<Path> files = Files.walk(assets)) {
            return files.filter(f -> f.getFileName().toString().endsWith(suffix))
                    .filter(f -> Files.isRegularFile(f, LinkOption.NOFOLLOW_LINKS)).sorted().toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    private void drawLevelGraphs() {
        activeLevelGraph = null;
        pollLevelgenBuild();
        OpenLevelGraph close = null;
        for (OpenLevelGraph graph : List.copyOf(openLevelGraphs)) {
            LevelGraphPanel panel = graph.panel();
            String title = Icons.label(Icons.LAYERS, "Level Graph: ") + panel.file().getFileName()
                    + (panel.dirty() ? " *" : "") + tabState(false, panel.saveBlockedReason(), panel.edited())
                    + levelGraphWindowId(panel);
            if (sceneDockId != 0) {
                ImGui.setNextWindowDockID(sceneDockId, ImGuiCond.FirstUseEver);
            }
            ImBoolean open = new ImBoolean(true);
            ImGui.pushStyleVar(ImGuiStyleVar.WindowPadding, 4f, 4f);
            boolean visible = ImGui.begin(title, open);
            ImGui.popStyleVar();
            if (visible) {
                panel.draw(levelGraphHost(graph.game()));
                if (panel.focused()) {
                    activeLevelGraph = graph;
                }
            }
            ImGui.end();
            if (!open.get()) {
                close = graph;
            }
        }
        if (close != null) {
            requestCloseLevelGraph(close);
        }
    }

    /** What a Level Graph tab needs from the editor: the manifest, the game's steps, Build and Play this seed. */
    private LevelGraphPanel.Host levelGraphHost(ProjectInspector.GameProject game) {
        return new LevelGraphPanel.Host() {
            @Override
            public GameManifest manifest() {
                return roomSetManifest(game);
            }

            @Override
            public GameSteps gameSteps() {
                return levelgenSteps(game);
            }

            @Override
            public String gameStepsStatus() {
                return levelgenStepsStatus.get(game.name());
            }

            @Override
            public boolean canBuildGameSteps() {
                return projectInspection != null && projectInspection.supported() && !taskRunner.isRunning()
                        && levelgenBuildGame == null;
            }

            @Override
            public void buildGameSteps() {
                buildLevelgenSteps(game);
            }

            @Override
            public boolean canPlaySeed() {
                return selectedEcsGame != null && selectedEcsGame.equals(game) && playFlow.canPlay()
                        && pendingConfirmation == ConfirmationAction.NONE && !androidPlay.active();
            }

            @Override
            public void playSeed(String graphId, long seed, Map<String, String> values) {
                playLevelSeed(graphId, seed, values);
            }

            @Override
            public void baked(Path file) {   // F-076: a baked map gets its manifest entry and opens in a Map tab
                updateManifestFor(game, "baked map");
                openMap(game, file);
            }

            @Override
            public void pinned(Path file) {   // F-076: Pin Level wrote a new *.level.json
                updateManifestFor(game, "pinned level");
                openPinnedLevel(game, file);
            }

            @Override
            public void bakedRooms(List<Path> files, Path roomSet) {   // F-076: entries, then the room set
                List<String> ids;
                try {
                    ids = Bake.manifestIds(GameManifest.read(game), files);
                } catch (IOException e) {
                    ids = null;
                    manifestProblem = "The rooms were baked, but the manifest could not be read: " + e.getMessage();
                    LOG.warn(manifestProblem, e);
                }
                updateManifestFor(game, "baked room");
                if (roomSet != null && ids != null) {
                    addBakedRooms(game, roomSet, ids);
                }
            }
        };
    }

    /** The folder for a game's level generation files (classpath list, init scripts), in the temp folder. */
    private static Path levelgenFolder(ProjectInspector.GameProject game) {
        return Path.of(System.getProperty("java.io.tmpdir"), "ember2d-levelgen", game.name()).toAbsolutePath()
                .normalize();
    }

    /** The game's steps: loaded from the last build's classpath list when there is one, else the built-in steps. */
    private GameSteps levelgenSteps(ProjectInspector.GameProject game) {
        GameSteps steps = levelgenSteps.get(game.name());
        if (steps != null) {
            return steps;
        }
        steps = GameSteps.builtIn();
        Path list = levelgenFolder(game).resolve("classpath.txt");
        if (Files.isRegularFile(list)) {
            try {
                steps = GameSteps.load(list);
                levelgenStepsStatus.put(game.name(), "Game steps from the last build ("
                        + Files.getLastModifiedTime(list).toString().replace('T', ' ').substring(0, 16) + "): "
                        + (steps.setups().isEmpty() ? "no StepSetup" : String.join(", ", steps.setups())));
            } catch (IOException | RuntimeException e) {
                levelgenStepsStatus.put(game.name(), "The last build's classpath could not be read: "
                        + e.getMessage());
            }
        }
        levelgenSteps.put(game.name(), steps);
        return steps;
    }

    /** Build in the preview: compiles the game and writes its classpath, then {@link #pollLevelgenBuild} loads it. */
    private void buildLevelgenSteps(ProjectInspector.GameProject game) {
        if (projectInspection == null || taskRunner.isRunning()) {
            return;
        }
        try {
            Path folder = levelgenFolder(game);
            Files.createDirectories(folder);
            Path script = folder.resolve("classpath.init.gradle");
            Files.writeString(script, GameSteps.initScript(game.gradlePath() + ":core", folder.resolve("classpath.txt")),
                    java.nio.charset.StandardCharsets.UTF_8);
            taskRunner.levelgenClasspath(projectInspection, game, script, GameSteps.TASK);
            levelgenBuildGame = game.name();
            levelgenBuildTask = taskRunner.taskVersion();
            levelgenStepsStatus.put(game.name(), "Building " + game.name() + " for the preview (Output panel)...");
        } catch (IOException | RuntimeException e) {
            levelgenStepsStatus.put(game.name(), "The game could not be built: " + e.getMessage());
            LOG.warn("Level graph preview: building " + game.name() + " failed", e);
        }
    }

    /** Loads the game's steps once its build finished. */
    private void pollLevelgenBuild() {
        if (levelgenBuildGame == null || taskRunner.isRunning()) {
            return;
        }
        String name = levelgenBuildGame;
        levelgenBuildGame = null;
        if (taskRunner.taskVersion() != levelgenBuildTask) {
            return;   // another task ran since
        }
        Integer exit = taskRunner.exitCode();
        if (exit == null || exit != 0) {
            levelgenStepsStatus.put(name, "The build failed (exit " + exit + "): see the Output panel.");
            return;
        }
        ProjectInspector.GameProject game = null;
        for (OpenLevelGraph g : openLevelGraphs) {
            if (g.game().name().equals(name)) {
                game = g.game();
            }
        }
        if (game == null) {
            return;
        }
        GameSteps old = levelgenSteps.remove(name);
        try {
            GameSteps steps = GameSteps.load(levelgenFolder(game).resolve("classpath.txt"));
            levelgenSteps.put(name, steps);
            levelgenStepsStatus.put(name, "Game steps built: " + (steps.setups().isEmpty()
                    ? "no StepSetup on the classpath (built-in steps only)" : String.join(", ", steps.setups())));
        } catch (IOException | RuntimeException e) {
            levelgenSteps.put(name, GameSteps.builtIn());
            levelgenStepsStatus.put(name, "The game's classpath could not be read: " + e.getMessage());
        }
        if (old != null) {
            old.close();   // the tabs pick up the new steps on their next frame
        }
    }

    /** F-075: Play this seed starts the game's dev run at the graph, seed and values ({@code DevLevel}). */
    private void playLevelSeed(String graphId, long seed, Map<String, String> values) {
        if (selectedEcsGame == null || !playFlow.canPlay() || pendingConfirmation != ConfirmationAction.NONE
                || androidPlay.active()) {
            return;
        }
        playSceneId = null;
        playSeedLevel = new dev.ember2d.kit.procgen.DevLevel(graphId, seed, values);
        startPlay();
    }

    private boolean levelGraphsDirty() {
        for (OpenLevelGraph graph : openLevelGraphs) {
            if (graph.panel().dirty()) {
                return true;
            }
        }
        return false;
    }

    /** Opens a level graph in its Level Graph tab (File › Open Level Graph); one tab per file. */
    private void openLevelGraph(ProjectInspector.GameProject game, Path file) {
        Path normalized = file.toAbsolutePath().normalize();
        for (OpenLevelGraph graph : openLevelGraphs) {
            if (normalized.equals(graph.panel().file())) {
                ImGui.setWindowFocus(levelGraphWindowId(graph.panel()));
                return;
            }
        }
        try {
            LevelGraphPanel panel = LevelGraphPanel.open(normalized, game.builtInDemo() ? DEMO_NOT_SAVED : null);
            openLevelGraphs.add(new OpenLevelGraph(panel, game));
            Log.get("editor.levelgen").info("Opened level graph " + normalized);
            ImGui.setWindowFocus(levelGraphWindowId(panel));
        } catch (IOException e) {
            manifestProblem = "Could not open the level graph: " + e.getMessage();
            LOG.warn(manifestProblem, e);
        }
    }

    /** File › New Level Graph: {@code levelgen/<template>.graph.json} (2, 3, ... if taken), then its tab. */
    private void newLevelGraph(ProjectInspector.GameProject game, GraphTemplates.Template template) {
        Path assets = GameManifest.assetsDirFor(game);
        Path dir = assets.resolve("levelgen");
        String base = template.name().toLowerCase(java.util.Locale.ROOT);
        Path file = dir.resolve(base + ".graph.json");
        for (int i = 2; Files.exists(file); i++) {
            file = dir.resolve(base + i + ".graph.json");
        }
        String roomSet = null;
        for (Path set : roomSetFiles(assets)) {
            String rel = dev.ember2d.editor.map.MapFiles.relative(assets, set);
            roomSet = rel.substring(0, rel.length() - ".rooms.json".length());
            break;
        }
        writeNewGraph(game, file, GraphTemplates.text(template, roomSet));
    }

    /** File › Open Pipeline as Graph: the pipeline's graph beside it ({@code <name>.graph.json}), then its tab. */
    private void openPipelineAsGraph(ProjectInspector.GameProject game, Path pipeline) {
        try {
            writeNewGraph(game, GraphDocument.graphFileFor(pipeline), GraphDocument.fromPipeline(pipeline));
        } catch (IOException e) {
            manifestProblem = "Could not open the pipeline as a graph: " + e.getMessage();
            LOG.warn(manifestProblem, e);
        }
    }

    private void writeNewGraph(ProjectInspector.GameProject game, Path file, String text) {
        try {
            Files.createDirectories(file.getParent());
            dev.ember2d.editor.map.MapFiles.writeAll(Map.of(file,
                    text.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            updateManifestFor(game, "level graph");
            openLevelGraph(game, file);
        } catch (IOException e) {
            manifestProblem = "Could not create the level graph: " + e.getMessage();
            LOG.warn(manifestProblem, e);
        }
    }

    private void requestCloseLevelGraph(OpenLevelGraph graph) {
        if (graph.panel().dirty()) {
            pendingCloseLevelGraph = graph;
            openConfirmation(ConfirmationAction.CLOSE_LEVEL_GRAPH);
        } else {
            closeLevelGraph(graph);
        }
    }

    private void closeLevelGraph(OpenLevelGraph graph) {
        graph.panel().dispose();
        openLevelGraphs.remove(graph);
        if (activeLevelGraph == graph) {
            activeLevelGraph = null;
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
            String title = Icons.label(Icons.TILES, "Autotile: ") + panel.file().getFileName()
                    + (panel.dirty() ? " *" : "")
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
                    activeMaterial = null;
                    activeParticle = null;
                    activeUiLayout = null;
                    activeInput = null;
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
        Log.get("editor.map").info("Opened autotile table " + table.panel().file());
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
            LOG.warn(workspaceProblem, e);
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
        if (map.pinned() != null) {
            map.pinned().dispose();
        }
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
        for (OpenMaterial material : List.copyOf(openMaterials)) {
            if (material.game() != null && material.game().root().equals(game.root())) {
                closeMaterial(material);
            }
        }
        for (OpenParticle particle : List.copyOf(openParticles)) {
            if (particle.game().root().equals(game.root())) {
                closeParticle(particle);
            }
        }
        for (OpenUiLayout layout : List.copyOf(openUiLayouts)) {
            if (layout.game().root().equals(game.root())) {
                closeUiLayout(layout);
            }
        }
        for (OpenInput input : List.copyOf(openInputs)) {
            if (input.game().root().equals(game.root())) {
                closeInput(input);
            }
        }
        for (OpenRoomSet set : List.copyOf(openRoomSets)) {
            if (set.game().root().equals(game.root())) {
                closeRoomSet(set);
            }
        }
        for (OpenWorld world : List.copyOf(openWorlds)) {
            if (world.game().root().equals(game.root())) {
                closeWorld(world);
            }
        }
        for (OpenLevelGraph graph : List.copyOf(openLevelGraphs)) {
            if (graph.game().root().equals(game.root())) {
                closeLevelGraph(graph);
            }
        }
        materialManifests.remove(game.root().toAbsolutePath().normalize());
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
        if (newRoomGame != null) {
            ProjectInspector.GameProject roomGame = newRoomGame;
            newRoomDialog.draw(file -> {
                updateManifestFor(roomGame, "room");
                openMap(roomGame, file);
            });
        }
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
            LOG.warn(manifestProblem, e);
        }
    }

    private PreviewResolution previewResolutionFor(ProjectInspector.GameProject game) {
        PreviewResolution saved = workspaceState.previewResolution(game.root());
        return saved != null ? saved : PreviewResolution.fromSources(game.root());
    }

    // ---- Play from editor (F-047) ----

    private void play() {
        if (selectedEcsGame == null || !playFlow.canPlay() || pendingConfirmation != ConfirmationAction.NONE
                || androidPlay.active()) {
            return;
        }
        playSceneId = null;
        playSeedLevel = null;
        startPlay();
    }

    /** F-070: Play This Scene (Ctrl+F5) starts the dev run at the open scene file ({@code ember.playScene}). */
    private void playThisScene() {
        if (!canPlayThisScene() || pendingConfirmation != ConfirmationAction.NONE) {
            return;
        }
        playSceneId = currentSceneId();
        playSeedLevel = null;
        startPlay();
    }

    private boolean canPlayThisScene() {
        return selectedEcsGame != null && playFlow.canPlay() && playSceneSupported && activeSceneFile != null;
    }

    private void startPlay() {
        playGame = selectedEcsGame;
        PLAY_LOG.info("Play " + selectedEcsGame.name() + (playSceneId == null ? "" : " from " + playSceneId)
                + (sceneDirty ? " (saving the scene first)" : ""));
        prepareDemoEdits();
        playFlow.play(selectedEcsGame.name(), sceneDirty, sceneSaveBlocked());
    }

    /**
     * F-047 amendment: a built-in demo with scene edits plays them from a temporary copy of its assets (demos are
     * never saved). Without edits, or for other games, Play runs the files on disk.
     */
    private void prepareDemoEdits() {
        playInitScript = null;
        playEditsProblem = null;
        if (playCopyGame != null) {
            DemoPlayCopy.delete(DemoPlayCopy.defaultTempRoot(), playCopyGame);
            playCopyGame = null;
        }
        if (playSeedLevel != null) {   // F-075: Play this seed runs the files on disk at that level
            try {
                playInitScript = PlaySeed.write(levelgenFolder(selectedEcsGame), selectedEcsGame.gradlePath()
                        + ":desktop", playSeedLevel);
            } catch (IOException | RuntimeException e) {
                playEditsProblem = "the level could not be passed to the game (" + e.getMessage()
                        + "), so it starts as usual.";
                PLAY_LOG.warn(playEditsProblem, e);
            }
            return;
        }
        if (sceneSaveBlocked() && activeSceneFile != null && history.dirty(sceneDocument)) {
            prepareDemoCopy();
        }
        if (playSceneId != null && playInitScript == null) {
            try {
                playCopyGame = selectedEcsGame.name();
                playInitScript = DemoPlayCopy.playSceneScript(DemoPlayCopy.defaultTempRoot(), selectedEcsGame.name(),
                        playSceneId);
            } catch (IOException | RuntimeException e) {
                playEditsProblem = "the game could not be started at " + playSceneId + " (" + e.getMessage()
                        + "), so it starts at its first scene.";
                PLAY_LOG.warn(playEditsProblem, e);
            }
        }
    }

    private void prepareDemoCopy() {
        if (!DemoPlayCopy.inManifest(sceneManifest, activeSceneFile)) {
            playEditsProblem = "the scene edits could not be played: " + activeSceneFile
                    + " is not in the asset manifest, so the demo runs as saved.";
            PLAY_LOG.warn(playEditsProblem);
            return;
        }
        try {
            playCopyGame = selectedEcsGame.name();
            DemoPlayCopy.Prepared prepared = DemoPlayCopy.prepare(DemoPlayCopy.defaultTempRoot(), selectedEcsGame,
                    activeSceneFile, sceneDocument, ecsSceneStore, playSceneId);
            playInitScript = prepared.initScript();
            PLAY_LOG.info("Playing " + selectedEcsGame.name() + " with unsaved scene edits from " + prepared.assetsDir());
        } catch (IOException | RuntimeException e) {
            playEditsProblem = "the scene edits could not be played (" + e.getMessage() + "), so the demo runs as saved.";
            PLAY_LOG.warn(playEditsProblem, e);
        }
    }

    private void notePlayEdits() {
        if (playSeedLevel != null && playGame != null) {
            taskRunner.note("Playing " + playGame.name() + " at " + playSeedLevel.id() + ", seed "
                    + playSeedLevel.seed() + (playSeedLevel.values().isEmpty() ? ""
                    : ", " + dev.ember2d.kit.procgen.DevLevel.format(playSeedLevel.values()))
                    + " (the game must open levels with LevelGenerator.generateAsync or DevLevel).");
            if (playInitScript != null) {
                return;
            }
        }
        if (playSceneId != null && playGame != null) {
            taskRunner.note("Playing " + playGame.name() + " from " + playSceneId + ".");
        }
        if (playInitScript != null && playSceneId != null && !history.dirty(sceneDocument)) {
            return;   // only the start scene: nothing more to say
        }
        if (playInitScript != null) {
            taskRunner.note("Playing the demo with your unsaved scene edits from a temporary copy of its assets; "
                    + "the demo's own files are unchanged.");
        } else if (playEditsProblem != null) {
            taskRunner.note("Play: " + playEditsProblem);
        }
    }

    /** The document the toolbar's Save, Undo and Redo act on: as Ctrl+S and Ctrl+Z choose it. */
    private record ActiveDocument(java.util.function.BooleanSupplier canSave, Runnable save,
                                  java.util.function.BooleanSupplier canUndo, Runnable undo,
                                  java.util.function.BooleanSupplier canRedo, Runnable redo) {
    }

    private ActiveDocument activeDocument() {
        if (activeParticle != null) {
            OpenParticle p = activeParticle;
            return new ActiveDocument(() -> p.panel().dirty(), () -> p.panel().requestSave(p.host()),
                    p.panel()::canUndo, p.panel()::undo, p.panel()::canRedo, p.panel()::redo);
        }
        if (activeMaterial != null) {
            OpenMaterial m = activeMaterial;
            return new ActiveDocument(() -> m.panel().dirty(), () -> m.panel().requestSave(m.host()),
                    m.panel()::canUndo, m.panel()::undo, m.panel()::canRedo, m.panel()::redo);
        }
        if (activeAnimation != null) {
            AnimationPanel a = activeAnimation.panel();
            return new ActiveDocument(() -> a.dirty() && !a.readOnly(), a::requestSave, a::canUndo, a::undo,
                    a::canRedo, a::redo);
        }
        if (activeTable != null) {
            AutotilePanel t = activeTable.panel();
            return new ActiveDocument(() -> t.dirty() && !t.readOnly(), t::requestSave, t::canUndo, t::undo,
                    t::canRedo, t::redo);
        }
        if (activeMap != null) {
            OpenMap m = activeMap;
            return new ActiveDocument(() -> m.panel().dirty() && !m.panel().readOnly(),
                    () -> m.panel().requestSave(m.host()), m.panel()::canUndo, m.panel()::undo, m.panel()::canRedo,
                    m.panel()::redo);
        }
        if (prefabActive && prefabs != null) {
            PrefabPanel p = prefabs;
            return new ActiveDocument(() -> !p.dirtyIds().isEmpty(), () -> p.save(prefabHost), p::canUndo, p::undo,
                    p::canRedo, p::redo);
        }
        if (selectedEcsGame != null) {
            return new ActiveDocument(() -> sceneDirty, this::saveEcsWorld, history::canUndo, this::undo,
                    history::canRedo, this::redo);
        }
        return null;
    }

    private final Toolbar.Actions toolbarActions = new Toolbar.Actions() {
        @Override
        public void save() {
            ActiveDocument d = activeDocument();
            if (d != null) {
                d.save().run();
            }
        }

        @Override
        public void undo() {
            ActiveDocument d = activeDocument();
            if (d != null) {
                d.undo().run();
            }
        }

        @Override
        public void redo() {
            ActiveDocument d = activeDocument();
            if (d != null) {
                d.redo().run();
            }
        }

        @Override
        public void play() {
            EditorApplication.this.play();
        }

        @Override
        public void pause() {
            togglePause();
        }

        @Override
        public void step() {
            gameLink.step();
        }

        @Override
        public void stop() {
            stopGame();
        }
    };

    private void drawToolbar() {
        ActiveDocument d = pendingConfirmation == ConfirmationAction.NONE ? activeDocument() : null;
        boolean playing = playFlow.isPlaying();
        String task = taskRunner.isRunning() ? taskRunner.taskLabel()
                : androidPlay.step() != AndroidPlay.Step.IDLE ? androidPlay.status() : null;   // F-071
        Toolbar.draw(toolbarActions, new Toolbar.State(d != null && d.canSave().getAsBoolean(),
                d != null && d.canUndo().getAsBoolean(), d != null && d.canRedo().getAsBoolean(),
                selectedEcsGame != null && playFlow.canPlay() && pendingConfirmation == ConfirmationAction.NONE
                        && !androidPlay.active(),
                playing || androidPlay.active(), linkConnected(), linkConnected() && live.paused(),
                selectedEcsGame == null ? null : selectedEcsGame.name(), task),
                () -> playTargets.drawToolbar(playTargetsHost));
    }

    private void stopGame() {
        PLAY_LOG.info("Stop");
        if (androidPlay.active()) {
            androidPlay.stop();   // F-071: force-stops the app; the emulator keeps running
            return;
        }
        playFlow.stop();
    }

    /**
     * F-071: opens the game view channel for this Play (docked or in a window, so Pop out and Dock work without a
     * restart) and adds its variable; returns a note when it could not be opened (the game then has its own window).
     */
    private String openGameView(Map<String, String> environment) {
        closeGameView();
        gameViewDocked = playTargets.settings().docked();
        try {
            gameView = GameViewChannel.listen(gameViewDocked);
        } catch (IOException | SecurityException e) {
            PLAY_LOG.warn("Game view not available: " + e.getMessage(), e);
            return "Game view not available (" + e.getMessage() + "); the game opens in its own window.";
        }
        gameViewStarted = System.nanoTime();
        environment.put(GameViewChannel.environmentName(), gameView.environmentValue());
        PLAY_LOG.info("Game view: " + (gameViewDocked ? "docked in the Game panel" : "in its own window"));
        if (gameViewDocked) {
            gameOpen.set(true);
            gameFocusPending = 3;
        }
        return null;
    }

    private void closeGameView() {
        if (gameView != null) {
            gameView.close();
            gameView = null;
        }
        gameViewPanel.dispose();
    }

    /** F-071: the Game panel's notes into Task Output (refused connections, the end of the view). */
    private void updateGameView() {
        if (gameView == null) {
            return;
        }
        for (String note; (note = gameView.pollNote()) != null; ) {
            taskRunner.note(note);
            PLAY_LOG.info(note);
        }
    }

    /** The Game panel (F-071): the docked game, its size and input. */
    private void drawGamePanel() {
        if (!gameOpen.get()) {
            return;
        }
        if (gameFocusPending > 0 || screenshotRun != null && screenshotRun.playDocked()) {
            ImGui.setNextWindowFocus();
            gameFocusPending = Math.max(0, gameFocusPending - 1);
        }
        if (ImGui.begin(Icons.title(Icons.GAME, "Game", GAME_WINDOW), gameOpen,
                imgui.flag.ImGuiWindowFlags.NoScrollbar | imgui.flag.ImGuiWindowFlags.NoScrollWithMouse)) {
            gameViewPanel.draw(gameViewHost);
        }
        ImGui.end();
    }

    /**
     * F-071: Play on Emulator / Phone. A game made with New Game saves its scene first, as desktop Play does; a
     * built-in demo's unsaved edits are not sent to a device (decision 5A).
     */
    private void playOnDevice(AndroidPlay.Target target) {
        ProjectInspector.GameProject game = selectedEcsGame;
        if (game == null || playTargets.androidReason(playTargetsHost) != null) {
            return;
        }
        androidNote = null;
        if (sceneSaveBlocked()) {
            if (history.dirty(sceneDocument)) {
                androidNote = "Unsaved demo edits are not sent to a device; desktop Play shows them.";
            }
        } else if (sceneDirty) {
            saveEcsWorld();
        }
        androidProject = projectInspection;
        androidGame = game;
        PLAY_LOG.info("Play " + game.name() + " on " + target.label());
        taskOutputOpen.set(true);
        androidPlay.start(playTargets.sdk(projectInspection.root()), game.name(),
                game.root().resolve("android/build.gradle"), target);
    }

    /**
     * F-071: forwards the editor window's keyboard to the Game panel while it has focus; ImGui (and so Shift+F5) still
     * sees every event.
     */
    private void installGameKeyForwarding(long window) {
        org.lwjgl.glfw.GLFWKeyCallback imguiKeys = org.lwjgl.glfw.GLFW.glfwSetKeyCallback(window, null);
        gameKeys = new org.lwjgl.glfw.GLFWKeyCallback() {
            @Override
            public void invoke(long w, int key, int scancode, int action, int mods) {
                gameViewPanel.onKey(key, scancode, action, mods);
                if (imguiKeys != null) {
                    imguiKeys.invoke(w, key, scancode, action, mods);
                }
            }
        };
        org.lwjgl.glfw.GLFW.glfwSetKeyCallback(window, gameKeys);
        org.lwjgl.glfw.GLFWCharCallback imguiChars = org.lwjgl.glfw.GLFW.glfwSetCharCallback(window, null);
        gameChars = new org.lwjgl.glfw.GLFWCharCallback() {
            @Override
            public void invoke(long w, int codepoint) {
                gameViewPanel.onChar(codepoint);
                if (imguiChars != null) {
                    imguiChars.invoke(w, codepoint);
                }
            }
        };
        org.lwjgl.glfw.GLFW.glfwSetCharCallback(window, gameChars);
    }

    private void drawPlayControls() {
        if (playFlow.isPlaying()) {
            if (ImGui.button("Stop")) {
                stopGame();
            }
        } else {
            ImGui.beginDisabled(!playFlow.canPlay());
            if (ImGui.button("Play")) {
                play();
            }
            ImGui.endDisabled();
            ImGui.sameLine();
            ImGui.beginDisabled(!canPlayThisScene());
            if (ImGui.button("Play This Scene")) {
                playThisScene();
            }
            ImGui.endDisabled();
            if (selectedEcsGame != null && !playSceneSupported) {
                ImGui.setItemTooltip(PLAY_SCENE_UNSUPPORTED);
            }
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
            ImGui.textDisabled(!sceneSaveBlocked() ? "F5 saves and runs the game"
                    : history.dirty(sceneDocument) ? "F5 runs the demo with your edits (not saved)"
                    : "F5 runs the demo");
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
            LINK_LOG.info(note);
        }
        for (LinkMessage message : gameLink.drain()) {
            if (message.type().equals("hello")) {
                LINK_LOG.info("Game linked");
                nextEntitiesRequest = 0L;   // list the entities as soon as the game is linked
                nextSystemsRequest = 0L;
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
        if (gameLink.connected() && systemPipelineOpen.get() && System.nanoTime() - nextSystemsRequest >= 0L) {
            gameLink.requestSystems();
            nextSystemsRequest = System.nanoTime() + LIVE_ENTITIES_PERIOD_NANOS;   // once a second
        }
    }

    private void closeLink() {
        if (gameLink != null) {
            gameLink.close();
            gameLink = null;
            LINK_LOG.info("Link closed");
        }
        closeGameView();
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
        Theme.warning("LIVE - not saved");   // the editor font has no em dash
        ImGui.sameLine(0f, 16f);
        ImGui.textDisabled(live.status(gameLink.state()));
        String name = live.selectedName();
        ImGui.text("Entity " + (live.selected() & 0xFFFFF) + (name == null ? "" : " \"" + name + "\""));
        if (live.problem() != null) {
            Theme.warning(live.problem());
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
        ImGui.textDisabled("(map, camera, music and lighting; applied by SceneLoader and SceneLighting)");
        if (sceneManifestProblem != null) {
            Theme.warning(sceneManifestProblem);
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
            Theme.warning(settings.problem());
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
            drawSceneMusicPreview(settings.music(), settings.musicFade(), settings.musicLoop());   // F-064
        }
        // F-060: the scene's lighting block
        SceneLightingSection.Edit lightingEdit = sceneLightingSection.draw(settings.lighting(),
                sceneManifest == null ? List.of() : sceneManifest.ids("texture"), false);
        if (lightingEdit != null) {
            updateSettings(settings.withLighting(lightingEdit.lighting()), lightingEdit.label(), lightingEdit.mergeKey());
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
            Theme.warning("Map " + mapId + " is not in the manifest.");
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
            Theme.warning("Cannot read map layers: " + mapLayersProblem);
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
            LOG.warn(sceneManifestProblem, e);
        }
    }

    private void drawSceneState() {
        if (selectedEcsGame == null) {
            ImGui.textDisabled("No scene open");
        } else if (sceneSaveBlocked()) {
            Theme.warning(history.dirty(sceneDocument)
                    ? "Built-in demo: edited, never saved" : "Built-in demo: changes are never saved");
        } else if (sceneDirty) {
            Theme.warning("Unsaved changes (Ctrl+S to save)");
        } else if (sceneFileExists) {
            Theme.success("Saved");
        } else {
            ImGui.textDisabled("Not saved yet");
        }
    }

    /** View › System Pipeline (F-052): the linked game's systems, read-only. */
    private void drawSystemPipeline() {
        if (!systemPipelineOpen.get()) {
            return;
        }
        if (ImGui.begin(Icons.title(Icons.PIPELINE, SystemPipelinePanel.WINDOW, PIPELINE_WINDOW), systemPipelineOpen)) {
            systemPipeline.draw(live, linkConnected(), () -> nextSystemsRequest = 0L);
        }
        ImGui.end();
    }

    private void drawInspector() {
        if (!inspectorOpen.get()) {
            return;
        }
        if (ImGui.begin(Icons.title(Icons.INSPECTOR, "Inspector", INSPECTOR_WINDOW), inspectorOpen)) {
            if (ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows)) {
                activeMap = null;   // F-056: shortcuts go to the scene again
                activeTable = null;
                activeMaterial = null;
                activeParticle = null;
                activeUiLayout = null;
                activeInput = null;
                activeAnimation = null;
                prefabActive = inspectPrefab;
            }
            EcsSceneDocument.EntityDocument entity = sceneDocument.entity(selectedEntityId);
            if (inspectLive && gameLink != null) {
                drawLiveInspector();
            } else if (inspectPrefab && prefabs != null) {
                prefabs.drawInspector(prefabHost);
                if (prefabs.selected() != null && ImGui.smallButton("Preview")) {
                    prefabPreviewOpen.set(true);
                    ImGui.setWindowFocus(PREFAB_PREVIEW_WINDOW);
                }
                if (prefabs.selected() != null && assetBrowser != null) {
                    assetBrowser.drawUses(assetBrowser.references().usesOf("prefabs/" + prefabs.selected() + ".json"),
                            assetsHost);
                }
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
                if (assetBrowser != null && activeSceneFile != null) {   // F-055: as saved on disk
                    assetBrowser.drawUses(assetBrowser.references().usesOfEntity(sceneRelativePath(), entity.id()),
                            assetsHost);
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
                drawMaterialLink(rows);
                drawParticleLink(rows);
                if (edit != null) {
                    applyFieldEdit(entity, edit);
                }
                return;
            } catch (IllegalArgumentException e) {
                Theme.warning(e.getMessage());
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
            LOG.warn(componentSchemaProblem, e);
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
        if (ImGui.begin(Icons.title(Icons.TERMINAL, "Task Output", TASK_OUTPUT_WINDOW), taskOutputOpen)) {
            ImGui.text(taskRunner.status());
            if (taskRunner.isRunning() && ImGui.button("Cancel Task")) {
                taskRunner.cancel();
            }
            if (ImGui.beginChild("##gradle-output")) {
                List<String> lines = taskRunner.outputLines();
                Fonts.mono(() -> {
                    for (String line : lines) {
                        ImGui.textUnformatted(line);
                    }
                });
            }
            ImGui.endChild();
        }
        ImGui.end();
    }

    private ProblemSummary collectProblems() {
        List<String> candidates = new ArrayList<>();
        if (logProblem != null) {
            candidates.add(logProblem);
        }
        if (workspaceProblem != null) {
            candidates.add("Workspace state error (" + workspaceStore.file() + "): " + workspaceProblem);
        }
        if (projectOpenProblem != null) {
            candidates.add("Project: " + projectOpenProblem);
        }
        if (sceneProblem != null) {
            candidates.add("ECS World: " + sceneProblem);
        }
        candidates.addAll(sceneCodeNotes);
        for (Map.Entry<String, List<Path>> clash : sceneClashes.entrySet()) {
            candidates.add("Scene: " + clash.getValue().size() + " scene files have the ID " + clash.getKey() + " ("
                    + clash.getValue().stream().map(f -> f.getFileName().toString()).toList()
                    + "); the game loads only one of them. Rename the others.");
        }
        if (projectManagementProblem != null) {
            candidates.add("Project management: " + projectManagementProblem);
        }
        if (manifestProblem != null) {
            candidates.add("Asset manifest: " + manifestProblem);
        }
        if (assetDropProblem != null) {
            candidates.add("Import: " + assetDropProblem);
        }
        if (assetBrowser != null) {
            candidates.addAll(assetBrowser.problems());
        }
        if (playFlow.problem() != null) {
            candidates.add("Play: " + playFlow.problem());
        }
        if (playEditsProblem != null) {
            candidates.add("Play: " + playEditsProblem);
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
        for (OpenMaterial material : openMaterials) {
            candidates.addAll(material.panel().problems());
        }
        for (OpenParticle particle : openParticles) {
            candidates.addAll(particle.panel().problems());
        }
        for (OpenUiLayout layout : openUiLayouts) {
            candidates.addAll(layout.panel().problems());
        }
        for (OpenInput input : openInputs) {
            candidates.addAll(input.panel().problems());
        }
        for (OpenRoomSet set : openRoomSets) {
            candidates.addAll(set.panel().problems());
        }
        for (OpenWorld world : openWorlds) {
            candidates.addAll(world.panel().problems());
        }
        for (OpenLevelGraph graph : openLevelGraphs) {
            candidates.addAll(graph.panel().problems());
        }
        candidates.addAll(buildPanel.problems());   // F-066
        if (audioOpen.get() && selectedEcsGame != null) {   // F-064: while the Audio panel is open
            candidates.addAll(audioPanel.problems());
        }
        if (prefabs != null) {
            candidates.addAll(prefabs.problems(componentSchema));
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
        if (ImGui.begin(Icons.title(problems.count() == 0 ? Icons.OK : Icons.WARNING,
                "Problems (" + problems.count() + ")",
                PROBLEMS_WINDOW_ID), problemsOpen)) {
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
                ImGui.textDisabled(Icons.label(Icons.OK, "0 problems"));
            } else {
                Theme.warning(Icons.label(Icons.WARNING, count == 1 ? "1 problem" : count + " problems"));
            }
            ImGui.sameLine(0f, 24f);
            ImGui.textDisabled(Icons.label(Icons.TERMINAL, "Task: " + taskRunner.status()));
            if (gameLink != null) {
                ImGui.sameLine(0f, 24f);
                String linkStatus = live.status(gameLink.state());
                if (gameLink.connected()) {
                    Theme.success(linkStatus);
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
                String id = currentSceneId();
                ImGui.text("Move the scene file to the Recycle Bin?");
                ImGui.text(activeSceneFile == null ? "" : activeSceneFile.toString());
                if (pendingDeleteReferences.isEmpty()) {
                    ImGui.textDisabled("No game code names " + id + " as a string.");
                } else {
                    ImGui.text("Game code that names " + id + " (fix it by hand):");
                    for (SceneFiles.CodeReference ref : pendingDeleteReferences.subList(0,
                            Math.min(8, pendingDeleteReferences.size()))) {
                        ImGui.bulletText(ref.file().getFileName() + ":" + ref.line());
                    }
                }
                if (sceneDirty) {
                    ImGui.text("Unsaved in-memory edits will also be discarded.");
                }
                if (ImGui.button("Move to Recycle Bin##scene")) {
                    deleteActiveScene();
                    finishConfirmation();
                }
                ImGui.sameLine();
                if (ImGui.button("Cancel")) {
                    finishConfirmation();
                }
            }
            case SWITCH_SCENE -> {
                ImGui.text("The scene " + currentSceneId() + " has unsaved changes.");
                ImGui.text(pendingSceneFile == null || selectedEcsGame == null ? "" : "Open "
                        + SceneFiles.idOf(GameManifest.assetsDirFor(selectedEcsGame), pendingSceneFile) + " instead?");
                Path target = pendingSceneFile;
                if (!sceneSaveBlocked()) {
                    if (ImGui.button("Save and Switch")) {
                        saveEcsWorld();
                        if (!sceneDirty && target != null) {
                            openScene(selectedEcsGame, target, false, false);
                        }
                        finishConfirmation();
                    }
                    ImGui.sameLine();
                }
                if (ImGui.button(sceneSaveBlocked() ? "Drop Edits and Switch" : "Discard and Switch")) {
                    if (target != null) {
                        openScene(selectedEcsGame, target, true, false);
                    }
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
            case CLOSE_MATERIAL -> {
                MaterialPanel panel = pendingCloseMaterial == null ? null : pendingCloseMaterial.panel();
                ImGui.text("The material has unsaved changes.");
                ImGui.text(panel == null ? "" : panel.key());
                if (ImGui.button("Save and Close")) {
                    if (panel != null && panel.save(pendingCloseMaterial.host()) == null) {
                        closeMaterial(pendingCloseMaterial);
                    }
                    finishConfirmation();
                }
                ImGui.sameLine();
                if (ImGui.button("Discard and Close")) {
                    if (pendingCloseMaterial != null) {
                        closeMaterial(pendingCloseMaterial);
                    }
                    finishConfirmation();
                }
                ImGui.sameLine();
                if (ImGui.button("Cancel")) {
                    finishConfirmation();
                }
            }
            case CLOSE_PARTICLE -> {
                ParticlePanel panel = pendingCloseParticle == null ? null : pendingCloseParticle.panel();
                ImGui.text("The particle effect has unsaved changes.");
                ImGui.text(panel == null ? "" : panel.file().toString());
                if (ImGui.button("Save and Close")) {
                    if (panel != null && panel.save(pendingCloseParticle.host()) == null) {
                        closeParticle(pendingCloseParticle);
                    }
                    finishConfirmation();
                }
                ImGui.sameLine();
                if (ImGui.button("Discard and Close")) {
                    if (pendingCloseParticle != null) {
                        closeParticle(pendingCloseParticle);
                    }
                    finishConfirmation();
                }
                ImGui.sameLine();
                if (ImGui.button("Cancel")) {
                    finishConfirmation();
                }
            }
            case CLOSE_UI_LAYOUT -> {
                UiLayoutPanel panel = pendingCloseUiLayout == null ? null : pendingCloseUiLayout.panel();
                ImGui.text("The UI layout has unsaved changes.");
                ImGui.text(panel == null ? "" : panel.file().toString());
                if (ImGui.button("Save and Close")) {
                    if (panel != null && panel.save(pendingCloseUiLayout.host()) == null) {
                        closeUiLayout(pendingCloseUiLayout);
                    }
                    finishConfirmation();
                }
                ImGui.sameLine();
                if (ImGui.button("Discard and Close")) {
                    if (pendingCloseUiLayout != null) {
                        closeUiLayout(pendingCloseUiLayout);
                    }
                    finishConfirmation();
                }
                ImGui.sameLine();
                if (ImGui.button("Cancel")) {
                    finishConfirmation();
                }
            }
            case CLOSE_INPUT -> {
                InputPanel panel = pendingCloseInput == null ? null : pendingCloseInput.panel();
                ImGui.text("The input bindings have unsaved changes.");
                ImGui.text(panel == null ? "" : panel.file().toString());
                if (ImGui.button("Save and Close")) {
                    if (panel != null && panel.save(pendingCloseInput.host()) == null) {
                        closeInput(pendingCloseInput);
                    }
                    finishConfirmation();
                }
                ImGui.sameLine();
                if (ImGui.button("Discard and Close")) {
                    if (pendingCloseInput != null) {
                        closeInput(pendingCloseInput);
                    }
                    finishConfirmation();
                }
                ImGui.sameLine();
                if (ImGui.button("Cancel")) {
                    finishConfirmation();
                }
            }
            case CLOSE_ROOM_SET -> {
                RoomSetPanel panel = pendingCloseRoomSet == null ? null : pendingCloseRoomSet.panel();
                ImGui.text("The room set has unsaved changes.");
                ImGui.text(panel == null ? "" : panel.file().toString());
                if (ImGui.button("Save and Close")) {
                    if (panel != null && panel.save() == null) {
                        closeRoomSet(pendingCloseRoomSet);
                    }
                    finishConfirmation();
                }
                ImGui.sameLine();
                if (ImGui.button("Discard and Close")) {
                    if (pendingCloseRoomSet != null) {
                        closeRoomSet(pendingCloseRoomSet);
                    }
                    finishConfirmation();
                }
                ImGui.sameLine();
                if (ImGui.button("Cancel")) {
                    finishConfirmation();
                }
            }
            case CLOSE_WORLD -> {
                WorldPanel panel = pendingCloseWorld == null ? null : pendingCloseWorld.panel();
                ImGui.text("The world has unsaved changes.");
                ImGui.text(panel == null ? "" : panel.file().toString());
                if (ImGui.button("Save and Close")) {
                    if (panel != null && panel.save() == null) {
                        closeWorld(pendingCloseWorld);
                    }
                    finishConfirmation();
                }
                ImGui.sameLine();
                if (ImGui.button("Discard and Close")) {
                    if (pendingCloseWorld != null) {
                        closeWorld(pendingCloseWorld);
                    }
                    finishConfirmation();
                }
                ImGui.sameLine();
                if (ImGui.button("Cancel")) {
                    finishConfirmation();
                }
            }
            case CLOSE_LEVEL_GRAPH -> {
                LevelGraphPanel panel = pendingCloseLevelGraph == null ? null : pendingCloseLevelGraph.panel();
                ImGui.text("The level graph has unsaved changes.");
                ImGui.text(panel == null ? "" : panel.file().toString());
                if (ImGui.button("Save and Close")) {
                    if (panel != null && panel.save() == null) {
                        closeLevelGraph(pendingCloseLevelGraph);
                    }
                    finishConfirmation();
                }
                ImGui.sameLine();
                if (ImGui.button("Discard and Close")) {
                    if (pendingCloseLevelGraph != null) {
                        closeLevelGraph(pendingCloseLevelGraph);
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
                for (OpenMaterial material : openMaterials) {
                    if (material.panel().dirty()) {
                        ImGui.text("Unsaved material: " + material.panel().file());
                    }
                }
                for (OpenParticle particle : openParticles) {
                    if (particle.panel().dirty()) {
                        ImGui.text("Unsaved particle effect: " + particle.panel().file());
                    }
                }
                for (OpenUiLayout layout : openUiLayouts) {
                    if (layout.panel().dirty()) {
                        ImGui.text("Unsaved UI layout: " + layout.panel().file());
                    }
                }
                for (OpenInput input : openInputs) {
                    if (input.panel().dirty()) {
                        ImGui.text("Unsaved input bindings: " + input.panel().file());
                    }
                }
                for (OpenRoomSet set : openRoomSets) {
                    if (set.panel().dirty()) {
                        ImGui.text("Unsaved room set: " + set.panel().file());
                    }
                }
                for (OpenWorld world : openWorlds) {
                    if (world.panel().dirty()) {
                        ImGui.text("Unsaved world: " + world.panel().file());
                    }
                }
                for (OpenLevelGraph graph : openLevelGraphs) {
                    if (graph.panel().dirty()) {
                        ImGui.text("Unsaved level graph: " + graph.panel().file());
                    }
                }
                if (prefabs != null) {
                    for (String id : prefabs.dirtyIds()) {
                        ImGui.text("Unsaved prefab: " + PrefabStore.label(id));
                    }
                }
                if (ImGui.button("Save and Exit")) {
                    saveAllDocuments();
                    finishConfirmation();
                    if (sceneDirty || mapsDirty() || tablesDirty() || animationsDirty() || materialsDirty()
                            || particlesDirty() || uiLayoutsDirty() || prefabsDirty()) {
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
        if (activeSceneFile == null || !sceneFileExists || sceneSaveBlocked()
                || pendingConfirmation != ConfirmationAction.NONE) {
            return;
        }
        try {
            pendingDeleteReferences = SceneFiles.codeReferences(selectedEcsGame.root(), currentSceneId());
        } catch (IOException | UncheckedIOException e) {
            pendingDeleteReferences = List.of();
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
        pendingSceneFile = null;
        confirmationPopupOpened = false;
    }

    /** F-070: moves the open scene file to the Recycle Bin, lists code that names it, and opens another scene. */
    private void deleteActiveScene() {
        if (activeSceneFile == null || selectedEcsGame == null || sceneSaveBlocked()) {
            return;
        }
        ProjectInspector.GameProject game = selectedEcsGame;
        String id = currentSceneId();
        try {
            SceneFiles.delete(activeSceneFile, GeneratedGameProjectManager.RecycleBin.desktop());
        } catch (IOException e) {
            sceneProblem = "Could not move " + activeSceneFile + " to the Recycle Bin: " + e.getMessage();
            LOG.warn(sceneProblem, e);
            return;
        }
        SCENE_LOG.info("Moved scene " + id + " to the Recycle Bin: " + activeSceneFile);
        noteCodeReferences(id, " (its scene file was moved to the Recycle Bin)");
        updateManifestForScene();
        openScene(game, startSceneFor(game), true, false);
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
            LOG.warn(projectManagementProblem, e);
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
            LOG.warn(projectManagementProblem, e);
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
        ImGui.inputTextWithHint("##gameName", "game-name", gameNameInput);
        ImGui.inputTextWithHint("##gamePackage", "com.example.mygame", gamePackageInput);
        ImGui.inputTextWithHint("##gameTitle", "Game title", gameTitleInput);
        ImGui.combo("Template", templateIndex, NewGame.TEMPLATES.toArray(new String[0]));
        if (!taskRunner.isRunning() && ImGui.button("Create Game")) {
            createGame();
        }
    }

    /** Opens a game's world at the scene that was open last, else scene.main, else the first scene file (F-070). */
    private void openEcsWorld(ProjectInspector.GameProject game) {
        openScene(game, startSceneFor(game), false, true);
    }

    /**
     * Opens {@code sceneFile}. {@code discard}: unsaved edits of the open scene are dropped (the prompt was
     * answered); {@code gameWide}: the game's panels (manifest, schema, prefabs, assets) are opened again too, as
     * when a game is opened; a scene switch keeps them.
     */
    private void openScene(ProjectInspector.GameProject game, Path sceneFile, boolean discard, boolean gameWide) {
        if (sceneDirty && !discard) {
            sceneProblem = sceneFile.equals(activeSceneFile)
                    ? "Save the current ECS World before reloading it."
                    : "Save the current ECS World before switching games.";
            return;
        }
        if (selectedEcsGame == null || !selectedEcsGame.root().equals(game.root())) {
            gameWide = true;
        }
        if (prefabsDirty()) {
            sceneProblem = "Save or revert the prefab changes (Prefabs panel) before opening an ECS World.";
            return;
        }
        try {
            EcsSceneDocument loaded = ecsSceneStore.load(sceneFile);
            selectedEcsGame = game;
            activeSceneFile = sceneFile;
            sceneView.open(GameManifest.assetsDirFor(game), previewResolutionFor(game));
            applySceneViewLighting(game);
            if (gameWide) {
                openGamePanels(game);
            }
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
            refreshSceneFiles();
            rememberLastScene();
            SCENE_LOG.info((gameWide ? "Opened game " + game.name() + ": " : "Opened scene ") + sceneFile
                    + (game.builtInDemo() ? " (demo)" : ""));
        } catch (IOException e) {
            if (sceneFile.equals(activeSceneFile)) {
                clearEcsWorld();
            }
            sceneProblem = "Could not open " + sceneFile + ": " + e.getMessage();
            SCENE_LOG.warn(sceneProblem, e);
        }
    }

    /** The game-wide panels of an opened world: manifest, component schema, prefabs, assets, health. */
    private void openGamePanels(ProjectInspector.GameProject game) {
        loadSceneManifest(game);
        loadComponentSchema(game, true);
        sceneCodeNotes.clear();
        playSceneSupported = SceneFiles.supportsPlayScene(game.root());
        prefabPreview.open(GameManifest.assetsDirFor(game), previewResolutionFor(game));
        prefabs = new PrefabPanel(new PrefabStore(GameManifest.assetsDirFor(game),
                GeneratedGameProjectManager.RecycleBin.desktop()),
                game.builtInDemo() ? "Built-in demos are never saved; the prefab was not saved." : null);
        inspectPrefab = false;
        prefabActive = false;
        prefabTasksPending = false;
        prefabManifestPending = false;
        if (assetBrowser != null) {
            assetBrowser.dispose();
        }
        assetBrowser = new AssetsPanel(GameManifest.assetsDirFor(game),
                game.builtInDemo() ? "Built-in demos are never changed; import and manifest updates are off."
                        : null);
        shownAssetSelection = null;
        assetDropProblem = null;
        health = new ProjectHealthPanel(projectInspection == null ? game.root() : projectInspection.root());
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
            SCENE_LOG.info("Saved scene " + activeSceneFile);
        } catch (IOException e) {
            sceneProblem = "Could not save " + activeSceneFile + ": " + e.getMessage();
            LOG.warn(sceneProblem, e);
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
            LOG.warn(manifestProblem, e);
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

    /** Scene > Add Light / Add Occluder (F-060): one undo step, the new entity selected. */
    private void addLightingEntity(boolean light) {
        com.badlogic.gdx.math.Vector2 centre = sceneView.viewCentre();
        LightGizmos.Added added = light ? LightGizmos.addLight(sceneDocument, centre.x, centre.y)
                : LightGizmos.addOccluder(sceneDocument, centre.x, centre.y);
        sceneViewHost.edit(added.document(), light ? "Add Light" : "Add Occluder", null);
        sceneViewHost.select(added.entityId());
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

    // ---- Scene files (F-070) ----

    /** The open scene's manifest ID ({@code scene.<path>}), or null when no scene is open. */
    private String currentSceneId() {
        return selectedEcsGame == null || activeSceneFile == null ? null
                : SceneFiles.idOf(GameManifest.assetsDirFor(selectedEcsGame), activeSceneFile);
    }

    private void refreshSceneFiles() {
        if (selectedEcsGame == null) {
            sceneFiles = List.of();
            sceneClashes = Map.of();
            return;
        }
        Set<String> ids = new HashSet<>();
        if (sceneManifest != null) {
            for (GameManifest.Entry entry : sceneManifest.entries()) {
                ids.add(entry.id());
            }
        }
        try {
            sceneFiles = SceneFiles.list(GameManifest.assetsDirFor(selectedEcsGame), ids);
        } catch (IOException | UncheckedIOException e) {
            sceneFiles = List.of();
            sceneProblem = "Could not list the scene files: " + e.getMessage();
            LOG.warn(sceneProblem, e);
        }
        sceneClashes = SceneFiles.clashes(sceneFiles);
    }

    /** The scene a game opens at: the last open one, else scene.main, else the first file, else a new main. */
    private Path startSceneFor(ProjectInspector.GameProject game) {
        List<SceneFiles.Entry> entries;
        try {
            entries = SceneFiles.list(GameManifest.assetsDirFor(game), Set.of());
        } catch (IOException | UncheckedIOException e) {
            entries = List.of();
        }
        return SceneFiles.startFile(entries, workspaceState.lastScene(game.root()).orElse(null),
                EcsSceneDocumentStore.fileFor(game));
    }

    /** Remembers the open scene for its game in the workspace file. */
    private void rememberLastScene() {
        String id = currentSceneId();
        if (id == null || workspaceState.lastScene(selectedEcsGame.root()).filter(id::equals).isPresent()) {
            return;
        }
        WorkspaceStore.WorkspaceState updated = workspaceState.withLastScene(selectedEcsGame.root(), id);
        workspaceState = updated;
        if (workspaceProblem != null || !keepSettings) {
            return;   // never overwrite a workspace file that could not be read
        }
        try {
            workspaceStore.save(updated);
        } catch (IOException | SecurityException e) {
            workspaceProblem = "Could not save the last open scene: " + e.getMessage();
            LOG.warn(workspaceProblem, e);
        }
    }

    /** Switches to another scene of the open game, asking first when the open one has unsaved edits. */
    private void requestOpenScene(Path file) {
        if (selectedEcsGame == null || file == null || pendingConfirmation != ConfirmationAction.NONE) {
            return;
        }
        Path target = file.toAbsolutePath().normalize();
        if (activeSceneFile != null && target.equals(activeSceneFile.toAbsolutePath().normalize())) {
            return;
        }
        if (sceneDirty || history.dirty(sceneDocument)) {
            pendingSceneFile = target;
            openConfirmation(ConfirmationAction.SWITCH_SCENE);
            return;
        }
        openScene(selectedEcsGame, target, false, false);
    }

    /** New, Rename, Duplicate and Delete: off for built-in demos (they are never saved). */
    private boolean canCreateScenes() {
        return selectedEcsGame != null && !sceneSaveBlocked() && pendingConfirmation == ConfirmationAction.NONE
                && sceneDialog == SceneDialog.NONE;
    }

    /** The game's scene files as menu items (File › Open Scene) or combo entries (the Scene panel). */
    private void drawSceneChoices(boolean menu) {
        Path open = activeSceneFile == null ? null : activeSceneFile.toAbsolutePath().normalize();
        for (SceneFiles.Entry entry : sceneFiles) {
            String label = entry.id() + (entry.inManifest() ? "" : "  (not in manifest)") + "##" + entry.file();
            boolean selected = entry.file().equals(open);
            if (menu ? ImGui.menuItem(label, "", selected) : ImGui.selectable(label, selected)) {
                requestOpenScene(entry.file());
            }
        }
        if (sceneFiles.isEmpty()) {
            ImGui.textDisabled("No scene files yet: save this one or use New Scene...");
        }
    }

    /** The Scene panel's header: the Scene combo and New, Duplicate, Rename and Delete. */
    private void drawSceneSelector() {
        String id = currentSceneId();
        ImGui.setNextItemWidth(ImGui.getFontSize() * 16f);
        if (ImGui.beginCombo("##sceneFiles", (id == null ? "" : id) + (sceneFileExists ? "" : "  (not saved yet)"))) {
            if (ImGui.isWindowAppearing()) {
                refreshSceneFiles();
            }
            drawSceneChoices(false);
            ImGui.endCombo();
        }
        ImGui.setItemTooltip("The game's scene files (core/assets/scenes); pick one to open it.");
        ImGui.beginDisabled(!canCreateScenes());
        ImGui.sameLine();
        if (ImGui.smallButton("New...")) {
            openSceneDialog(SceneDialog.NEW);
        }
        ImGui.sameLine();
        if (ImGui.smallButton("Duplicate...")) {
            openSceneDialog(SceneDialog.DUPLICATE);
        }
        ImGui.beginDisabled(!sceneFileExists);
        ImGui.sameLine();
        if (ImGui.smallButton("Rename...")) {
            openSceneDialog(SceneDialog.RENAME);
        }
        ImGui.sameLine();
        if (ImGui.smallButton("Delete")) {
            requestDeleteScene();
        }
        ImGui.endDisabled();
        ImGui.endDisabled();
        if (sceneSaveBlocked()) {
            ImGui.setItemTooltip("Built-in demos are never changed: New, Duplicate, Rename and Delete are off.");
        }
        if (!sceneClashes.isEmpty()) {
            Theme.warning("Two scene files have the same ID; see Problems.");
        }
    }

    private void openSceneDialog(SceneDialog kind) {
        if (!canCreateScenes() || (kind == SceneDialog.RENAME && !sceneFileExists)) {
            return;
        }
        refreshSceneFiles();
        Path assets = GameManifest.assetsDirFor(selectedEcsGame);
        String current = activeSceneFile == null ? "" : SceneFiles.nameOf(assets, activeSceneFile);
        String name = "";
        if (kind == SceneDialog.RENAME) {
            name = current;
        } else if (kind == SceneDialog.DUPLICATE) {
            String base = SceneFiles.nameProblem(current) == null ? current : "scene";
            name = base + "-copy";
            for (int i = 2; i < 100 && SceneFiles.nameProblem(assets, name, sceneFiles) != null; i++) {
                name = base + "-copy-" + i;
            }
        }
        sceneNameInput.set(name);
        sceneStartFrom.set(kind == SceneDialog.DUPLICATE ? 1 : 0);
        sceneDialog = kind;
        sceneDialogOpened = false;
    }

    /** The New, Duplicate and Rename Scene dialog. */
    private void drawSceneDialog() {
        if (sceneDialog == SceneDialog.NONE) {
            return;
        }
        if (selectedEcsGame == null) {
            sceneDialog = SceneDialog.NONE;
            return;
        }
        String title = switch (sceneDialog) {
            case NEW -> "New Scene";
            case DUPLICATE -> "Duplicate Scene";
            default -> "Rename Scene";
        } + "###sceneDialog";
        if (!sceneDialogOpened) {
            ImGui.openPopup(title);
            sceneDialogOpened = true;
        }
        if (!ImGui.beginPopupModal(title, ImGuiWindowFlags.AlwaysAutoResize)) {
            return;
        }
        Path assets = GameManifest.assetsDirFor(selectedEcsGame);
        String id = currentSceneId();
        ImGui.text(switch (sceneDialog) {
            case NEW -> "Name of the new scene file";
            case DUPLICATE -> "Name of the copy of " + id;
            default -> "New name for " + id;
        });
        if (ImGui.isWindowAppearing()) {
            ImGui.setKeyboardFocusHere();
        }
        ImGui.setNextItemWidth(ImGui.getFontSize() * 20f);
        ImGui.inputTextWithHint("##sceneName", "levels/forest", sceneNameInput);
        String name = sceneNameInput.get().strip();
        if (sceneDialog == SceneDialog.NEW) {
            ImGui.text("Start from:");
            ImGui.sameLine();
            ImGui.radioButton("Empty", sceneStartFrom, 0);
            ImGui.sameLine();
            ImGui.radioButton("Copy of " + id, sceneStartFrom, 1);
            ImGui.textDisabled(sceneStartFrom.get() == 0
                    ? "No entities; the Scene Settings (map, camera, music) of " + id + "."
                    : "The entities and Scene Settings of " + id + ".");
        }
        String problem = SceneFiles.nameProblem(assets, name, sceneFiles);
        if (problem == null && sceneDialog != SceneDialog.RENAME && sceneDirty) {
            problem = "Save the open scene first (Ctrl+S): the new scene opens in its place.";
        }
        if (problem == null) {
            ImGui.textDisabled("scenes/" + name + SceneFiles.SUFFIX + "  ->  " + SceneFiles.idFor(name));
        } else if (!name.isEmpty()) {
            Theme.warning(problem);
        }
        ImGui.beginDisabled(problem != null);
        boolean apply = ImGui.button(sceneDialog == SceneDialog.RENAME ? "Rename" : "Create")
                || (problem == null && ImGui.isKeyPressed(ImGuiKey.Enter, false));
        ImGui.endDisabled();
        ImGui.sameLine();
        boolean cancel = ImGui.button("Cancel") || ImGui.isKeyPressed(ImGuiKey.Escape, false);
        if (apply && problem == null) {
            SceneDialog kind = sceneDialog;
            closeSceneDialog();
            applySceneDialog(kind, name);
        } else if (cancel) {
            closeSceneDialog();
        }
        ImGui.endPopup();
    }

    private void closeSceneDialog() {
        ImGui.closeCurrentPopup();
        sceneDialog = SceneDialog.NONE;
        sceneDialogOpened = false;
    }

    /** Writes the new scene file (or moves the open one), runs assetManifest and opens it. */
    private void applySceneDialog(SceneDialog kind, String name) {
        ProjectInspector.GameProject game = selectedEcsGame;
        if (game == null || sceneSaveBlocked()) {
            return;
        }
        Path assets = GameManifest.assetsDirFor(game);
        try {
            if (kind == SceneDialog.RENAME) {
                String oldId = currentSceneId();
                activeSceneFile = SceneFiles.rename(assets, activeSceneFile, name);
                String newId = currentSceneId();
                SCENE_LOG.info("Renamed scene " + oldId + " to " + newId);
                noteCodeReferences(oldId, " (now \"" + newId + "\")");
                refreshSceneFiles();
                rememberLastScene();
                updateManifestForScene();
                return;
            }
            EcsSceneDocument document = kind == SceneDialog.NEW && sceneStartFrom.get() == 0
                    ? EcsSceneDocument.empty().withSettings(sceneDocument.settings()) : sceneDocument;
            Path file = SceneFiles.fileFor(assets, name);
            ecsSceneStore.save(file, document);
            SCENE_LOG.info((kind == SceneDialog.NEW ? "Created scene " : "Duplicated scene " + currentSceneId()
                    + " as ") + SceneFiles.idFor(name) + ": " + file);
            updateManifestForScene();
            openScene(game, file, true, false);
        } catch (IOException | RuntimeException e) {
            sceneProblem = "Could not " + (kind == SceneDialog.RENAME ? "rename the scene to " : "create ")
                    + "scenes/" + name + SceneFiles.SUFFIX + ": " + e.getMessage();
            LOG.warn(sceneProblem, e);
        }
    }

    /** Lists the game code that still names {@code sceneId} as a string in Problems (the editor never edits code). */
    private void noteCodeReferences(String sceneId, String suffix) {
        sceneCodeNotes.clear();
        Path root = selectedEcsGame.root();
        try {
            for (SceneFiles.CodeReference ref : SceneFiles.codeReferences(root, sceneId)) {
                sceneCodeNotes.add("Scene: " + root.relativize(ref.file()).toString().replace('\\', '/') + ":"
                        + ref.line() + " still names \"" + sceneId + "\"" + suffix + "; fix the code by hand.");
            }
        } catch (IOException | UncheckedIOException e) {
            sceneCodeNotes.add("Scene: could not search the game code for \"" + sceneId + "\": " + e.getMessage());
        }
    }

    private void clearEcsWorld() {
        selectedEcsGame = null;
        activeSceneFile = null;
        sceneFiles = List.of();
        sceneClashes = Map.of();
        sceneCodeNotes.clear();
        playSceneSupported = false;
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
        prefabPreview.close();
        prefabs = null;
        inspectPrefab = false;
        prefabActive = false;
        prefabTasksPending = false;
        prefabManifestPending = false;
        if (assetBrowser != null) {
            assetBrowser.dispose();
            assetBrowser = null;
        }
        shownAssetSelection = null;
        health = null;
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
        inspectPrefab = false;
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
            LOG.warn(projectOpenProblem, e);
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
            PROJECT_LOG.info("Creating game " + gameNameInput.get());
            taskRunner.createGame(projectInspection, options);
        } catch (IOException | IllegalArgumentException | IllegalStateException e) {
            gameCreationProblems = List.of(e.getMessage());
            PROJECT_LOG.warn("Could not create the game: " + e.getMessage(), e);
        }
    }

    private void refreshProjectAfterTask() {
        long taskVersion = taskRunner.taskVersion();
        Integer exitCode = taskRunner.exitCode();
        if (taskVersion == refreshedTaskVersion || exitCode == null) {
            return;
        }
        refreshedTaskVersion = taskVersion;
        if (assetBrowser != null) {
            assetBrowser.refreshQuietly();   // a task may have written files or manifest entries (F-054, F-055)
        }
        materialManifests.clear();   // F-059: new shader and material entries
        for (OpenMaterial material : openMaterials) {
            material.panel().preview().reload();
        }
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
            refreshSceneFiles();   // F-070: "(not in manifest)" marks
        }
        refreshAnimationsAfterTask(taskVersion);
        try {
            projectInspection = projectInspector.inspect(projectInspection.root());
        } catch (IOException e) {
            projectOpenProblem = "Task completed, but project discovery failed: " + e.getMessage();
            LOG.warn(projectOpenProblem, e);
        }
    }

    /** Saves every open document that has edits and can be saved (Save and Exit, the error dialog). */
    private void saveAllDocuments() {
        if (sceneDirty) {
            saveEcsWorld();
        }
        if (prefabsDirty()) {
            prefabs.saveAll(prefabHost);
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
        for (OpenMaterial material : openMaterials) {
            if (material.panel().dirty()) {
                material.panel().save(material.host());
            }
        }
        for (OpenParticle particle : openParticles) {
            if (particle.panel().dirty()) {
                particle.panel().save(particle.host());
            }
        }
        for (OpenUiLayout layout : openUiLayouts) {
            if (layout.panel().dirty()) {
                layout.panel().save(layout.host());
            }
        }
        for (OpenInput input : openInputs) {
            if (input.panel().dirty()) {
                input.panel().save(input.host());
            }
        }
        for (OpenRoomSet set : openRoomSets) {
            if (set.panel().dirty()) {
                set.panel().save();
            }
        }
        for (OpenWorld world : openWorlds) {
            if (world.panel().dirty()) {
                world.panel().save();
            }
        }
        for (OpenLevelGraph graph : openLevelGraphs) {
            if (graph.panel().dirty()) {
                graph.panel().save();
            }
        }
    }

    /** F-060: the Scene View's Lighting and Light gizmos toggles and preview layers, as remembered for the game. */
    private void applySceneViewLighting(ProjectInspector.GameProject game) {
        WorkspaceStore.SceneViewLighting s = workspaceState.sceneViewLighting(game.root());
        sceneView.setLightingOn(s.lighting());
        sceneView.setLightGizmos(s.gizmos());
        sceneView.setLightingLayers(s.layers());
        sceneView.setParticlesOn(s.particles());
        savedSceneViewLighting = s;
    }

    /** F-060: writes the Scene View's lighting state to {@code workspace.json} when it changed. */
    private void rememberSceneViewLighting() {
        if (selectedEcsGame == null || savedSceneViewLighting == null) {
            return;
        }
        WorkspaceStore.SceneViewLighting current = new WorkspaceStore.SceneViewLighting(sceneView.lightingOn(),
                sceneView.lightGizmos(), sceneView.lightingLayersDerived() ? null : sceneView.lightingLayers(),
                sceneView.particlesOn());
        if (current.equals(savedSceneViewLighting)) {
            return;
        }
        savedSceneViewLighting = current;
        WorkspaceStore.WorkspaceState updated = workspaceState.withSceneViewLighting(selectedEcsGame.root(), current);
        workspaceState = updated;
        if (workspaceProblem != null || !keepSettings) {
            return;   // never overwrite a workspace file that could not be read
        }
        try {
            workspaceStore.save(updated);
        } catch (IOException | SecurityException e) {
            workspaceProblem = "Could not save the Scene View lighting: " + e.getMessage();
            LOG.warn(workspaceProblem, e);
        }
    }

    /** The Build panel (F-066): targets, pre-flight checks, builds and kept releases. */
    private void drawBuildPanel() {
        if (!buildOpen.get()) {
            return;
        }
        if (buildFocusPending || screenshotRun != null && screenshotRun.build() != null) {
            ImGui.setNextWindowFocus();
            buildFocusPending = false;
        }
        if (ImGui.begin(Icons.title(Icons.GAME, "Build", BUILD_WINDOW), buildOpen)) {
            buildPanel.draw(buildHost);
        }
        ImGui.end();
    }

    /** Tasks › Build › target (F-066): opens the Build panel on that target. */
    private void openBuild(ReleaseTarget target) {
        buildPanel.setTarget(target);
        buildOpen.set(true);
        buildFocusPending = true;
    }

    /** The Audio panel (F-064): the game's sounds and music, preview playback and a crossfade test. */
    private void drawAudioPanel() {
        audioPanel.update();   // fades run while the panel is hidden too
        if (!audioOpen.get()) {
            return;
        }
        if (audioFocusPending || screenshotRun != null && screenshotRun.audio()) {   // the screenshot shows this tab
            ImGui.setNextWindowFocus();
            audioFocusPending = false;
        }
        if (ImGui.begin(Icons.title(Icons.AUDIO, "Audio", AUDIO_WINDOW), audioOpen)) {
            audioPanel.draw(audioHost);
        }
        ImGui.end();
    }

    /** Scene Settings › Music › Preview (F-064, decision 4A): the scene's track with its fade and loop. */
    private void drawSceneMusicPreview(String id, float fade, boolean loop) {
        audioPanel.refresh(audioHost);
        AudioItem item = audioPanel.catalog().item(id);
        AudioPlayer player = audioPanel.player();
        boolean playing = id.equals(player.currentMusic());
        ImGui.beginDisabled(item == null || !player.available());
        if (ImGui.button(playing ? Icons.label(Icons.STOP, "Stop##sceneMusic")
                : Icons.label(Icons.PLAY, "Preview##sceneMusic"))) {
            if (playing) {
                player.stopMusic();
            } else {
                player.playMusic(item.id(), item.file(), fade, loop);
            }
        }
        ImGui.endDisabled();
        ImGui.setItemTooltip(item == null ? "No music asset " + id
                : !player.available() ? "Audio output is not available"
                : "Plays the track in the editor with this fade and loop, at the Audio panel's volumes");
        if (playing) {
            ImGui.sameLine();
            ImGui.progressBar(player.levels()[0], ImGui.getFontSize() * 8f, 0f, String.format(java.util.Locale.ROOT,
                    "%.1f s", player.musicPosition()));
        }
    }

    /** The Lighting panel (F-060): budgets, preview layers and checks of the lit Scene View. */
    private void drawLightingPanel() {
        if (!lightingPanelOpen.get()) {
            return;
        }
        int findings = selectedEcsGame == null ? 0 : sceneView.lightingFindings().size();
        if (ImGui.begin(Icons.title(findings == 0 ? Icons.SUN : Icons.WARNING,
                "Lighting" + (findings == 0 ? "" : " (" + findings + ")"), LIGHTING_WINDOW_ID), lightingPanelOpen)) {
            if (selectedEcsGame == null) {
                ImGui.textDisabled("No ECS World open.");
            } else {
                LightingPreview preview = sceneView.lighting();
                LightingPanel.Action action = lightingPanel.draw(new LightingPanel.View(sceneView.lightingOn(),
                        preview.failure(), preview.stats(), preview.settings(), sceneView.lightingLayers(),
                        sceneView.lightingLayersDerived(), sceneView.lightingFindings()));
                if (action.deriveLayers()) {
                    sceneView.setLightingLayers(null);
                } else if (action.layers() != null) {
                    sceneView.setLightingLayers(action.layers());
                }
                if (action.select() != null && sceneDocument.entity(action.select()) != null) {
                    sceneViewHost.select(action.select());
                }
            }
        }
        ImGui.end();
    }

    /** Saves the {@code ui} block of {@code workspace.json} (F-068, F-069); a failure is a Problems line. */
    private void saveUi(WorkspaceStore.UiSettings ui) {
        WorkspaceStore.WorkspaceState updated = workspaceState.withUi(ui);
        workspaceState = updated;
        if (workspaceProblem != null || !keepSettings) {
            return;   // never overwrite a workspace file that could not be read
        }
        try {
            workspaceStore.save(updated);
        } catch (IOException | SecurityException e) {
            workspaceProblem = "Could not save the editor settings: " + e.getMessage();
            LOG.warn(workspaceProblem, e);
        }
    }

    private void loadWorkspace() {
        try {
            workspaceState = workspaceStore.load();
        } catch (IOException e) {
            workspaceState = WorkspaceStore.WorkspaceState.empty();
            workspaceProblem = e.getMessage();
            LOG.error("Could not read " + workspaceStore.file() + ": " + e.getMessage(), e);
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
            LOG.warn(projectOpenProblem, e);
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
            LOG.warn(projectOpenProblem, e);
            return;
        }
        PROJECT_LOG.info("Opened project " + root + " ("
                + (projectInspection.supported() ? "supported" : "not supported") + ")");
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
            LOG.warn(workspaceProblem, e);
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
            LOG.warn(workspaceProblem, e);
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
            audioPanel.player().dispose();   // F-064
            buildPanel.dispose();   // F-066
            androidPlay.stop();   // F-071: the app on a device stops; an emulator keeps running
            closeGameView();
            sceneView.dispose();
            prefabPreview.dispose();
            if (assetBrowser != null) {
                assetBrowser.dispose();
            }
            for (OpenMap map : openMaps) {
                map.panel().dispose();
                if (map.pinned() != null) {
                    map.pinned().dispose();
                }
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
            for (OpenMaterial material : openMaterials) {
                material.panel().dispose();
            }
            openMaterials.clear();
            for (OpenParticle particle : openParticles) {
                particle.panel().dispose();
            }
            openParticles.clear();
            for (OpenUiLayout layout : openUiLayouts) {
                layout.panel().dispose();
            }
            openUiLayouts.clear();
            for (OpenInput input : openInputs) {
                input.panel().dispose();
            }
            openInputs.clear();
            for (OpenRoomSet set : openRoomSets) {
                set.panel().dispose();
            }
            openRoomSets.clear();
            for (OpenWorld world : openWorlds) {
                world.panel().dispose();
            }
            openWorlds.clear();
            for (OpenLevelGraph graph : openLevelGraphs) {
                graph.panel().dispose();
            }
            openLevelGraphs.clear();
            for (GameSteps steps : levelgenSteps.values()) {
                steps.close();
            }
            levelgenSteps.clear();
            for (AnimationAssets assets : animationAssets.values()) {
                assets.dispose();
            }
            animationAssets.clear();
            newTilesetDialog.dispose();
            closeLink();
            taskRunner.close();
            if (playCopyGame != null) {
                DemoPlayCopy.delete(DemoPlayCopy.defaultTempRoot(), playCopyGame);
                playCopyGame = null;
            }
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
