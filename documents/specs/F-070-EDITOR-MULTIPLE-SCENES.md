# F-070 — Multiple Scenes per Game in the Editor

- Status: Implemented 2026-12-09 (approved 2026-12-09 with decisions 1A–6A; I-1347 done)
- Phase: 7 (editor Phase C follow-up)
- Module / package:
  - `tools/editor`: `scene` (scene file list, names and paths), `app` (World panel, menus, prompts,
    Play), `project` (workspace memory), `assets` (open a scene asset), `play` (start at a scene);
  - with decision 3A, `ember-core` `dev.ember2d.app` (`EngineConfig.sceneForFile`, the dev start
    property) and the blank template in `tools/new-game`;
  - with decision 6A, a new feature demo `demos/demo-scenes`.
- Depends on:
  - F-042, F-045 (scene files as `scene` assets), F-046 (scene settings), F-047 (Play, hot reload,
    demo play copies), F-048 (undo), F-050 (Scene View), F-051 (game link), F-053 (prefab rename
    across scene files), F-055 (asset references), F-043/F-044 (prompts, Recycle Bin).
- Tasks: I-1347

## Change request
- **Motivation:** a real game has several screens and levels, each with its own entities, map,
  camera and music. The runtime already supports this: a game may have any number of `Scene`
  classes, the manifest tool gives every `scenes/<name>.scene.json` the ID `scene.<name>`, and
  `SceneLoader.load(world, id, sprites)` loads any of them. Only the editor is limited: F-042 and
  F-045 fixed the file at `scenes/main.scene.json` to keep the first slice small, and F-045 lists
  "multiple scenes per game in the editor" as a non-goal. Today a second scene can only be written
  by hand.
- **Findings in the code (2026-12-09):**
  - `EcsSceneDocumentStore.fileFor(game)` always returns `core/assets/scenes/main.scene.json`;
    `openEcsWorld` uses it. Everything after that already works from `activeSceneFile`: save, the
    manifest update for a new file, close, delete, the window title, demo play copies (F-047).
  - `AssetReferenceIndex` (F-055) and `PrefabReferences` (F-053) already read every
    `scenes/**/*.scene.json`.
  - Delete Scene removes the file with `Files.delete` (after a confirmation), not to the Recycle Bin.
  - Play runs `:demos:<game>:desktop:run`; the game always starts at `config.firstScene`. The editor
    has no way to start the game at another scene. Hot reload restarts the current scene after any
    scene file changes.
  - The World panel's help text names `scene.main`.

## Goal
Create, open, switch, rename, duplicate and delete any number of scene files per game in the editor,
and play the game starting at the scene being edited.

## Decisions (for approval)
1. **Where scene files live and how they are named:**
   - **A (recommended):** `core/assets/scenes/<name>.scene.json` with ID `scene.<name>`, as the
     manifest tool already does. New, Rename and Duplicate take a name of lower-case letters,
     digits, `-` and `_`, optionally in folders (`levels/forest` → `scenes/levels/forest.scene.json`,
     ID `scene.levels.forest`). Existing files with other names still open.
   - **B:** flat names only, no folders.
2. **How many scenes are open at once:**
   - **A (recommended):** one at a time. The World panel gets a **Scene** list; switching scenes asks
     to save or discard unsaved edits (as switching games does). The Inspector, Scene View, undo
     history, live link and Scene Settings keep working on one document, as now.
   - **B:** a tab per open scene, each with its own history and Scene View. Much larger: the
     World panel, Inspector, Scene View, prefab preview and the live link all assume one scene.
3. **Playing a scene other than the first:**
   - **A (recommended):** two commands. **Play** (`F5`) runs the game as now, from `firstScene`.
     **Play This Scene** (`Ctrl+F5`) starts the game at the open scene. It passes the dev-only system
     property `ember.playScene=<scene id>` (through the init script F-047 already uses), and
     `EmberGame` starts with `config.sceneForFile.apply(id)` instead of `firstScene`. A new
     `EngineConfig.sceneForFile` (`Function<String, Scene>`, default null) is how a game says which
     `Scene` class shows a scene file. The blank template sets it to `MainScene::new`, with
     `MainScene(String sceneId)` loading that file, so new games support it at once. When it is null,
     or the property is set outside dev mode, the game starts at `firstScene` and logs why. The
     editor greys **Play This Scene** for games whose sources never set `sceneForFile`, with that
     reason as a tooltip.
   - **B:** no runtime change: Play always starts at `firstScene`, and the player walks to the scene.
4. **Rename and Delete when game code names the scene:**
   - **A (recommended):** the editor never edits Java code. **Rename** moves the file, runs
     `assetManifest`, and lists every place in the game's `core/src` that contains the old ID as a
     string (for example `"scene.level2"`) in Problems as warnings to fix by hand. **Delete** moves
     the file to the Recycle Bin (as deleting a game does) and lists the same places. Both also list
     the other scene files that reach it, if any (none today: scene files do not name other scenes).
   - **B:** rename the string in Java sources too. Risky: the ID may be built at run time or shared.
5. **What a new scene contains:**
   - **A (recommended):** **New Scene…** offers **Empty** (no entities; the Scene Settings of the
     scene that is open, so the same map, camera and music start out set) or **Copy of the open
     scene**. Duplicate is the same as the copy option.
   - **B:** always empty.
6. **Demo:**
   - **A (recommended):** a new small feature demo `demos/demo-scenes`: three scene files (`town`,
     `forest`, `cave`) with their own maps or colours and entities, a door entity in each that moves
     to the next scene (`replace` with a fade), and `sceneForFile` set, so Play This Scene works for
     each. Existing demos are not changed (demo policy).
   - **B:** no new demo; extend `demo-scene-data`. This goes against the demo policy.

## Scope
With decisions 1A–6A:
- **Scene list:** the game's scene files (every `scenes/**/*.scene.json`, sorted by ID, `scene.main`
  first), shown in the World panel as a **Scene** combo, and under **File › Open Scene**. A file that
  is not in the manifest yet is marked "(not in manifest)".
- **Commands** (File and Scene menus, and buttons beside the Scene combo):
  - **New Scene…** — name, Empty or Copy of the open scene; writes the file, runs `assetManifest`,
    opens it;
  - **Open Scene** — switch the World panel to another scene (save/discard/cancel prompt first);
  - **Rename Scene…**, **Duplicate Scene…** — as decisions 1 and 4;
  - **Delete Scene** — to the Recycle Bin, with a confirmation naming the file and listing code
    references;
  - **Play This Scene** (`Ctrl+F5`) — decision 3.
- **Opening a game** (Open ECS World) opens the scene that was open last for that game (kept in the
  workspace file), else `scene.main`, else the first scene file, else a new unsaved `main`.
- **Assets panel:** a `scene` asset gets **Open in World** (and double-click opens it).
- **Built-in demos:** every scene can be opened and edited; nothing is saved, and New, Rename,
  Duplicate and Delete are off (demo editing rule). Play This Scene on a demo uses the demo play copy
  (F-047) for the open scene.
- **Help text:** the World panel's text names the open scene's ID, not `scene.main`.
- **Runtime (3A):** `EngineConfig.sceneForFile`, the `ember.playScene` dev property in `EmberGame`,
  and the blank template's `MainScene(String sceneId)` and `config.sceneForFile`.
- **Problems:** code references after Rename/Delete (decision 4); two scene files whose names give
  the same ID (for example `a/b.scene.json` and `a.b.scene.json`).

## Non-goals
- Several scenes open at once (decision 2B), or a scene graph/flow editor.
- Editing Java code (scene classes, `replace` calls, `sceneForFile`).
- Scene files that reference each other (doors with a target scene as data), entity references
  across scenes, carrying entities between scenes, additive scene loading.
- Changes to the scene file format (stays version 1, F-045/F-046).
- Hot reload changes: saving any scene file still restarts the running scene (F-047).

## User-facing behaviour
- **World panel header:** `Scene: [scene.forest ▼]  New…  Duplicate…  Rename…  Delete`, then the
  file path and entity count as now. The combo lists the game's scenes; picking one switches (with
  the save prompt when there are unsaved edits).
- **New Scene dialog:** `Name: [levels/forest]`, `Start from: (•) Empty  ( ) Copy of scene.town`,
  a line `scenes/levels/forest.scene.json → scene.levels.forest`, Create / Cancel. A name that exists
  or is not valid is refused with the reason.
- **Rename:** the same name field; after it, Problems lists e.g.
  `core/src/.../TownScene.java:42 still names "scene.forest" (now "scene.woods")`.
- **Delete:** "Move scenes/forest.scene.json to the Recycle Bin? Game code that names
  scene.forest: TownScene.java:42." Delete / Cancel.
- **Play This Scene:** the toolbar shows Play and a "Play this scene" button; the status bar says
  `Playing demo-scenes from scene.forest`. For a game without `sceneForFile` the button is greyed:
  "This game does not set config.sceneForFile, so it can only start at its first scene."
- **Undo:** each scene has its own history while it is open; switching scenes starts a new history
  (as switching games does today).

## API sketch
**Runtime (`ember-core`, decision 3A):**
```java
// dev.ember2d.app.EngineConfig (@PublicApi)
/**
 * Which scene shows a scene file, by its manifest ID (F-070): lets a dev run start at any scene file
 * (the editor's Play This Scene). Null: dev runs always start at firstScene.
 */
public Function<String, Scene> sceneForFile;

// dev.ember2d.app.EmberGame (package-private start logic)
static final String PLAY_SCENE_PROPERTY = "ember.playScene";   // read only when devMode is true
```
**Blank template (`tools/new-game`):**
```java
config.firstScene = () -> new MainScene(MainScene.SCENE);
config.sceneForFile = MainScene::new;          // Play This Scene in the editor

final class MainScene extends Scene {
    static final String SCENE = "scene.main";
    private final String sceneId;
    MainScene(String sceneId) { this.sceneId = sceneId; }
    // enter: load sceneId when it exists, as now
}
```
**Editor (`tools/editor`):**
```java
// dev.ember2d.editor.scene
public final class SceneFiles {
    public record Entry(String id, Path file, boolean inManifest) {}
    public static List<Entry> list(Path assetsDir, Set<String> manifestIds) throws IOException;
    public static Path fileFor(Path assetsDir, String name);          // name: "levels/forest"
    public static String idFor(String name);                          // "scene.levels.forest"
    public static String nameProblem(String name);                    // null when valid
    public static List<CodeReference> codeReferences(Path gameRoot, String sceneId) throws IOException;
    public record CodeReference(Path file, int line, String text) {}
}
// EcsSceneDocumentStore.fileFor(game) stays (the default scene) for callers that need main.

// dev.ember2d.editor.project.WorkspaceStore
public WorkspaceState withLastScene(Path gameRoot, String sceneId);
public Optional<String> lastScene(Path gameRoot);

// dev.ember2d.editor.play
static boolean supportsPlayScene(Path gameRoot);   // the game's core sources mention sceneForFile
```

## Data model
- No change to scene files (version 1).
- Workspace file: per game, `lastScene` (a scene ID), next to the existing per-game entries.
- Dev run: the system property `ember.playScene=<scene id>`, set by the editor's init script for the
  run task (as `ember.assetsDir` is for demo play copies).

## Dependencies
No new libraries. In `ember-core` only `dev.ember2d.app` changes (`Scene`, `EngineConfig` and `EmberGame` are all there).
`tools/editor` uses its own `project`, `scene`, `play` and `assets` packages as now.

## Lifecycle/resource ownership
- Switching scenes closes the open scene's document, history and Scene View content and opens the
  new one, exactly as switching games does now (minus the game-wide panels).
- New/Rename/Duplicate write files atomically (temp file and move); Delete uses the Recycle Bin
  helper already used for games.
- Play This Scene writes the same temporary init script as F-047 and removes it after the run.

## Error handling
- Invalid or taken names: refused in the dialog, nothing written.
- A scene file that fails to load: the switch fails with the reason (as opening a game does), and
  the previous scene stays open.
- `assetManifest` failing after New/Rename: the file is kept, and the message says to run
  `gradlew assetManifest -Pgame=<game>` (as for scenes today).
- Runtime: `ember.playScene` set but `sceneForFile` null, the ID not in the manifest, or the
  function returning null: log a warning naming the reason and start at `firstScene`. Outside dev
  mode the property is ignored.

## Performance considerations
Listing scene files walks `core/assets/scenes/` (tens of files) on open and after file changes; the
code reference search reads `core/src/**/*.java` only on Rename and Delete.

## Worked example
`demo-scenes`:
```java
config.firstScene = () -> new AreaScene("scene.town");
config.sceneForFile = AreaScene::new;

final class AreaScene extends Scene {
    private final String sceneId;
    AreaScene(String sceneId) { this.sceneId = sceneId; }

    @Override
    protected void enter(EngineContext context) {
        // sprites, texts, door system...
        new SceneLoader(context.assets(), context.prefabs(), context.renderer(), context.audio(),
                context.time()).load(world(), sceneId, sprites);
    }

    void enterDoor(String target) {   // the door's Door component names the next scene file
        context().scenes().replace(new AreaScene(target), Transition.fade(0.3f));
    }
}
```
In the editor: open `demo-scenes`, pick `scene.forest` in the Scene list, move a tree, and press
Play This Scene: the game starts in the forest with the change (from the demo play copy).

## Acceptance criteria
- A game with no scene files can create `main` and then `levels/forest`; both appear in the Scene
  list and in the manifest as `scene.main` and `scene.levels.forest`.
- Switching scenes with unsaved edits asks Save / Discard / Cancel; Cancel keeps the edits.
- Rename moves the file, updates the manifest, keeps the scene open and lists code references.
- Delete moves the file to the Recycle Bin and lists code references; the list falls back to
  another scene.
- The last open scene per game is reopened after restarting the editor.
- Built-in demos: all scenes open and edit; nothing is written; New/Rename/Duplicate/Delete are off.
- Play This Scene starts a template game and `demo-scenes` at the open scene; a game without
  `sceneForFile` starts at `firstScene` with a logged reason, and the editor greys the command.
- Asset references (F-055) and prefab rename (F-053) keep covering every scene file (regression).
- Passing builds: editor, ember-core, new-game and demo tests, `verifyModuleDependencies`,
  `:ember-android:assembleRelease` and `:demos:demo-scenes:android:assembleRelease`.

## Tests
- **Editor:** `SceneFilesTest` (list, sorting, folders, IDs, name problems, same-ID clash, code
  references with line numbers); `WorkspaceStoreTest` (last scene per game, kept by other changes);
  an app-level test for switching with the dirty prompt (as the existing scene lifecycle tests).
- **ember-core:** `EmberGame` start: `ember.playScene` with `sceneForFile` set, unset, unknown ID,
  null result, and outside dev mode.
- **new-game:** the blank template compiles and sets `sceneForFile`; `MainScene` loads the given ID.
- **Demo:** a headless smoke test that each scene file spawns, and that each door names a scene
  that exists.
- **GL check (scripted):** the editor screenshot run with `--scene <id>` (new flag) for two scenes;
  the game run with `ember.playScene` for two scenes.
- **Manual (for the developer):** the dialogs, the prompts, Play This Scene from the toolbar.

## Risks/open questions
- **Play This Scene needs game code** (decision 3A): older games and the existing demos do not set
  `sceneForFile`, so the command is greyed for them until their code adds it.
- **Detecting `sceneForFile` by reading sources** is a heuristic; a game that sets it in an unusual
  way may be greyed wrongly. The runtime still falls back safely.
- **Hot reload** restarts the running scene when any scene file is saved, even another one; harmless
  but noticeable.
- **Code reference search** finds string literals only; IDs built at run time are not found.
- **Task ID:** I-1347 is proposed here (next free ID in the scene I-134x group).

## Implementation notes (2026-12-09, I-1347)
- **Runtime:** `EngineConfig.sceneForFile` and `EmberGame.startScene` (package-private, tested by
  `StartSceneTest`); the property is read only in dev mode. The blank template's `MainScene(String
  sceneId)` and `config.sceneForFile = MainScene::new`.
- **Editor:** `scene.SceneFiles` (list, IDs, names, `startFile`, clashes, rename, Recycle Bin delete,
  code references, `supportsPlayScene`); `WorkspaceStore` `lastScenes`; `DemoPlayCopy.playSceneScript`
  and `initScript(game, assetsDir, playScene)`; `AssetsPanel.OpenTarget.SCENE` ("Open in World");
  `EditorMain --scene <id>`.
- **Deviations:**
  - The Scene combo and New/Duplicate/Rename/Delete sit in the **Scene** panel, under
    "ECS World: <game>", where the scene's file path and entity count already were; the World panel
    keeps the entity list. The Scene menu has Rename/Duplicate/Delete Scene…; File has New Scene… and
    an Open Scene submenu.
  - New and Duplicate are refused (with the reason in the dialog) while the open scene has unsaved
    edits, instead of a second save prompt: the new scene opens in place of the current one.
  - `supportsPlayScene` is in `SceneFiles` (package `scene`), not in `play`; it looks for
    `.sceneForFile` in `core/src/main`.
  - The Play This Scene init script is written to the same temp folder as demo play copies and is
    replaced on the next Play and deleted when the editor exits (as the F-047 copy), not right after
    the run.
  - No app-level test of the switch prompt: there is no headless harness for `EditorApplication`
    (it needs a GL and ImGui context). The rule for which scene a game opens at is tested in
    `SceneFilesTest`; the dialogs and prompts are on the manual checklist.
  - `demo-scenes` colours each area with an `Area` component (title and colour, edited in the
    Inspector) drawn as a tinted tile; it has no Tiled maps.
  - Also fixed: the blank template's `MainScene` had its `assetGroup()` javadoc above the constructor.
