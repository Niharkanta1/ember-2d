# F-053 — Editor Prefab Editor

- Status: Draft (awaiting approval; I-1351)
- Phase: 7 (editor Phase D)
- Module / package: `tools/editor`
- Depends on: ADR-027, F-010 (prefabs, `PrefabLibrary`, version and migrations), F-009 (Tiled custom
  types), F-048 (undo), F-049 (component schema, typed fields), F-050 (optional preview)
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
  4. **Save** validates first, writes atomically, then runs the existing `assetManifest` and
     `tiledTypes` tasks, so the manifest and the Tiled project stay current.
  5. **Version diagnostics:** each prefab shows its `version`. Files older than the game's current
     prefab version are flagged; see Risks for how the editor knows that version.
- **Affected specifications:**
  - F-010: no runtime change; the editor writes the same format.
  - F-044: new panel.
  - F-048: a second, per-prefab history.
- **Impacted data and APIs:** editor-only classes. The existing prefab format (`version`,
  `components`) is unchanged.
- **Risks:**
  - Renaming a prefab breaks references to it in Tiled maps (object classes) and scene files. The
    editor finds and reports them, but does not rewrite maps in this task.
- **Tests:** `PrefabDocumentTest`, `PrefabStoreTest`, `PrefabRenameTest` (reference search), and a
  manual round trip through Tiled and the runtime.
- **Rollout:** editor only. Built-in demos are read-only, as for scenes (F-045).

## Goal
Make and change prefabs with typed fields and immediate validation. The result loads in the game
and in Tiled exactly as hand-written prefabs do.

## Scope
- **`PrefabDocument`:**
  - An immutable record: id, version and an ordered map of component name to payload JSON.
  - It has the same operations as an entity in `EcsSceneDocument`: add, update and remove a
    component.
- **`PrefabStore`:**
  - Reads `prefabs/**.json` under the game's assets.
  - `version` defaults to 1, as in the runtime.
  - It rejects unknown top-level keys, the same rule the runtime uses.
  - Writes are atomic (temp file + move), in the runtime's key order: `version`, then
    `components`.
- **Prefabs panel:**
  - **List:** a tree by sub-folder, with a filter.
  - **Badges:** "unsaved", "error", "old version".
  - **Actions:** New Prefab (asks for an id; the id must be a valid file path and unique),
    Duplicate, Rename, Delete.
- **Prefab Inspector:**
  - It reuses the F-049 rows and widgets. Defaults are the registry defaults, because prefabs have
    no parent.
  - It also has the Raw JSON view, and Add Component from the schema's names.
  - It has its own `SceneHistory`-style history per open prefab. The undo shortcuts act on the
    focused panel, prefab or scene.
- **Save:**
  1. Validate against the schema: unknown component, unknown field, wrong JSON type for the kind,
     and enum value not in the list. Errors block the save, and each names the file and the field.
  2. Write the file.
  3. Run `assetManifest -Pgame=` when a prefab was created, renamed or deleted.
  4. Run `tiledTypes` so Tiled sees the new or changed prefab class.
  5. Refresh the component schema (F-049), because it holds prefab payloads.
- **Rename:**
  - Rename moves the file, then searches for the old id. It searches the game's scene files
    (`"prefab": "<id>"`) and the TMX/TMJ maps (object `class`/`type` equal to the id).
  - **Scenes:** matches in the open scene are updated through `applyEdit`, and the user saves them
    as usual. Matches in other scene files are listed in a confirmation dialog, which offers to
    update those files as well.
  - **Maps:** matches are listed as problems with the file and object id, and are not rewritten.
    See Risks.
- **Delete:** the same search. If the prefab is used, the confirmation dialog lists every user.
- **Preview:** a small F-050 view of the prefab's sprite, when it has one.

## Non-goals
- No writing of migrations. Migrations are Java code (`PrefabLibrary.addMigration`). The editor
  only reports which files are old.
- No rewriting of Tiled maps.
- No prefab inheritance or nesting. The runtime format has none.
- No changes to `TiledTypes` output.

## User-facing behaviour
- **New Prefab `enemies/slime`:** creates `prefabs/enemies/slime.json` with
  `{"version": 1, "components": {}}`. The prefab is selected. Add `Sprite` and set `region`, add
  `Collider`, then Save. Task Output runs `assetManifest` and then `tiledTypes`. The prefab can now
  be placed in Tiled and in the World panel's Prefab field.
- **Rename `slime` to `blob`:** "Used by: scenes/main.scene.json (2 entities), maps/level1.tmx
  (object 14, 22)". Confirming updates the scene file. Problems lists the map objects to fix in
  Tiled.
- **A prefab with `"Health": {"maxx": 3}`** shows the field error, and Save is disabled until it is
  fixed or removed.

## API sketch
```java
// tools/editor (package-private)
record PrefabDocument(String id, int version, LinkedHashMap<String, String> components) {
    PrefabDocument addComponent(String type, String payloadJson);
    PrefabDocument updateComponent(String type, String payloadJson);
    PrefabDocument removeComponent(String type);
}
final class PrefabStore {
    PrefabStore(Path assetsDir);
    List<String> ids() throws IOException;
    PrefabDocument load(String id) throws IOException;          // rejects unknown keys
    void save(PrefabDocument document) throws IOException;       // atomic
    void create(String id) throws IOException;                   // fails if it exists
    void rename(String from, String to) throws IOException;      // fails if `to` exists
    void moveToRecycleBin(String id) throws IOException;
}
record PrefabUse(Path file, String where) { }                    // "entity a1" / "object 14"
final class PrefabReferences {
    static List<PrefabUse> find(Path assetsDir, String prefabId) throws IOException;
}
final class PrefabValidator {
    static List<String> validate(PrefabDocument document, ComponentSchemaDocument schema);  // "<file>: <Component>.<field>: <reason>"
}
```

## Data model
Unchanged runtime format:
```json
{ "version": 1, "components": { "Health": { "max": 3 }, "Sprite": { "regionId": "tex.slime" } } }
```
Round trip: values are preserved. Key order inside payloads is kept where the JSON reader keeps
it; formatting may change. This is the same rule as F-048.

## Dependencies
None new.

## Lifecycle/resource ownership
Open prefab documents and their histories live while the game is open. Switching or closing the
game uses the F-044 exit guard for unsaved prefabs as well as the scene.

## Error handling
- Invalid JSON, an unknown key or a schema mismatch: the prefab opens read-only, with the error,
  and its file is never overwritten.
- A failed save leaves the old file intact.
- A failed `tiledTypes` task shows in Task Output and Problems. The prefab itself is saved.

## Performance considerations
- The prefab list is read on game open and after file actions.
- The reference search reads the scene files and maps only on rename or delete.

## Worked example
1. Open a generated game. In Prefabs, New Prefab `coin`.
2. Add `Sprite` and `Collider`, set their fields, and Save. `assetManifest` and `tiledTypes` run.
3. In the scene, add an entity with Prefab `coin`. The Scene View shows the coin.
4. Open the map in Tiled. `coin` is an object class. Place one and save the map.
5. Press F5. Both coins appear in the game.

## Acceptance criteria
- Create, duplicate, rename and delete work on generated games and are refused on built-in demos.
- Saved prefabs load in the runtime (`PrefabLibrary`) and appear in Tiled after `tiledTypes`.
- Invalid values block saving and name the file and field. Unknown fields are never dropped.
- Rename and delete list every use in scenes and maps.
- Undo/redo works per prefab.
- The editor tests, `verifyModuleDependencies` and `:ember-android:assembleRelease` pass.

## Tests
- `PrefabDocumentTest`: component operations; values survive.
- `PrefabStoreTest`:
  - load and save round trip value by value;
  - unknown key rejected and the file untouched;
  - atomic save;
  - create and rename refused when the target exists.
- `PrefabValidatorTest`: each error kind, with file and field in the message.
- `PrefabReferencesTest`: finds scene entities and TMX/TMJ objects by class and by type.
- Manual: the worked example, including Tiled.

## Risks/open questions
- **Knowing the game's current prefab version:** the version is set in game code
  (`PrefabLibrary.setVersion`), not in `ComponentSetup`, so the schema tool cannot read it. Options:
  1. Show only each file's own version, and flag files whose version differs from the highest one
     found in the game (recommended, no runtime change).
  2. Add an optional `prefabVersion()` to `ComponentSetup` (runtime API change).
- **Rewriting Tiled maps on rename** is left out on purpose. Writing TMX/TMJ is Phase E's
  round-trip question (F-056).
- **Prefab preview** depends on F-050. If F-050 is not approved, the preview is dropped from this
  spec.
