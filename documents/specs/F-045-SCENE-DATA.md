# F-045 — Runtime Scene Data and Editor Scene Files

- Status: Implemented (I-1340, 2026-12-07); amended 2026-12-08 (demos editable, never saved)
- Phase: 7
- Module / package: `ember-core` / `ember.data` and `ember.assets`; `tools/asset-tools`; `tools/editor`
- Depends on: ADR-027, F-008, F-010, F-028, F-041, F-042, F-044
- Tasks: I-1340 (first slice; prefab editing, scene manifest/sidecar and parallax stay in later I-134x tasks)

## Change request
- **Motivation:** The editor's ECS World (F-042) writes editor-only files that no game can load, and
  it writes them inside each game's folder, which edits built-in demos. Phase C's gate requires that
  the runtime load the same scene definition the editor saves.
- **Requirement change:** Promote the scene document to a versioned runtime asset (manifest type
  `scene`) spawned through the existing component registry and prefab library. The editor reads and
  writes that format in the game's assets, and opens built-in `demo-*` games read-only.
- **Affected specifications:** F-010 (its Draft "scene data files" item is delivered for entity
  composition; the map/music/camera sidecar stays Draft), F-008 (new manifest type), F-028 (new
  manifest rule), F-042 (file location and format), F-044 (read-only state).
- **Impacted data and APIs:** New public `ember.data.SceneSpawner` and `SceneDataException`; new
  manifest type `scene`. The editor's `schemaVersion` documents are replaced by the runtime format.
  No such files exist in the repository (the test leftovers were removed), so no migration is
  needed.
- **Risks:** The editor cannot validate component names and fields against a game's classes;
  invalid data is reported when the game loads the scene. See Risks.
- **Tests:** Headless runtime tests in `ember-core`, asset-tool rule tests, editor store tests, a new
  feature demo checked on desktop and the Android emulator.
- **Rollout:** Additive. Existing scenes built in code or from Tiled are unchanged.

## Goal
A scene authored in the standalone editor runs in the game: entities, names, tags, positions,
prefab references and component values load through the same registry and prefab path that Tiled
placement already uses.

## Scope
1. **Scene data format** (`*.scene.json`, versioned like every Ember2D JSON file):
   entities with a stable `id`, optional `name`, `tags`, optional `prefab`, optional `position`
   and `components` (component name → field values).
2. **Runtime spawning** (`ember.data.SceneSpawner`): validate the whole document, then spawn every
   entity into a `World`, in file order. All problems are reported together and nothing is spawned
   when any exist.
3. **Manifest type `scene`** (`ember.assets`): loaded as JSON, like `prefab`, so scenes belong to an
   asset group.
4. **Asset tools rule** (F-028): `scenes/**.scene.json` → type `scene`, ID `scene.<path under
   scenes/ without .scene.json, / → .>` (`scenes/main.scene.json` → `scene.main`).
5. **Editor:**
   - Scene file location: `demos/<game>/core/assets/scenes/main.scene.json` (one scene per game, as
     in F-042).
   - Reads and writes the runtime format; preserves unknown component fields as JSON (F-042).
   - Inspector gains **Prefab** (manifest prefab ID) and **Position** (x, y) for the selected entity.
   - Built-in `demo-*` games open **read-only**: entities and components are visible, every editing
     action and Save are disabled, and the Scene panel says why. Generated games are editable.
     **Amended 2026-12-08:** see "Amendment: demos are editable, never saved" below.
   - After a save that creates the scene file, the editor runs `assetManifest -Pgame=<game>` through
     the existing task runner so the manifest lists `scene.main`; its output goes to Task Output.
6. **Feature demo** (per the demo policy): a new small game `demo-scene-data` created with
   `newGame`, whose scene is authored in the editor and loaded with `SceneSpawner`. It shows a
   prefab-based entity with overrides, an inline entity, names and tags.

## Non-goals
- The scene sidecar (map, music, camera bounds, asset group, enabled systems), parallax editing,
  render layers and UI layout: later I-134x tasks. Parallax stays in Tiled (F-009).
- Prefab authoring in the editor, typed component fields, and validating components inside the
  editor.
- Entity references between scene entities (`EntityRef` fields), carrying entities between scenes,
  hot reload of scene files, multiple scenes per game in the editor, and scene data migrations
  (version 1 only; the migration API is added with version 2, as prefabs did).
- Running or previewing the scene inside the editor (I-1340 later slice / Phase C preview).
- Parent/child relationships (F-003 has none).

## User-facing behaviour
- **Game code:** `new SceneSpawner(context.prefabs(), context.assets()).spawn(world(), "scene.main")`
  in `Scene.enter`, with `scene.main` in the scene's asset group.
- **Entity rules at spawn:**
  - With `prefab`: spawned like `PrefabLibrary.spawn` at `position`. Each component in
    `components` overrides those fields of the prefab's component; a component the prefab lacks is
    added with the given values.
  - Without `prefab`: a new entity with a `Transform` at `position` and the listed components.
  - `position` defaults to (0, 0). A `Transform` entry in `components` is rejected (use `position`).
  - `name` sets `world.setName`; each tag calls `world.tag`.
  - `EntitySpawned(entity, prefab)` is published for prefab-based entities after all entities exist,
    as `MapSpawner` does. Inline entities publish no event.
- **Editor:** opening a built-in demo's ECS World shows "Built-in demos are read-only"; Save, Add,
  Remove, Inspector fields and `Ctrl+S`/`Delete` do nothing. For generated games, saving writes the
  scene file and, the first time, updates the manifest; the Problems panel shows any failure.

## API sketch
```java
package dev.ember2d.data;

/** Spawns the entities of a scene data file (manifest type "scene"). */
@PublicApi public final class SceneSpawner {
    public SceneSpawner(PrefabLibrary prefabs, Assets assets);
    /** Validates the whole file, then spawns every entity in file order; returns them in that order. */
    public IntArray spawn(World world, String sceneId);
}

/** Problems found in a scene data file; nothing was spawned. */
@PublicApi public final class SceneDataException extends RuntimeException {
    public List<String> problems();
}
```
Package-private additions in `PrefabLibrary`, used by `SceneSpawner` (as `MapSpawner` uses
`create`/`finish`): validating a component payload against the registry, adding a component from a
payload, and applying a payload to an existing component.

Editor (tool-internal):
```java
record EntityDocument(String id, String name, List<String> tags, String prefab,
                      float x, float y, Map<String, String> components) {}
static Path EcsSceneDocumentStore.fileFor(GameProject game);   // core/assets/scenes/main.scene.json
boolean ProjectInspector.GameProject.builtInDemo();            // name starts with "demo-"
void GradleTaskRunner.updateManifest(Inspection project, GameProject game);
```

## Data model
```json
{
  "version": 1,
  "entities": [
    {
      "id": "b1c2-...",
      "name": "Player",
      "tags": ["player"],
      "prefab": "hero",
      "position": [2, 3],
      "components": { "Health": { "max": 5 } }
    },
    {
      "id": "c9d0-...",
      "name": "Sign",
      "position": { "x": 6, "y": 1 },
      "components": { "Sprite": { "regionId": "tex.sign" } }
    }
  ]
}
```
- Top level: `version` (required, must be 1) and `entities` (required array). Other keys are errors.
- Entity: `id` (required, non-blank, unique), `name`, `tags` (array of strings), `prefab` (manifest
  ID of a `prefab` asset), `position` (`[x, y]` or `{x, y}`), `components` (object of objects).
  Other keys are errors.
- Component and field names, value types and error wording follow the prefab rules in F-010
  (I-112 table); values use the same JSON forms.
- `id` is for tools (stable selection in the editor) and error messages; the runtime does not keep it.

## Dependencies
- `ember.data` already depends on `assets` and `ecs`; no new package edges. No new libraries.
- `tools/asset-tools` and `tools/editor` change only their own code. The editor keeps no dependency
  on `ember-core` game classes (ARCHITECTURE rules and `verifyModuleDependencies` unchanged).

## Lifecycle/resource ownership
- Scene files are assets owned by `Assets` and loaded with their group; `SceneSpawner` holds no state
  beyond its two collaborators and parses the file on each `spawn` (scenes spawn once per enter).
- The loaded `JsonValue` is never modified (copied before use, as prefabs do).
- Spawned entities belong to the given `World`; `SceneSpawner` does not track them.

## Error handling
- `SceneDataException` lists every problem, each naming the file, the entity (`name` or `id`), and
  the component and field: missing or unsupported `version`, unknown top-level or entity keys,
  missing/duplicate `id`, unknown prefab, unknown component, unknown or unsettable field, wrong value
  type, `Transform` in `components`, malformed `position` or `tags`.
- `PrefabException` from a broken prefab is collected into the same problem list.
- Unknown scene ID: `IllegalArgumentException` (as `PrefabLibrary.spawn`).
- Editor: load errors keep the file untouched (F-042); a failed `assetManifest` run is reported in
  Problems and Task Output and does not undo the saved file.

## Performance considerations
- Validation and spawning are linear in entities × fields and reuse the registry's cached setters.
  Intended for authoring-sized scenes (hundreds of entities); no per-frame cost.
- Android: no reflection outside `ember.data`; registered components are already covered by the
  generated R8 keep rules (I-112).

## Worked example
1. In the editor, create `demo-scene-data` with the New Game form, open its ECS World, add `Player`
   (prefab `hero`, position 2, 3, `Health.max` = 5) and `Sign` (inline `Sprite`). Save: the file
   `core/assets/scenes/main.scene.json` is written and `assetManifest` adds `scene.main`.
2. In the demo's scene:
   ```java
   protected String assetGroup() { return "main"; }
   protected void enter(EngineContext context) {
       IntArray spawned = new SceneSpawner(context.prefabs(), context.assets()).spawn(world(), "scene.main");
   }
   ```
3. Running the demo shows both entities; `world().findByName("Player")` has `Health.max == 5`.
4. Opening `demo-platformer`'s ECS World in the editor shows it read-only.

## Acceptance criteria
- A scene saved by the editor loads in the game with the same entities, names, tags, positions,
  prefab references and component values; the demo shows this on desktop and the Android emulator,
  including a minified release build.
- Invalid scene files fail with one `SceneDataException` listing every problem; no entity is spawned.
- `assetManifest` assigns type `scene` and ID `scene.<name>` and leaves existing demo manifests
  byte-identical.
- The editor never writes into a built-in `demo-*` game; generated games save to
  `core/assets/scenes/main.scene.json`.
- Existing code- and Tiled-built scenes, prefabs and `MapSpawner` behave as before.

## Tests
- `ember-core` (headless): `SceneSpawnerTest` — inline entity, prefab entity with overrides and added
  component, position forms and default, names and tags, file order, `EntitySpawned` only for prefab
  entities, every error case above reported together with nothing spawned, unknown scene ID, the
  asset JSON left unmodified. Existing `PrefabLibrary`/`MapSpawner` tests must still pass.
- `tools/asset-tools`: rule test for `scenes/**.scene.json` → `scene`/`scene.<name>`; existing
  "demo manifests unchanged" test still passes.
- `tools/editor`: store round-trip in the runtime format (prefab, position, tags, components), old
  `schemaVersion` documents rejected with a clear message, path is under `core/assets/scenes`,
  read-only flag for `demo-*`, `assetManifest` argument construction.
- Checks: `:ember-core:test`, `:tools:asset-tools:test`, `:tools:editor:test`,
  `verifyModuleDependencies`, `:ember-android:assembleRelease`, the new demo's
  `verifyReleaseClasspath`; manual desktop smoke and Android emulator run of `demo-scene-data`.

## Risks/open questions
- **No editor-side component validation:** typos in component or field names are found only when
  the game loads the scene. Mitigation: errors name file, entity, component and field; typed
  fields from registry metadata are a later task.
- **Editor reading of built-in demos:** built-in demos have no scene files today, so read-only mode
  mostly shows an empty world until a demo adopts scene data (not planned; demos stay unchanged).
- **`assetManifest` side effects:** it appends any other new asset files it finds in the game, which
  is its documented behaviour (F-028); the editor reports its output.
- **Guide:** the editor/scene-data workflow goes into the G-8 editor guide chapter (drafted 2026-12-07 in `guide/08-editor.md`).

## Implementation notes (I-1340)
- `ember-core`: `SceneSpawner` and `SceneDataException` in `ember.data`; manifest type `scene`
  (`AssetManifest.Type.SCENE`, loaded and hot-reloaded as JSON like `prefab`). `PrefabLibrary` gained
  package-private helpers to validate a component payload, create a component from it and apply it
  to an existing component; component validation and wording are shared with prefabs.
- `tools/asset-tools`: rule `scenes/**.scene.json` → `scene` / `scene.<path, / → .>`, checked before
  the `prefabs/` rule. Existing demo manifests are unchanged (the existing test passes).
- `tools/editor`: `EcsSceneDocumentStore` reads and writes the runtime format at
  `core/assets/scenes/main.scene.json` (`position` written as `[x, y]`, whole numbers without a
  fraction; `prefab` omitted when empty); files with `schemaVersion` are rejected with a message
  naming the old format. The editor also refuses `Transform` as a component (use Position), matching
  the runtime rule. Built-in `demo-*` games are read-only: World buttons, Inspector, Save, Ctrl+S,
  Delete and Delete Saved Scene are disabled and the Scene panel and status bar say why. The first
  save that creates the file starts `:tools:asset-tools:assetManifest -Pgame=<game>`; a failure to
  start or a non-zero exit is listed in Problems as "Asset manifest: …".
- `demo-scene-data` (created with `newGame`, blank template): `marker` prefab (`Text` + the demo's
  `Bob` component), `scenes/main.scene.json` with two prefab entities (Player overrides `Text` and
  `Bob.amplitude`; Coin overrides `Text.text`) and one inline entity (Sign), names and tags. The
  screen lists what was spawned; `BobSystem` animates the prefab entities. `SceneDataSmokeTest`
  spawns the real file headless.

### Deviations
- **Demo scene authored by hand, not in the editor.** The worked example says to author
  `demo-scene-data`'s scene in the editor, but the demo's name starts with `demo-`, so the editor
  opens it read-only by this spec's own rule. The file was written in the runtime format by hand.
  The editor's authoring path was smoke-tested instead on a throwaway generated game (`scene-smoke`:
  add entity, set prefab and position, save → file written, `scene.main` added to its manifest;
  the project was then moved to the Recycle Bin with the editor's own action).
- Demo positions are centred on the camera (the camera starts at (0, 0)): (-6, -2.5), (0, -2.5),
  (6, -2.5).

### Verification (2026-12-07)
- `:ember-core:test`, `:tools:asset-tools:test`, `:tools:editor:test`,
  `:demos:demo-scene-data:core:test`, `verifyModuleDependencies`,
  `:demos:demo-scene-data:desktop:verifyReleaseClasspath`, `:ember-android:assembleRelease`,
  `:demos:demo-scene-data:android:assembleRelease` and the full `test` task: all passed.
- Desktop: `demo-scene-data` shows the three entities with the prefab, override and inline values;
  the prefab entities bob. Editor: `demo-scene-data` opens read-only with Prefab/Position shown;
  Delete and Ctrl+S do nothing and Save Scene is disabled.
- Android: the minified release build (`installRelease`, debug-signed) on the `ember-api24`
  emulator (API 24) shows the same screen with no exceptions in logcat.

## Amendment: demos are editable, never saved (2026-12-08)
Developer request, after trying the sample game `demo-editor-features`: built-in `demo-*` games should let
people try things, and only refuse to save. This replaces the read-only rule above for the scene, Scene
Settings and Scene View, and the same rule now covers maps (F-056), autotile tables (F-057) and animation
files (F-058).
- **Editing works:** entities, components, Scene Settings, Scene View dragging, undo and redo, the map
  canvas and its tools, autotile masks and the test pad, clip and state machine fields, the simulator, and
  Apply to scene (F-051).
- **Saving is refused:** Save, `Ctrl+S`, File › Save, Delete Saved Scene, and actions that create files
  (New Map, New Tileset, New Autotile Table, New Animation, Make Clips) are off. A banner says *Built-in demo:
  try anything here; changes are never saved.* Tab titles show *(demo)*, or *(demo, not saved)* once edited.
- **No prompts:** demo edits never count as unsaved changes, so closing a tab, switching games and exiting do
  not ask. Play (F5) runs the demo as saved on disk; with scene edits it runs them from a temporary copy
  (F-047 amendment, 2026-12-08).
- **Still read-only:** a map that fails the round-trip gate (F-056) and a file that cannot be parsed.
- **Tests:** `MapEditorSessionTest.demoMapsCanBeEditedButNeverSaved`, `AutotileDemoTest`,
  `AnimationFilesTest.aDemoAnimationIsEditableButNeverSaved`, `TabStateTest`.
