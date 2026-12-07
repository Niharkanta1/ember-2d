# F-048 — Editor Undo/Redo for Scene Edits

- Status: Implemented (approved 2026-12-07; I-1343 done 2026-12-07)
- Amended 2026-12-08 (developer request): built-in `demo-*` games are **editable but never saved**. Every edit,
  undo and preview works; Save, Ctrl+S and actions that create files are off, and demo edits never prompt on
  close or exit. See the F-045 amendment. Notes below that say "read-only" for demos record the earlier rule.
- Phase: 7
- Module / package: `tools/editor`
- Depends on: ADR-027, F-042, F-044, F-045, F-046, F-047
- Tasks: I-1343 (fourth Phase C slice; typed component fields, a parallax preview and the System
  Pipeline panel stay in later tasks)

## Change request
- **Motivation:** The Phase C plan asks for "a bounded undo/redo command history for supported
  scene edits" and to "preserve unsupported or unknown scene fields when round-tripping". Today
  every edit is final. A wrong key in the Inspector, a removed component or a removed entity can only
  be fixed by retyping, or by closing without saving and losing every other edit.
- **Requirement change:**
  1. **Undo/redo** covers every edit of the open scene: entities, Inspector fields, components and
     Scene Settings. It uses Edit › Undo / Redo, `Ctrl+Z` and `Ctrl+Y` / `Ctrl+Shift+Z`, and keeps
     the last 100 steps.
  2. **Typing is one step.** Typing in one field until it loses focus is one step, not one step per
     key.
  3. **"Unsaved" follows the content.** Undoing back to the saved state clears the
     unsaved-changes indicator.
  4. **Round-trip guarantee is written down and tested** (see Data model): the editor never drops a
     field.
- **Affected specifications:**
  - F-044: new Edit menu and shortcuts.
  - F-042: dirty state is now "differs from the last saved or loaded document".
- **Impacted data and APIs:** no file format changes, no runtime changes and no new public API.
- **Risks:** shortcut clashes with ImGui's own text-field undo (see User-facing behaviour).
- **Tests:** a new `SceneHistoryTest` plus store round-trip tests; manual desktop smoke test.
- **Rollout:** editor only.

## Goal
Make editing safe: any scene edit can be taken back and redone, in steps that match what the
developer did.

## Scope
- New package-private `SceneHistory` in `tools/editor`, with no UI. It holds snapshots of the
  immutable `EcsSceneDocument`, each with the entity and component selection and a short label
  ("Edit Name", "Remove Entity", "Edit Text JSON", "Edit Camera"…).
  - **Bounded:** at most 100 undo steps. The oldest step is dropped first.
  - **Merging:** an edit with the same merge key as the open step replaces that step's result
    instead of adding a new step. Example keys: `name:<entityId>`, `component:<entityId>:<type>`,
    `position:<entityId>`, `settings:camera`. The step closes when the widget loses focus
    (`ImGui.isItemDeactivatedAfterEdit`), when an edit with another key arrives, or on undo/redo.
  - Button-style edits never merge: add/remove entity, add/remove component, combo choices and
    checkboxes.
  - A new edit after an undo clears the redo steps.
  - **Saved marker:** the history remembers the document last saved or loaded. `sceneDirty`
    becomes `!current.equals(saved)`, so undoing to the saved state shows *Saved*.
- **`EditorApplication`:**
  - Every place that changes `sceneDocument` goes through one method,
    `applyEdit(updated, label, mergeKey)`. This includes the direct assignments in
    `addSceneEntity`, `removeSelectedEntity`, `addSelectedComponent` and `removeSelectedComponent`.
  - Undo and redo restore the document and selection, then reload the Inspector buffers (name,
    tags, prefab, position, component JSON).
  - Opening, closing or deleting a scene, or opening another world, clears the history. Saving
    does not; it only moves the saved marker.
  - **Edit menu** (between File and Scene): `Undo <label>` (`Ctrl+Z`) and `Redo <label>`
    (`Ctrl+Y`), disabled when empty or when the scene is read-only.
- **Round-trip test** (see Data model).

## Non-goals
- No undo for things outside the scene document: workspace actions, Create Game, removing a game,
  Delete Saved Scene (it has its own confirmation and deletes a file), Play/Stop, saving itself.
- No history kept across closing a scene or restarting the editor.
- No undo inside the running game.
- No typed component fields. Component payloads stay JSON text (a later slice).

## User-facing behaviour
- **Typing** "Hello" into Name, then clicking elsewhere: one step, *Undo Edit Name*. `Ctrl+Z`
  restores the old name and selects that entity.
- **Removing an entity** with `Delete`, then `Ctrl+Z`: the entity comes back with its components,
  at its old place in the list, selected.
- **Undoing back to the saved state:** the status bar shows *Saved*, and the exit guard does not
  ask.
- **Shortcuts while a text field has focus:** `Ctrl+Z` / `Ctrl+Y` go to ImGui's own undo inside
  that field. Edit › Undo / Redo in the menu always act on the scene. When no text field has focus,
  the shortcuts act on the scene. (This matches the F-044 rule that shortcuts are ignored while a
  text field has focus, except `Ctrl+S`.)
- **Read-only demos:** no history, and the Edit menu items are disabled.

## API sketch
```java
// tools/editor (package-private)
final class SceneHistory {
    static final int LIMIT = 100;

    record Selection(String entityId, String componentType) { }
    record Step(EcsSceneDocument document, Selection selection, String label) { }

    SceneHistory(EcsSceneDocument loaded, Selection selection);   // also the saved marker

    /** Records {@code after}; merges into the open step when mergeKey equals its key (null never merges). */
    void record(EcsSceneDocument after, Selection selection, String label, String mergeKey);
    void closeStep();                       // widget deactivated

    boolean canUndo();  String undoLabel();  Step undo();   // returns the state to show
    boolean canRedo();  String redoLabel();  Step redo();

    void markSaved(EcsSceneDocument saved);
    boolean dirty(EcsSceneDocument current);
}

// EditorApplication (private)
private void applyEdit(EcsSceneDocument updated, String label, String mergeKey);
private void undo();
private void redo();
private void restore(SceneHistory.Step step);   // document, selection, Inspector buffers
```

## Data model
No format change. Round-trip guarantee, as asked by the Phase C plan:
- **Component payloads** are kept as JSON text (`EntityDocument.components`). The editor has no
  component schema, so every field, including ones it knows nothing about, is written back.
  Values are written back unchanged; key order and formatting may change.
- **Top-level, settings and entity keys:** the scene format (F-045/F-046) treats unknown keys as
  errors, in the runtime and the editor alike. A file with an unknown key does not open: the editor
  shows the error and never overwrites the file. So the editor never silently drops data.
- **Test:** a file with every supported key and component payloads holding nested objects, arrays,
  strings, numbers, booleans and fields no game uses is loaded and saved. The saved JSON is then
  compared value by value with the original. A file with an unknown top-level key is rejected,
  and its bytes are unchanged afterwards.

## Dependencies
None new.

## Lifecycle/resource ownership
`SceneHistory` belongs to `EditorApplication` and lives as long as one opened scene. Snapshots
share unchanged entity records, because the documents are immutable, so 100 steps cost little
memory.

## Error handling
- An edit the document rejects (for example invalid component JSON while typing) records nothing;
  the Problems panel shows the message as today.
- Undo/redo always restores a document that was valid before, so they cannot fail.

## Performance considerations
One record comparison per edit (`equals` on the document) and one snapshot reference per step.
Nothing runs per frame when nobody edits.

## Worked example
1. Open a generated game's ECS World and add an entity. *Undo Add Entity* becomes available.
2. Type "Hello" as its name and click elsewhere (one step), then add `Text` and type its JSON (one
   step for the add, one for the JSON).
3. `Ctrl+Z` three times: the JSON, the component and the name are undone in that order.
4. `Ctrl+Y` once: the name is back.
5. Save, set position y = 3, then `Ctrl+Z`: the position returns, and the status bar shows
   *Saved*.

## Acceptance criteria
- Every scene edit in the World panel, the Inspector and Scene Settings can be undone and redone,
  and selection follows.
- Typing into one field until it loses focus is one step. The history keeps at most 100 steps.
- A new edit clears redo. Opening, closing or deleting a scene clears the history.
- The unsaved indicator and exit guard follow "differs from saved".
- Read-only scenes have no history.
- The round-trip test passes. The editor test suite, `verifyModuleDependencies` and
  `:ember-android:assembleRelease` pass.

## Tests
- `SceneHistoryTest` (no UI):
  - record, undo, redo and their labels;
  - merging by key and closing a step;
  - a new edit clears redo;
  - the 100-step limit drops the oldest step;
  - the saved marker and `dirty()` after save, undo and redo;
  - the selection is restored with the document;
  - an unchanged document records nothing.
- `EcsSceneDocumentStoreTest` additions: the value-by-value round trip and the rejected
  unknown-key file described in Data model.
- Manual: the worked example on desktop, including:
  - `Ctrl+Z` inside a text field (ImGui's own undo) compared with Edit › Undo;
  - the exit guard after undoing to the saved state;
  - Edit menu items disabled on a built-in demo.

## Risks/open questions
- **"Preserve unknown fields"** is met by *reject, never drop* rather than by keeping unknown keys.
  The runtime rejects unknown keys too, so keeping them would produce files the game cannot load.
  If you want the editor to keep unknown keys anyway (for example for future format versions), say
  so before approval.
- **Ctrl+Z inside text fields** stays with ImGui while the field has focus. The alternative, always
  undoing the scene, would break normal text editing.
- **Guide:** a short Undo/Redo section goes into `guide/08-editor.md`.

## Implementation notes (I-1343)
- `SceneHistory` (package-private, no UI) stores before/after snapshots per edit, with labels,
  merge keys, a 100-step limit, redo clearing and a saved marker (`dirty(document)`).
  `select(selection)` remembers selection changes made without an edit, so undo restores what was
  selected before the edit.
- `EditorApplication`:
  - **Edits:** every scene edit goes through `applyEdit(updated, label, mergeKey)`. This covers
    entity add/remove, Name, Tags, Prefab, Position, component add/remove/JSON and all Scene
    Settings fields. Merge keys are `name:`, `tags:`, `prefab:`, `position:` and `component:<id>:<type>`
    per entity, plus `settings:cameraPosition`, `settings:zoom`, `settings:bounds` and
    `settings:fade`.
  - **Closing a step:** a step closes on any frame where no ImGui item is active
    (`ImGui.isAnyItemActive()`). That is how "typing until the field loses focus" is detected,
    without a check after each widget.
  - **Unsaved flag:** `sceneDirty` is `history.dirty(sceneDocument)` after every edit, undo and
    redo. Saving calls `markSaved`. Opening, closing and deleting a scene start a new history.
  - **Menu and shortcuts:** Edit menu `Undo <label>` / `Redo <label>`, disabled for read-only
    scenes. `Ctrl+Z`, `Ctrl+Y` and `Ctrl+Shift+Z` act on the scene only when no text field has
    focus.
- `EcsSceneDocumentStoreTest`:
  - `everySupportedKeyAndEveryComponentValueSurvivesLoadAndSave`: a value-by-value comparison
    covering nested objects, arrays with objects and null, booleans, strings and a field no game
    uses;
  - `aFileWithAnUnknownKeyIsRejectedAndLeftUntouched`.
- Manual run on a generated game `undo-smoke`:
  - undo/redo of Add Entity;
  - `Ctrl+Z` inside the Name field undid typing only, and outside it undid the whole name edit;
  - saving, then editing Position and undoing, showed *Saved* again; redo showed *Unsaved* with
    y = 3;
  - the game switch and exit were allowed without a prompt after undoing to the saved state;
  - the Edit menu items were disabled on `demo-scene-data`.

### Deviations
- **Steps close when nothing is active**, rather than through `isItemDeactivatedAfterEdit` after
  each widget. It behaves the same for the user and needs one check per frame.
- **Smoke-game cleanup was done from the shell.** In this session the "…" project menu could not be
  opened with synthetic clicks. The folder was moved to the Recycle Bin from PowerShell and
  `settings.gradle` was restored from git. The editor's own Recycle Bin action was already
  smoke-tested in I-1342.
