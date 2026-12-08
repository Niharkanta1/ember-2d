# F-053 — Editor Prefab Editor

- Status: Implemented (approved 2026-12-08 with options 1 and A; I-1351 done 2026-12-08)
- Phase: 7 (editor Phase D)
- Module / package: `tools/editor` (new package `dev.ember2d.editor.prefab`). The root `build.gradle` is
  unchanged (see the implementation notes)
- Depends on: ADR-027, F-010 (prefabs, `PrefabLibrary`, version and migrations), F-009 (Tiled custom
  types, `TiledTypes`), F-045 (scene files and the demo rule as amended 2026-12-08), F-048 (undo), F-049
  (component schema, typed fields), F-050 (sprite preview)
- Tasks: I-1351 (first Phase D slice)

## Change request
- **Motivation:** The Phase D plan asks for "a schema-driven prefab editor using the component
  registry and its field metadata", with "create, duplicate, rename, edit defaults, validate,
  preview and save", plus "prefab version and migration diagnostics". Prefabs are edited by hand
  in `core/assets/prefabs/*.json` today.
- **Requirement change:**
  1. A **Prefabs** panel lists the open game's prefabs (`prefabs/**.json`), with a filter.
  2. **Create, duplicate, rename and delete** prefabs. Delete moves the file to the Recycle Bin
     after a confirmation.
  3. A **Prefab Inspector** edits a prefab's components with the typed widgets of F-049. Unknown
     fields are shown as errors, never dropped.
  4. **Save** validates first and writes atomically. It then runs `assetManifest` (only when files
     were added, renamed or removed), `tiledTypes` and `componentSchema`, so the manifest, the Tiled
     project and the editor's schema stay current.
  5. **Version diagnostics:** each prefab shows its `version`. Files with a lower version than the
     highest one in the game are flagged (decision 1).
- **Affected specifications:**
  - F-010: no runtime change; the editor writes the same format.
  - F-044: new panel and View menu item.
  - F-048: a second history, per open prefab.
  - F-009: generated games get a `tiledTypes` task from the root build (decision 2).
- **Impacted data and APIs:** editor-only classes, plus one root Gradle task registration. The prefab
  format (`version`, `components`) is unchanged.
- **Risks:**
  - Renaming a prefab breaks references to it in Tiled maps (object types) and scene files. The
    editor finds and reports them. It rewrites scene files on confirmation, never maps.
- **Tests:** see "Tests".
- **Rollout:** editor only. Built-in `demo-*` games follow the F-045 amendment: their prefabs can be
  edited and tried, never saved, and create, duplicate, rename and delete are off.

## Goal
Make and change prefabs with typed fields and immediate validation. The result loads in the game
and in Tiled exactly as hand-written prefabs do.

## Scope
- **`PrefabDocument`** (immutable):
  - id (the manifest ID: the path under `prefabs/` without `.json`, for example `enemy/pig`), version,
    and an ordered map of component name to payload JSON;
  - add, update and remove a component, with the same rules as an entity in `EcsSceneDocument`.
- **`PrefabStore`** (files):
  - Lists `prefabs/**.json` under the game's assets, sorted by id.
  - Reads with the runtime's rules (`PrefabLibrary`): the root holds only `version` and `components`;
    `version` is required and is a whole number of at least 1; `components` is an object of objects.
    A file that breaks a rule opens read-only with the reason, and is never overwritten.
  - Writes atomically (temporary file in the same folder, then a move), keys in the runtime's order:
    `version`, then `components`. The file's line ending is kept. A new file uses LF.
  - Create, duplicate, rename (with sub-folders, `enemy/pig` → `enemies/pig`) and delete. Each one refuses
    a target that exists. Delete uses the editor's existing Recycle Bin helper.
  - Ids: lower-case letters, digits, `_`, `-` and `/` between parts. No empty part, no `..`.
- **Prefabs panel** (View › Prefabs, docked with the World panel):
  - A tree by sub-folder, with a filter.
  - Badges: *unsaved*, *error* (it does not validate, or cannot be read) and *old version*.
  - Buttons: New Prefab… (asks for an id), Duplicate…, Rename…, Delete…. All four are off for
    built-in demos.
- **Prefab Inspector** (in the Inspector window while a prefab is selected in the Prefabs panel):
  - The F-049 rows and widgets. Defaults are the registry defaults, because prefabs have no parent.
  - Add Component from the schema's names, Remove Component, and the Raw JSON view per component.
  - A per-prefab undo history with the same rules as the scene's (`SceneHistory`: 100 steps, merged
    typing, a saved marker). The undo shortcuts act on the focused panel: prefab or scene.
  - A small preview of the prefab's sprite (F-050's sprite lookup) when it has a `Sprite`.
- **Save** (button and `Ctrl+S` while a prefab is focused):
  1. Validate against the component schema: unknown component, unknown field, wrong JSON type for the
     kind, enum value not in the list. Errors block the save, and each names the file and the field.
  2. Write the file.
  3. Run `assetManifest -Pgame=<game>` when a prefab was created, duplicated, renamed or deleted.
  4. Run `tiledTypes`, so Tiled offers the new or changed prefab class.
  5. Run `componentSchema` and reload it (F-049), because it holds prefab payloads that scene entities
     inherit.
  Steps 3 to 5 run in Task Output one after the other. A failure there leaves the prefab saved and is
  shown in Task Output and Problems.
- **Rename and Delete search for uses:**
  - Scene files: entities whose `"prefab"` is the id.
  - TMX/TMJ maps under `assets/`: objects whose `type` (or `class`) is the id.
  - **Rename:** the confirmation dialog lists every use. Confirming renames the file and rewrites
    the matching `"prefab"` values in scene files (the open scene through `applyEdit`, as one undo
    step left unsaved; other scene files saved directly). Map objects are listed in Problems with
    the file and object id, to fix in Tiled.
  - **Delete:** the dialog lists every use. Confirming moves the file to the Recycle Bin. Uses stay
    and show up in Problems.
- **Unsaved prefabs** are covered by the F-044 exit guard and the game-switch prompt, as the scene is.
  Demo prefabs never count as unsaved.

## Non-goals
- No writing of migrations. Migrations are Java code (`PrefabLibrary.addMigration`). The editor
  only reports which files are old.
- No rewriting of Tiled maps.
- No prefab inheritance or nesting. The runtime format has none.
- No changes to `TiledTypes` output.
- No editing of prefabs in a running game (F-051 stays read-only).

## User-facing behaviour
- **New Prefab `enemies/slime`:** creates `prefabs/enemies/slime.json` with
  `{"version": <highest version in the game, or 1>, "components": {}}` and selects it. Add `Sprite`
  and set `region`, add `Collider`, then Save. Task Output runs `assetManifest`, `tiledTypes` and
  `componentSchema`. The prefab can now be placed in Tiled and named in the Inspector's Prefab field.
- **Rename `slime` to `blob`:** the dialog says *Used by: scenes/main.scene.json (2 entities),
  maps/level1.tmx (objects 14, 22)*. Confirming renames the file and updates the scene file.
  Problems lists the two map objects to fix in Tiled.
- **A prefab with `"Health": {"maxx": 3}`** shows *prefabs/slime.json: Health.maxx: unknown field* on
  the field. Save is off until it is fixed or removed.
- **A built-in demo:** its prefabs can be edited and tried. The panel says *Built-in demo: changes
  are never saved*, Save is off, and the four file buttons are off.

## API sketch
```java
// tools/editor, package dev.ember2d.editor.prefab (package-private unless the app needs it)
public record PrefabDocument(String id, int version, Map<String, String> components) {   // ordered; payload JSON
    PrefabDocument addComponent(String type, String payloadJson);      // fails if present
    PrefabDocument updateComponent(String type, String payloadJson);
    PrefabDocument removeComponent(String type);
    String toJson(String newline);                                      // version, then components
}
public final class PrefabStore {
    public PrefabStore(Path assetsDir, RecycleBin recycleBin);
    public List<String> ids() throws IOException;                       // sorted
    public PrefabDocument load(String id) throws IOException;           // runtime rules; IOException names file and reason
    public void save(PrefabDocument document) throws IOException;       // atomic; keeps the line ending
    public PrefabDocument create(String id, int version) throws IOException;   // fails if it exists
    public PrefabDocument duplicate(String from, String to) throws IOException;
    public void rename(String from, String to) throws IOException;      // fails if `to` exists
    public void delete(String id) throws IOException;                   // Recycle Bin
    static String idProblem(String id);                                 // null when valid
}
public record PrefabUse(Path file, String where) { }                    // "entity a1", "object 14"
public final class PrefabReferences {
    public static List<PrefabUse> find(Path assetsDir, String prefabId) throws IOException;
    public static int renameInScenes(Path assetsDir, String from, String to) throws IOException;   // files changed
}
public final class PrefabValidator {
    public static List<String> validate(PrefabDocument document, ComponentSchemaDocument schema);
    // each "prefabs/<id>.json: <Component>.<field>: <reason>"
    public static List<String> oldVersions(Map<String, Integer> versionsById);   // decision 1
}
public final class PrefabPanel {                                        // list, dialogs, inspector rows, preview
    public PrefabPanel(PrefabStore store, String saveBlockedReason);
    public void drawList(Host host);
    public void drawInspector(Host host);
    public boolean dirty();
    public String save();                                               // null, or why not
}
```
```groovy
// root build.gradle (decision 2): games without their own tiledTypes task get one that writes
// assets/maps/<game>.tiled-project, like the componentSchema task, with no game build file change.
```

## Data model
Unchanged runtime format:
```json
{ "version": 1, "components": { "Health": { "max": 3 }, "Sprite": { "regionId": "tex.slime" } } }
```
- Round trip: values are preserved. Key order inside payloads is kept where the JSON reader keeps
  it; formatting may change. This is the same rule as F-048.
- An unchanged prefab is never rewritten.
- Scene files changed by Rename keep their own format rules (F-045 store).

## Dependencies
None new. The editor already depends on `ember-desktop` (for `ComponentSchemaDocument`, the preview and
the JSON reader).

## Lifecycle/resource ownership
- Open prefab documents and their histories live while the game is open. Switching or closing the
  game uses the F-044 exit guard for unsaved prefabs as well as the scene.
- The preview uses the F-050 texture cache, and is disposed with the game.
- The prefab list is read on game open, after file actions, and on the Prefabs panel's Refresh.

## Error handling
| Case | Result |
| --- | --- |
| Invalid JSON, an unknown root key, a missing or bad `version` | The prefab opens read-only with the reason; its file is never overwritten |
| Schema mismatch (unknown component or field, wrong type, bad enum) | The field shows the error; Save is off until fixed |
| No component schema yet | Fields show as Raw JSON only; Save still validates the JSON shape and runs `componentSchema` afterwards |
| Invalid or taken id in New, Duplicate or Rename | The dialog says why; nothing is written |
| A failed write | The old file is intact; the error shows in the panel |
| A failed `assetManifest`, `tiledTypes` or `componentSchema` | Shown in Task Output and Problems; the prefab stays saved |
| The file changed on disk while open and unsaved | Save asks: overwrite, or reload and lose the edits |
| Built-in demo | Editable, never saved; file actions off |

## Performance considerations
- The prefab list reads only file names; a prefab is parsed when selected (badges come from a quick
  parse on list refresh, a few KB per file).
- The reference search reads the scene files and maps only on Rename or Delete.
- Validation runs on each edit of the open prefab only.

## Worked example
1. Open a generated game. In Prefabs, New Prefab `coin`.
2. Add `Sprite` and `Collider`, set their fields, and Save. `assetManifest`, `tiledTypes` and
   `componentSchema` run in Task Output.
3. In the scene, add an entity with Prefab `coin`. The Scene View shows the coin.
4. Open the map in Tiled. `coin` is an object class. Place one and save the map.
5. Press F5. Both coins appear in the game.

## Acceptance criteria
- Create, duplicate, rename and delete work on generated games and are off on built-in demos.
- Saved prefabs load in the runtime (`PrefabLibrary`) and appear in Tiled after `tiledTypes`.
- Invalid values block saving and name the file and field. Unknown fields are never dropped.
- Rename and delete list every use in scenes and maps; rename updates scene files on confirmation.
- Undo/redo works per prefab.
- The editor tests, `verifyModuleDependencies` and `:ember-android:assembleRelease` pass.

## Tests
- `PrefabDocumentTest`: component operations; values survive; `toJson` key order.
- `PrefabStoreTest`:
  - load and save round trip value by value, and an unchanged file is not rewritten;
  - each runtime rule (unknown root key, missing version, bad components) rejected with the file untouched;
  - atomic save and the kept line ending;
  - create, duplicate and rename refused when the target exists; id rules;
  - delete goes through the Recycle Bin helper (a fake in the test).
- `PrefabValidatorTest`: each error kind, with file and field in the message; old-version flags.
- `PrefabReferencesTest`: finds scene entities and TMX/TMJ objects by `type` and by `class`;
  `renameInScenes` changes only matching `"prefab"` values.
- `PrefabRuntimeTest`: a prefab written by the editor loads through `PrefabLibrary` with the same values.
- A root build check: a generated game (made in a temp folder by `newGame` in a test, or the existing
  generated-game fixture) has a `tiledTypes` task.
- **Manual (listed in the report, not run):** the worked example including Tiled; the panel's look.

## Risks/open questions
1. **Knowing the game's current prefab version.** The version is set in game code
   (`PrefabLibrary.setVersion`), so tools cannot read it.
   - Option 1 (**recommended**, no runtime change): flag files whose version is lower than the highest
     version found among the game's prefabs, and create new prefabs at that highest version.
   - Option 2: an optional `prefabVersion()` on `ComponentSetup` (runtime API change).
2. **Generated games have no `tiledTypes` task.** Only the demos define one, so step 4 of Save has
   nothing to run for the games this editor saves.
   - Option A (**recommended**): the root `build.gradle` registers `tiledTypes` for every game core
     module that has none, the way it already adds `componentSchema`. It writes
     `assets/maps/<game>.tiled-project`. No game build file changes and no demo is touched.
   - Option B: skip step 4 when the task is missing, with a note in Task Output.
3. **Rewriting Tiled maps on rename** is left out on purpose. The map writer (F-056) could do it
   later as its own change.

## Implementation notes (2026-12-08)
- **Decision 1:** option 1 as approved. The highest `version` among the game's prefab files is current. Lower
  files are flagged in the list (`[old vN]`), in the Inspector and in Problems, and New Prefab uses the highest
  version.
- **Decision 2: no root task was needed.** Games made by `newGame` already register `tiledTypes` (blank template,
  I-590), so option A would have added nothing. The root `build.gradle` is unchanged. The editor runs the game's
  `tiledTypes` when its `core/build.gradle` registers one; built-in demos without it never save prefabs. The
  planned root build test became a `GradleTaskRunnerTest` case that checks the blank template.
- **One Gradle run:** after a save or a file action, `assetManifest` (file actions only), `tiledTypes` and
  `componentSchema` run as one command line, in that order. While another task or the game (Play) runs, the run
  waits and the panel says so. When it succeeds the component schema is read again.
- **Preview:** a **Preview** button under the prefab Inspector opens a **Prefab Preview** tab (also View ›
  Prefab Preview). It is a second F-050 Scene View renderer showing the prefab as one entity at the origin, not a
  picture inside the Inspector, so it has the Scene View's pan, zoom and asset problems.
- **Read-only files:** a file that breaks the runtime's rules cannot be selected for editing. The Inspector shows
  the reason and the list marks it `[error]`.
- **Rename and Delete** are off while the prefab has unsaved changes (save or revert first). **Duplicate** copies
  the file byte for byte. Rename removes folders it leaves empty.
- **Undo focus:** `Ctrl+S`, `Ctrl+Z` and `Ctrl+Y` go to the selected prefab while the Prefabs tab, the Prefab
  Preview or the Inspector showing a prefab has focus. Selecting an entity returns the Inspector to the scene.
- **Opening another game** while prefabs are unsaved is refused with a message, as for an unsaved scene. The exit
  prompt lists and saves unsaved prefabs (overwriting files changed on disk, as the other tabs' exit saves do).
- **Recycle Bin:** `GeneratedGameProjectManager.RecycleBin` is now public with `RecycleBin.desktop()`, so the
  prefab store reuses it.
