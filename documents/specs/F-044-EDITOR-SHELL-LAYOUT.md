# F-044 — Editor Shell Layout and Unsaved-Change Guard

- Status: Implemented (approved 2026-12-06; I-1332 code and automated checks complete; manual desktop smoke pending)
- Phase: 7
- Module / package: `tools/editor` / `dev.ember2d.editor`
- Depends on: ADR-027, F-041, F-042, F-043
- Tasks: I-1332

## Change request
- **Motivation:** The I-1310/I-1320/I-1330 shell works, but its panels mix responsibilities. The
  Scene panel is a column of buttons plus the entity list, the Workspace panel repeats Run, ECS
  World and Delete buttons for every game, and Task Output and Problems take two separate docks.
  Closing the window or choosing **File › Exit** silently discards unsaved ECS World edits.
- **Requirement change:** Reorganize the existing panels to the approved workbench layout (design
  canvas "Ember2D Editor UI", Scene screen), add a menu-driven scene workflow with keyboard
  shortcuts, and guard every application exit path against losing unsaved scene edits.
- **Affected specifications:** F-041 shell layout and workspace panel; F-042 Scene/Inspector
  behaviour (moved, not changed); F-043 confirmation flow (extended to exit).
- **Impacted data and APIs:** None on disk. No scene, workspace or settings format changes. All new
  types are tool-internal.
- **Risks:** Exit interception touches the LWJGL3 window lifecycle; a bug could make the window
  impossible to close or could still lose data. See Risks.
- **Tests:** Headless tests for the exit guard state machine, entity filtering and problem
  aggregation; manual desktop smoke for layout, shortcuts and every exit path.
- **Rollout:** No migration. The default dock layout changes; layout is still not persisted
  (`imgui.ini` remains disabled), so every start uses the new default.

## Goal
Give the editor a clear, familiar workbench layout (navigation left, scene centre, inspector right,
diagnostics bottom) and make it impossible to lose unsaved scene work by closing the editor.

## Scope
1. **World panel (new dock window, `World`).** Docked as a tab beside **Workspace** in the left
   node. Moves the entity list, **Add Entity** and **Remove Entity** out of the Scene panel. Adds a
   filter box matching entity name, ID or tag (case-insensitive substring; `tag:<text>` matches tags
   only) and shows each entity's component count. The list stays flat (F-042: no hierarchy).
2. **Scene panel (reworked).** Shows the open game, scene file path, entity count and a saved /
   unsaved indicator. The Save/Close/Delete buttons move to the **Scene** menu. The remaining area
   is reserved for the scene preview delivered by a later task (I-1340) and shows an explanatory
   placeholder; no rendering is added by I-1332.
3. **Menu bar.**
   - **File:** Open Repository…, Save Scene (`Ctrl+S`), Close Scene, Exit.
   - **Scene:** Add Entity, Remove Selected Entity (`Delete` while World is focused), Delete Saved
     Scene… (existing F-043 confirmation).
   - **View:** existing panel toggles plus **World**, and **Reset Layout** (rebuilds the default
     dock layout).
   Menu items are disabled, not hidden, when not applicable (no scene open, task running).
4. **Bottom dock.** **Task Output** and **Problems** dock as tabs in one bottom node. The Problems tab
   title shows the current count, for example `Problems (2)`, with a stable window ID.
5. **Workspace panel.** Games render in an ImGui table: Name, Kind (`built-in demo` / `generated`),
   and actions **Run** and **Open ECS World**. A `⋯` button opens a popup containing **Move to
   Recycle Bin…** for generated games only (unchanged F-043 rules and confirmation). Recent
   projects keep **Remove from Recents**, moved into a right-click context menu with a tooltip.
6. **Unsaved-change guard.** When the ECS World is dirty, **File › Exit**, the window close button
   and `Alt+F4` open a modal: **Save and Exit**, **Discard and Exit**, **Cancel**. Save failure keeps
   the editor open and reports the error in Problems. When clean, exit proceeds immediately.
7. **Status bar.** A one-line bar at the bottom of the main viewport: scene state (`Saved` /
   `N unsaved changes`), problem count and task-runner status.
8. **Window title.** `Ember2D Editor — <game>/<scene file> *`, the `*` present only while dirty.
9. **Theme.** Apply one dark ImGui style (rounding, spacing and colours matching the design canvas:
   charcoal panels, ember-orange accent for active/selected states). Colours only; no new fonts.

## Non-goals
- Scene preview rendering, gizmos, play/pause/step, Assets panel, System Pipeline panel (I-1335),
  typed component fields or a Fields/JSON toggle, prefab, animation, tilemap or Screen UI tools.
- Persisting dock layout or window size (`imgui.ini` stays disabled).
- Undo/redo, autosave or crash recovery.
- Command palette (`Ctrl+K`) and Reveal-in-Explorer actions.
- Changes to scene, workspace or `settings.gradle` formats; changes to `ember-devtools` or runtime
  modules.
- Splitting `EditorApplication` into per-panel classes beyond the small helpers listed below.

## User-facing behaviour
- Default layout: left node = **Workspace** | **World** tabs (World active when a scene is open);
  centre = **Scene**; right = **Inspector**; bottom = **Task Output** | **Problems** tabs; status bar
  below the dockspace.
- Opening an ECS World focuses the World tab. Selecting an entity in World drives the Inspector
  exactly as today.
- `Ctrl+S` saves when an ECS World is open and dirty; otherwise it does nothing. Shortcuts are
  ignored while an ImGui text field has keyboard focus, except `Ctrl+S`.
- Exiting with unsaved changes always asks first. Choosing Cancel leaves the editor and the scene
  untouched.
- An active Gradle child task does not block exit; the existing `GradleTaskRunner.close()` behaviour
  on dispose is unchanged.

## API sketch
Tool-internal, package-private types (not `@PublicApi`):

```java
/** Decides whether a close request may proceed; pure state, no ImGui calls. */
final class ExitGuard {
    enum Decision { ALLOW, CONFIRM }
    Decision requestExit(boolean sceneDirty);   // CONFIRM opens the modal
    boolean isConfirming();
    void cancel();                              // back to idle
    void discardConfirmed();                    // marks exit approved
    void saveSucceeded();                       // marks exit approved
    void saveFailed();                          // back to idle, editor stays open
    boolean exitApproved();
}

/** Filters scene entities for the World panel. */
final class EntityFilter {
    static List<EcsSceneDocument.EntityDocument> apply(EcsSceneDocument document, String query);
}

/** Collects the current problem messages so the panel, tab title and status bar agree. */
record ProblemSummary(List<String> messages) {
    int count();
}
```

Integration:

```java
// EditorMain
EditorApplication app = new EditorApplication();
config.setWindowListener(new Lwjgl3WindowAdapter() {
    @Override public boolean closeRequested() { return app.closeRequested(); }
});

// EditorApplication
boolean closeRequested();   // true = let the window close; false = modal shown
```

`File › Exit` calls the same path and, when approved, calls `Gdx.app.exit()`.

## Data model
No persisted data changes. In-memory additions: `ExitGuard` state, the World filter string, a
`ImBoolean worldOpen` toggle and a `resetLayoutRequested` flag.

## Dependencies
- Existing imgui-java (docking, tables, popups, `ImGuiStyle`) and the libGDX LWJGL3 backend
  (`Lwjgl3WindowAdapter`, `Graphics.setTitle`). No new dependencies.
- No dependency from runtime modules to `tools/editor`; `verifyModuleDependencies` must still pass.

## Lifecycle/resource ownership
- `EditorMain` owns the window listener; it holds only a reference to the application.
- `closeRequested()` may be called by GLFW on the render thread between frames; it only updates
  `ExitGuard` and returns. The modal is drawn in the next frame.
- After **Save and Exit** succeeds or **Discard and Exit** is chosen, the application calls
  `Gdx.app.exit()`; `dispose()` runs as today.
- **Reset Layout** clears the dock nodes and rebuilds the default split in the next frame.

## Error handling
- Save failure during exit: the error appears in Problems, the modal closes, the editor stays open
  with the scene still dirty.
- If the window listener is not installed (for example a future launcher), the editor behaves as
  today; the File › Exit guard still works. This is noted in the smoke checklist.
- Invalid filter input never fails; an unmatched query shows "No matching entities".

## Performance considerations
- Filtering runs per frame over the in-memory entity list; F-042 targets authoring-sized scenes, so
  no caching is added. Revisit if a profile shows cost above 1 ms per frame.
- `ProblemSummary` is rebuilt once per frame from existing fields (a handful of strings).

## Worked example
1. Open the repository, choose **Open ECS World** beside `my-game` in the Workspace table. The World
   tab activates and lists the scene's entities.
2. Type `tag:enemy` in the World filter; only tagged entities remain. Select one, edit its JSON in
   the Inspector. The status bar shows `1 unsaved change` and the window title gains `*`.
3. Click the window close button. The modal offers Save and Exit / Discard and Exit / Cancel.
   Choose Cancel: nothing changes. Press `Ctrl+S`: the title loses `*`. Close again: the editor
   exits immediately.

## Acceptance criteria
- The default layout matches User-facing behaviour, and **View › Reset Layout** restores it.
- The Scene panel no longer contains the entity list or Save/Close/Delete buttons; those actions are
  available from the World panel and the File/Scene menus, with the same F-042/F-043 behaviour.
- Task Output and Problems share one bottom dock node; the Problems tab shows the count.
- Workspace games use a table; Move to Recycle Bin is only offered for generated games and keeps
  the F-043 confirmation.
- Every exit path (File › Exit, window close button, `Alt+F4`) with a dirty scene shows the modal;
  Cancel preserves state; Save-failure keeps the editor open; a clean scene exits without a prompt.
- `Ctrl+S` saves; `Delete` removes the selected entity only while the World panel is focused and no
  text field is active.
- No change to saved files, workspace state, `ember-devtools`, runtime modules or release
  classpaths.

## Tests
- `ExitGuardTest`: clean exit allowed; dirty exit requires confirmation; cancel, discard, save
  success and save failure transitions; repeated close requests while confirming do not stack.
- `EntityFilterTest`: empty query, name/ID/tag matching, `tag:` prefix, case-insensitivity, no
  matches, order preserved.
- `ProblemSummaryTest`: count and ordering from the existing problem fields.
- Existing 26-test `:tools:editor:test` suite and `verifyModuleDependencies` must pass; run
  `:ember-android:assembleRelease` and `:demos:demo-platformer:desktop:verifyReleaseClasspath`.
- Manual desktop smoke checklist: default layout and Reset Layout; World filter; Ctrl+S and Delete;
  each exit path dirty and clean; Save-failure exit (read-only scene file); generated-game
  Recycle Bin action from the `⋯` popup.

## Risks/open questions
- **Window-close interception:** GLFW calls `closeRequested()` from the render loop; returning
  `false` must not leave the window unclosable if the guard is in a bad state. `ExitGuard` tests
  cover this; the smoke test verifies the real window.
- **Scene panel placeholder:** until I-1340 adds a preview, the centre panel is mostly empty.
  Alternative: keep the centre for the Inspector and make Scene a narrow summary. Recommended:
  accept the placeholder so the layout does not change again in I-1340.
- **Scene file location for built-in demos** (raised separately): F-042 writes into
  `demos/<game>/editor/`, which edits built-in demos. Not addressed here; needs its own decision.
- Still pending from earlier tasks: I-1330 and I-1331 manual smokes.

## Implementation notes (I-1332)
Small differences from the text above, recorded for review:
- The status bar and Scene panel show **Unsaved changes (Ctrl+S to save)** rather than a change
  count; the editor does not track individual edits (undo/redo is out of scope).
- **View › Reset Layout** also reopens any panel the user closed, so the rebuilt layout is complete.
- A bare `tag:` filter lists every tagged entity.
- The games-table overflow button and menu labels use ASCII (`...`, `Open Repository...`) because
  the editor's font atlas loads only the Latin range; the window title uses ` - ` for the same
  reason in source.
- **File › Open Repository...** focuses the Workspace panel's path field; there is no native folder
  picker (none is in the dependency register).
- The Problems panel lists one wrapped message per problem (prefixed by its source) instead of the
  previous heading-plus-detail lines.
- The dockspace is hosted in a fixed window above a one-line status-bar window instead of
  `dockSpaceOverViewport`, so the status bar does not overlap docked panels.
- The desktop smoke test (2026-12-07) found two layout problems, both fixed: the three-column games
  table was unreadable in the left dock, so each game now uses one table row with name and kind on
  the first line and actions below; and the dock layout was split at the initial 1280×800 size,
  leaving narrow side panels after maximizing, so the editor now starts maximized.
