# F-047 — Play from Editor: Play/Stop and Live Scene Reload

- Status: Implemented (approved 2026-12-07; I-1342 done 2026-12-07)
- Amended 2026-12-08 (developer request): built-in `demo-*` games are **editable but never saved**. Every edit,
  undo and preview works; Save, Ctrl+S and actions that create files are off, and demo edits never prompt on
  close or exit. See the F-045 amendment. Notes below that say "read-only" for demos record the earlier rule.
- Phase: 7
- Module / package: `tools/editor`; `ember-core` / `ember.app` (hot reload, dev builds only);
  `tools/new-game` (blank template)
- Depends on: ADR-027, F-008 (hot reload), F-027 (`newGame`), F-044 (workbench, exit guard),
  F-045, F-046
- Tasks: I-1342 (third Phase C slice; an embedded in-editor preview, pause/step and the System
  Pipeline panel stay in later tasks)

## Change request
- **Motivation:** The Phase C gate asks to "edit a scene …, save/reopen without data loss, run the
  preview, and verify that the game runtime loads the same scene definition". The editor can save
  a scene (F-045/F-046) and the games table has a Run button, but:
  - a game generated with `newGame` never loads `scene.main`: its `MainScene` hard-codes a title;
  - Run is not tied to the open scene: it does not save first, and Stop is only the generic
    "Cancel Task" button;
  - saving while the game runs reloads the scene's JSON (hot reload, F-008), but nothing respawns,
    so the running game does not show the change.
- **Requirement change:**
  1. **Play / Stop** for the open ECS world: Scene › Play (`F5`) saves the scene if it has
     unsaved edits and then starts the game's desktop dev launcher. Scene › Stop (`Shift+F5`)
     ends it.
  2. **Live scene reload:** in dev builds, when a `scene` asset changes and the running scene does
     not handle it, the engine restarts the current scene, as it already does for maps. Saving in
     the editor therefore shows up in the running game within a frame or two.
  3. **Blank template loads the scene file:** a newly generated game's `MainScene` loads
     `scene.main` with `SceneLoader` when its manifest contains it, and keeps today's bobbing title
     only when there is no scene file yet.
- **Affected specifications:**
  - F-008: "restart the current scene after an unhandled map change" becomes "… map or scene
    change".
  - F-027: the blank template's `MainScene` changes.
  - F-044: Scene menu items and shortcuts; the exit guard also stops a running game.
- **Impacted data and APIs:** no file format changes and no new public API. `Scene.onAssetReloaded`
  javadoc gains the `scene` type. The template change affects only games generated afterwards;
  existing generated games and demos are not touched.
- **Risks:** a scene file with a map whose asset group the template does not load; see Error
  handling and Risks.
- **Tests:** `ember-core` hot-reload test, `tools/new-game` template test, editor tests, and a
  manual smoke test on a throwaway generated game.
- **Rollout:** additive. Release builds have no hot reload and are unchanged.

## Goal
Edit a scene in the editor, press `F5`, see it running, change it, press `Ctrl+S`, and see the
change in the running game, without leaving the editor or touching code.

## Scope
- **Editor**
  - Scene menu: Play (`F5`), Stop (`Shift+F5`).
  - Scene panel: a Play/Stop button and a status line: "Playing <game> — saving reloads the scene"
    or "Stopped (exit code N)".
  - Play is enabled when an ECS world is open and no Gradle task is running. Stop is enabled while
    the Play process runs.
  - Play order:
    1. if the scene is dirty and writable, save it the way `Ctrl+S` does, including the first-save
       manifest update;
    2. wait for that manifest task to finish, if one was started;
    3. start `:demos:<game>:desktop:run`.

    If the save or the manifest task fails, the game does not start and Problems says why.
  - Built-in `demo-*` games stay read-only. Play runs them without saving, which is the same as Run.
  - Stop cancels the process tree, like Cancel Task does today. Task Output shows the game's log as
    for any task.
  - While playing, `Ctrl+S` saves as usual; the running game picks the file up through hot reload.
  - Exit while playing: the existing exit guard runs first (save/discard/cancel). After that, the
    editor stops the game as it closes (`GradleTaskRunner.close()` already destroys the tree).
- **`ember-core` (`ember.app`, dev builds only):** in `HotReload.step()`, a reloaded asset of type
  `scene` that the current scene does not handle triggers the same `scenes.restart()` as a map
  change. The existing rules still apply: `canRestart()`, retrying a broken scene after any fix,
  and the long-frame reset.
- **`tools/new-game` blank template:** `MainScene.enter` checks
  `context.assets().contains("scene.main")`:
  - **present:** it builds the sprite and text render systems and calls
    `new SceneLoader(...).load(world, "scene.main", sprites)`, with no title and the hint kept;
  - **absent:** it behaves exactly as today.

  The template's comment explains `assetGroup()` for maps, pointing at the editor's Scene Settings
  hint. A scene file that is invalid or names an unloaded map throws; in dev builds the engine
  already logs this and keeps the scene broken until the next hot reload fixes it.

## Non-goals
- No embedded game view inside the editor window. The game runs in its own window, and an embedded
  preview stays in a later task.
- No pause/step, no runtime inspection of the running world, and no editing of runtime values.
- No choice of start scene: the game starts at its first scene, which loads `scene.main`. The
  editor still edits one scene per game.
- No change to existing demos or existing generated games (demo policy). No Android play from the
  editor.
- No new demo. Live reload of a scene file is engine dev tooling, shown through a generated game
  (see Risks).

## User-facing behaviour
1. Create a game with Create Game, then open its ECS world.
2. Add entities and set a map and music.
3. Press `F5`. The scene is saved, `scene.main` is added to the manifest, and the game window
   opens showing the scene.
4. Move an entity in the Inspector and press `Ctrl+S`. The game restarts its scene and shows the
   entity in the new place. Task Output logs "Restarting the current scene for the changed scene".
5. Press `Shift+F5`, or close the game window. The status line shows "Stopped".

## API sketch
No new public types.
```java
// ember.app.HotReload (package-private) — one condition widened
String type = event.type();
restart |= !handled && (type.equals(AssetManifest.Type.MAP.manifestName())
        || type.equals(AssetManifest.Type.SCENE.manifestName()));

// tools/editor — EditorApplication (private)
private void play();          // save-if-dirty → (await manifest task) → taskRunner.runDesktop(...)
private void stopPlay();      // taskRunner.cancel() when the running task is the play task
private boolean isPlaying();  // play task started and its process alive
// GradleTaskRunner gains: synchronized String taskName()  (which task is running, for the status)

// tools/new-game blank MainScene.java.tmpl (generated code, sketch)
if (context.assets().contains("scene.main")) {
    new SceneLoader(context.assets(), prefabs, context.renderer(), context.audio(), context.time())
            .load(world, "scene.main", sprites);
} else {
    // today's bobbing title
}
```
The template builds `PrefabLibrary` from the game's `ComponentRegistry`. Before writing the code,
I'll confirm how the template's `_Components_` class reaches the scene; it is the same wiring
`demo-scene-settings` uses.

## Data model
Unchanged.

## Dependencies
No new libraries. The template's `MainScene` uses `ember.scene` and `ember.data`; game code may
depend on tier-5 packages.

## Lifecycle/resource ownership
- The play process belongs to `GradleTaskRunner`, the same single-task slot Run and Create Game
  use. Starting another task while playing is disabled.
- A scene restarted by hot reload goes through `exit` and `enter` as for maps. The world and its
  UI are rebuilt, and asset groups stay loaded.

## Error handling
- Save failure before Play: nothing starts; Problems shows "Play: could not save the scene: …".
- Manifest task failure on first save: nothing starts; Problems shows "Play: asset manifest update
  failed (exit N)".
- Gradle or game start failure: Task Output shows the log; the status shows the exit code.
- Invalid scene file while playing: the engine logs the `SceneDataException` and keeps the scene
  broken. The next save that fixes the file restarts it, using the existing broken-scene retry.
- Map group not loaded (template game): the F-046 message ("… return its asset group from
  assetGroup() …") appears in Task Output.

## Performance considerations
A scene restart on save costs one long frame, already handled by `hotReloadResets`. Nothing
changes when the scene file is not touched.

## Worked example
1. Create Game `play-smoke` (blank) and open its ECS world.
2. Add an entity "Hello" with `Text { text: "Hi", font: "font.pixel" }` at (0, 0).
3. `F5`: the game window shows "Hi".
4. Set its position to (3, 1) and press `Ctrl+S`: "Hi" moves in the running game.
5. `Shift+F5`: the game closes.
6. Delete the game with the editor's Recycle Bin action.

## Acceptance criteria
- `F5` / Scene › Play saves a dirty, writable scene, completes the first-save manifest update and
  starts the game's dev launcher. Play does not start if either step fails.
- `Shift+F5` / Scene › Stop ends the game process tree, and the status shows that it stopped.
- In a dev build, saving the scene file while the game runs restarts the current scene, unless the
  scene handles the reload itself. Release builds are unchanged.
- A game newly generated from the blank template shows its `scene.main` when one exists, and the
  bobbing title when not.
- Existing demos and generated games are unchanged.
- The editor, `ember-core`, `new-game` and template-generated game tests pass, along with
  `verifyModuleDependencies` and `:ember-android:assembleRelease`.

## Tests
- `ember-core`: a `HotReload` test (extend the existing one): a reloaded `scene` asset restarts an
  unhandling scene, and does not restart one whose `onAssetReloaded` returns true. Map behaviour is
  unchanged.
- `tools/new-game`: the generated blank game compiles and its tests pass (existing generator test).
  A test generates the game, adds a `scene.main` to its manifest and checks that `MainScene` spawns
  its entities headless, if the generator test harness allows it. Otherwise this is covered by the
  manual smoke test and reported.
- `tools/editor`: a test for the play sequence decisions: dirty and writable means save first;
  read-only means no save; a save failure means no start; a manifest task in flight means wait. The
  test runs on a small extracted helper with a fake runner, without the UI.
- Manual: the worked example on desktop, plus Play on a built-in demo (read-only, no save), and exit
  while playing.

## Risks/open questions
- **Map groups in template games:** a generated game whose scene uses a map still has to return the
  map's group from `assetGroup()` in code. The F-046 error explains this. Loading the group
  automatically would need a group lookup in `Assets` or a pre-load read of the scene file, which is
  left for the asset-group slice.
- **No new demo:** this slice changes editor tooling, engine dev-only hot reload and the generator.
  None of these appear in a release game, so the worked example on a throwaway generated game
  replaces a feature demo. If you want a demo anyway (for example `demo-scene-reload`), say so before
  approval.
- **Play vs Run:** the games table's Run button stays (it runs any game). Play is tied to the open
  world and saves first.
- **Guide:** Play from Editor goes into the G-8 editor guide chapter with F-045/F-046 (drafted 2026-12-07 in `guide/08-editor.md`).

## Implementation notes (I-1342)
- `ember-core`: in `HotReload.step()`, a `map` or `scene` reload that the current scene does not
  handle restarts it. The log line names the type: "Restarting the current scene for the changed
  scene". `Scene.onAssetReloaded` javadoc updated. `HotReloadTest` gained
  `aChangedSceneFileRestartsTheSceneUnlessItHandlesIt`.
- `tools/new-game` blank template: `MainScene` loads `scene.main` with `SceneLoader` when the
  manifest contains it, and otherwise shows the bobbing title. It overrides `assetGroup()` (returning
  null), with a comment saying to return a map's group there. `NewGameTest` checks that the generated
  `MainScene` uses `SceneLoader` and `"scene.main"`.
- `tools/editor`: `PlayFlow` is the play sequence without UI. On Play it saves a dirty, writable
  scene, waits for the first-save manifest task, starts `:demos:<game>:desktop:run` and tracks the
  play task by its task version. Stop cancels only that task. The status line shows
  "Playing …", "Saved; updating the asset manifest …" or "Stopped (exit code N)". `EditorApplication`
  adds:
  - Scene › Play (`F5`) and Stop (`Shift+F5`);
  - a Play/Stop button and status line in the Scene panel;
  - "Play: …" in Problems;
  - updated Scene panel help text.

  `PlayFlowTest` has 6 cases.

### Deviations
- **No `GradleTaskRunner.taskName()`.** `PlayFlow` tells its own task apart by task version, so the
  runner was not changed.
- **No headless spawn test of a generated game.** `NewGameTest` checks the generated source. The
  load path was checked manually on a generated game, `play-smoke`:
  1. Create Game, add entity "Hello" with a `Text`, then `F5`. The scene was saved, the manifest
     task finished and the game showed "Hi from the editor".
  2. While it ran, the Y position was set to 3 and the scene saved. The log showed the reload and
     the scene restart, and on the next Play the text was higher.
  3. `Shift+F5` showed "Stopped (exit code 1)", and closing the game with Esc was noticed.
  4. File › Exit while playing left no game process.
  5. Play on `demo-scene-data` (read-only) ran without saving.
  6. The game was then moved to the Recycle Bin with the editor's own action.

## Amendment: Play runs a demo with its unsaved scene edits (Implemented, 2026-12-08)
Approved by the developer 2026-12-08 and implemented the same day (see *Implementation notes* at the end).
Developer report: after moving an entity and changing its Transform in `demo-lighting`, Play showed the old scene.
Under the F-045 amendment demos are never saved, and Play ran the demo as saved on disk. The developer chose to
have Play show the edits while the demo's files stay unchanged.

**Behaviour**
- Play (`F5`) on a built-in `demo-*` game whose scene has edits (the undo history is not at its loaded state):
  1. the editor copies the demo's `core/assets` folder to a temporary folder
     (`<system temp>/ember2d-editor-play/<game>/assets`; the previous copy is deleted first);
  2. writes the edited scene into that copy at the scene file's path, with the scene store's own writer;
  3. writes a Gradle init script beside it that, only for `:demos:<game>:desktop:run`, sets the game's
     `ember.assetsDir` system property to the copy (in `doFirst`, so it wins over the game's build script);
  4. runs `--init-script <script> :demos:<game>:desktop:run`, with the editor link as today (F-051).
- Without edits, Play on a demo runs it as saved (as now). Generated games are unchanged: Play saves first.
- The demo's own files, its build script and its launchers are not changed. **No runtime change:** dev runs
  already read assets from `ember.assetsDir`.
- Task Output and the log say *Play demo-lighting with your unsaved scene edits (a temporary copy; the demo's
  files are unchanged)*.
- The running game watches the copy, so hot reload does not see later edits in the editor; Play again (or
  Apply to scene through the link) shows them. The copy is deleted on the next Play and when the editor exits.
- If the scene is not in the demo's manifest (a demo without a scene file), Play runs the demo as saved and
  Problems says the edits could not be played.

**Non-goals**: unsaved edits in other demo tabs (maps, autotile tables, animations, materials) are not copied;
Android play; any change to generated games.

**API sketch (editor only)**
```java
// tools/editor, dev.ember2d.editor.play
public final class DemoPlayCopy {
    /** Copies assets, writes the scene and the init script; returns what to run. */
    public static Prepared prepare(Path tempRoot, ProjectInspector.GameProject game, Path sceneFile,
            EcsSceneDocument edited, EcsSceneDocumentStore store) throws IOException;
    public record Prepared(Path assetsDir, Path initScript) { }
    static String initScript(String gameName, Path assetsDir);      // the Gradle text
    public static void delete(Path tempRoot, String gameName);       // next Play, editor exit
}
// GradleTaskRunner
public void runDesktop(Inspection project, GameProject game, Map<String, String> environment, Path initScript);
```

**Tests**: `DemoPlayCopyTest` (the copy has every asset, the edited scene is written there and the demo's file is
unchanged, the init script names only that task and the copy's folder, a second prepare replaces the first,
delete); `GradleTaskRunnerTest` (arguments with `--init-script`); `PlayFlowTest` (a demo with edits takes the copy
path, without edits it does not). Checked in this session: a real Gradle run of `demo-lighting` with the init script
whose log shows assets read from the copy and the moved entity's position. Manual (not run): Play from the editor
UI and see the moved entity.

**Implementation notes (2026-12-08)**
- `DemoPlayCopy` (`dev.ember2d.editor.play`) as sketched, plus `defaultTempRoot()` and `inManifest(manifest,
  sceneFile)`. Game names are checked (no path separators, no `..`) before any folder is deleted; links in the
  assets folder are not copied.
- `GradleTaskRunner.runDesktop(project, game, environment, initScript)`; the older overloads pass no script.
- The decision lives in `EditorApplication.prepareDemoEdits()`, called by Play before `PlayFlow.play`;
  `PlayFlow` is unchanged, so `PlayFlowTest` gained no test (deviation from *Tests* above).
- Task Output says *Playing the demo with your unsaved scene edits from a temporary copy of its assets; the demo's
  own files are unchanged.* A failure appears in Problems as *Play: the scene edits could not be played ...*
  and the demo runs as saved. The hint beside Play reads *F5 runs the demo with your edits (not saved)* once the
  demo is edited.
- Checked in this session: a real `:demos:demo-lighting:desktop:run` with the init script and a copy whose
  ambient colour was changed to red. The game process had `-Dember.assetsDir=<temp>/ember2d-editor-play/
  demo-lighting/assets` and its screenshot showed the red ambient; the demo's scene file was unchanged.
  (The check changed the ambient colour rather than an entity's position: it is easier to see in a screenshot.)
