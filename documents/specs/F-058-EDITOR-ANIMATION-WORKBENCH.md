# F-058 — Editor Animation Workbench (Clips and State Machines)

- Status: Implemented (expanded and approved 2026-12-07; I-1361 done 2026-12-07)
- Amended 2026-12-08 (developer request): built-in `demo-*` games are **editable but never saved**. Every edit,
  undo and preview works; Save, Ctrl+S and actions that create files are off, and demo edits never prompt on
  close or exit. See the F-045 amendment. Notes below that say "read-only" for demos record the earlier rule.
- Phase: 7 (editor Phase F)
- Module / package: `tools/editor`, new package `dev.ember2d.editor.animation`; uses `ember-core`
  `dev.ember2d.animation` (`AnimationLibrary`, `AsmLibrary`, `AnimationSystem`, `AsmSystem`, `Animator`,
  `AnimationStateMachine`) unchanged
- Depends on: ADR-027, F-007 (clips, `*.clips.json`, `*.asm.json`), F-028 (`makeClips`), F-041 (workspace,
  task runner), F-048 (undo pattern). F-054 (asset browser) is not needed (amended 2026-12-07): files open
  from File › Open Animation; the asset browser adds another way in when it lands.
- Tasks: I-1361 (first Phase F slice; moved ahead of F-053 to F-055 on 2026-12-07)

## Change request
- **Motivation:** Phase F asks to preview clips and frame timing, and to edit state machines (states,
  transitions, conditions, parameters) in the existing JSON contract, keeping `makeClips` as the import path.
  Today `.clips.json` and `.asm.json` are written by hand or by `makeClips`. They are checked only by running
  the game.
- **Requirement change:**
  1. a clip editor for `*.clips.json`, with a live preview;
  2. a state machine editor for `*.asm.json`: a table, plus a graph view;
  3. a simulator that runs the **runtime's own systems** on the edited files;
  4. validation through the runtime parsers, with their messages;
  5. Make Clips stays the importer, run from the workbench.
- **Affected specifications:** F-007 (no format change), F-054 (later: open from the asset browser).
- **Impacted data and APIs:**
  - The workbench writes `.clips.json` and `.asm.json` in the existing formats.
  - **No runtime change.** The draft feared the state machine logic needed a new public hook. It does not:
    the simulator runs a private `World` with the real `AsmSystem` and `AnimationSystem` (see Scope).
- **Rollout:** editor only. Built-in demos open read-only, as for maps and scenes.

## Goal
Build and debug animations and their state machines with immediate visual feedback, in the exact JSON the
runtime reads, with the runtime deciding what is valid and how the machine behaves.

## Scope

### What the runtime does (verified in `ember-core`, 2026-12-07)
**Clip sets** (`AnimationLibrary`, manifest type `clips`):
- Root fields: `version`, `defaults` (only `frameDuration`), `clips`.
- Each clip has exactly one frame source:
  - `sheet` (a texture ID) with `frameWidth`, `frameHeight` and optional `frames: [first, last]` (inclusive,
    row by row; no list form);
  - `atlas` with `regions` (a region name, indexed regions in order);
  - `aseprite` (the JSON asset) with `texture` and `tag`. Frame durations come from the Aseprite file.
- Other clip fields:
  - `frameDuration` (one positive number; it overrides the default and Aseprite);
  - `mode`: `loop`, `once` or `pingpong`;
  - `events`: an object of frame index to event name.
- Unknown fields are errors. Every problem is collected into one `AnimationException` with
  `file: clips.<name>.<field>: …` messages.

**State machines** (`AsmLibrary`, manifest type `asm`):
- Root fields: `version`, `clipSet`, `parameters` (name to `bool`, `float`, `int` or `trigger`), `initial`,
  `states`, `transitions`.
- State fields: `clip`, `speed`, `speedParam` (a float or int parameter), `exitOnFinish`.
- Transition fields: `from` (a state or `*`), `to`, `when`, `priority`, `minTime`, `exitTime`.
- `when` is terms joined by `&&`. A term is `name`, `!name` or `name OP number`, with OP one of
  `> >= < <= == !=`.
- The parser checks:
  - that clips exist in the clip set;
  - parameter names and types (a trigger cannot be negated; a number must be compared);
  - unknown fields.

  Messages look like `anim/frog.asm.json: transitions[1].when: unknown parameter "groundd"`.

**Behaviour** (`AsmSystem` on an entity with `Animator`, `AnimationStateMachine` and `Sprite`), on each update:
- It enters `initial` first.
- If the state has `exitOnFinish` and its clip has finished, it returns to `initial`.
- Of the transitions that are valid, the one with the highest `priority` wins; for equal priority, the
  earlier one in the list wins. A transition is valid when:
  - `from` matches (`*` never re-enters the current state);
  - `timeInState >= minTime`;
  - with `exitTime`, the clip is finished or its normalised time is at least `exitTime`;
  - every term holds.
- Triggers are cleared after every evaluation.
- The animator's speed becomes `speed × |speedParam|`.
- It records `lastTransition` as `from -> to (reason)`.

`AnimationSystem` advances the animator, sets `Sprite.region` to the current frame and queues
`AnimationEvent`s.

### Documents (lossless JSON, F-056/F-057 pattern)
- `ClipsDocument` and `AsmDocument` keep the file as an `io.JsonTree`. Key order, unknown keys and number
  spelling survive a load and save.
- Edits go through typed operations (below) that record undo entries in an `AnimationHistory`.
- Saving is atomic (temp file, then move), as `AutotileTableDocument` does. It keeps the file's line endings.
- A file the runtime would reject can still be opened, edited and saved: the problems list says the game
  will refuse it, as the Autotile tab does.

### Runtime-backed validation and preview assets
- `AnimationAssets implements dev.ember2d.assets.Assets` serves:
  - the open documents' current JSON, by manifest ID (unsaved edits included);
  - the game's textures, atlases and Aseprite JSON, read from its assets folder through `GameManifest`.
    These are loaded on demand and owned by the workbench.
- Validation creates an `AnimationLibrary` and an `AsmLibrary` over `AnimationAssets` and asks for the clip
  set or definition. An `AnimationException`'s `problems()` are the messages shown, exactly as the game
  would log them.
- A problem is mapped to its field by its path (`clips.run.frames`, `transitions[1].when`, `states.hit.clip`).
  It shows beside that field and in the tab's problem list.
- `generation()` increases on every edit, so the runtime libraries rebuild their caches (they already
  support hot reload this way).

### Simulator (`AsmSimulator`)
- A private `World` with one entity carrying `Transform`, `Sprite`, `Animator` and
  `AnimationStateMachine { definition = <asm id> }`.
- Its systems are the runtime's `AsmSystem` and `AnimationSystem`, over the libraries above, in the game's
  order (state machine first).
- It needs a `Time` and an `EventBus`. The editor gives its own small implementations: `SimClock` (fixed
  1/60 s steps, pause, step) and `SimEvents` (records `AnimationStateEntered`, `AnimationStateExited` and
  `AnimationEvent` for the log). No `internal` engine class is used.
- Parameter widgets call the public setters (`setBool`, `setFloat`, `setInt`, `trigger`).
- It shows:
  - `currentState()`, `timeInState()` and `lastTransition()`;
  - the animator's frame and time;
  - a scrolling log of state changes and frame events.
- Speed 0.25×–4×, pause, and step by one frame.
- After an edit, the definition reloads through `AsmLibrary` (hot reload), so the running machine keeps its
  parameters, as it does in the game. A **Restart** button starts again from `initial`.
- If the edited files are invalid, the simulator keeps running the last valid version and says so.

### Preview (`ClipPreview`)
- It draws the simulated entity's `Sprite.region`, or a chosen clip played on its own animator. So the
  frames, timing and play mode are the runtime's, not a copy.
- It is drawn with ImGui images at whole-number zoom (1×–8×, default the largest that fits), on a checker or
  flat background.
- Options:
  - a pixel grid;
  - onion skin (the previous frame at 30 % alpha);
  - a frame strip below, with each frame's duration; the current frame is highlighted, and frames with
    events are marked.
- Clicking a frame in the strip pauses on it.

### Animation tab (one per open file)
- **Clips file:** a clip list (add, duplicate, rename, delete, reorder; order is kept in the file). Typed
  fields for the selected clip:
  - the source kind (sheet, atlas or aseprite) and its fields, with combos of manifest IDs of the right
    asset type;
  - `frameWidth` and `frameHeight`; first and last frame, with the sheet's frame count shown;
  - `frameDuration` (empty means the default), `mode`, and the events table (frame, name).
  - The file's `defaults.frameDuration` is edited in the header.
- **State machine file**, three sections:
  - **Parameters:** a table of name and type (add, rename, delete; renaming updates every `when` and
    `speedParam` that uses it, in one undo step), plus `initial` and `clipSet`.
  - **States:** a table of name, clip (a combo from the clip set), speed, speedParam and exitOnFinish.
    Renaming a state updates `initial`, `from` and `to`.
  - **Transitions:** a table of from (`*` or a state), to, when (text; red underline with the runtime's
    message), priority, minTime and exitTime (empty means none). Rows can be dragged to reorder, because
    order breaks priority ties.
- **Graph view** (state machine file):
  - states are boxes, with the initial one marked and the current simulated state highlighted;
  - transitions are arrows, and `*` transitions start from a small "Any" box;
  - the transition taken last flashes.
  - Boxes can be dragged. Their positions are saved in the workspace file, keyed by the file's path, never
    in the `.asm.json`. A new file is laid out in a grid.
  - Clicking a box or an arrow selects its table row.
- **Simulator and preview** dock beside the tables. A clips file shows the preview of the selected clip
  only.
- Toolbar:
  - Save (`Ctrl+S`), Undo and Redo;
  - **Make Clips…**, which runs `makeClips -Pgame=… -Pfrom=… [-Pframe] [-Pduration]` through the task
    runner, then reloads the file and the manifest;
  - **Open in game files**, which reveals the file.
- **File › New Animation…** creates a new `.asm.json` for a chosen clip set, with one state per clip,
  `initial` set to the first, and no transitions. It then runs `assetManifest`, as New Autotile Table does.
- **File › Open Animation…** lists the game's `clips` and `asm` manifest entries.
- Changes made to an open file outside the editor are noticed when the tab gets focus, and the file
  reloads. If the tab also has unsaved edits, the editor asks first.

## Non-goals
- No sprite-sheet slicing or atlas packing (later, with a tested import/export contract).
- No Aseprite file editing; Aseprite import stays `makeClips`.
- No skeletal animation.
- No node positions or other editor data in `.asm.json`.
- No creating transitions by dragging between boxes in the graph (a follow-up). Transitions are added in the
  table.
- No change to the runtime formats or classes.

## User-facing behaviour
- **Opening `asm.frog`** (`demo-platformer`, read-only):
  - The graph shows idle, run, jump, fall and hit, and an Any box with arrows to hit, jump and fall.
  - Ticking `grounded` and setting `speedX` to 1.0 moves the machine to `run`, and the preview plays the run
    clip at `0.125 × 1.0` speed.
  - Firing `hit` goes to `hit` (priority 10). When the clip finishes, `exitOnFinish` returns to `idle`, and
    the log shows `hit -> idle (finished)`.
- **A typo in `when: "groundd"`** underlines the condition with the runtime's message,
  `transitions[1].when: unknown parameter "groundd"`. The problem list says the game will refuse the file,
  and Save warns but still saves.
- **Changing the run clip's `frameDuration`** to 0.08 changes the preview at once, and the strip shows the
  new durations.

## API sketch
```java
package dev.ember2d.editor.animation;   // editor-internal, not @PublicApi

/** A *.clips.json file as a lossless JSON tree with undoable edits. */
final class ClipsDocument {
    static ClipsDocument load(Path file) throws IOException;
    Path file();
    boolean readOnly();
    List<String> clipNames();                       // file order
    ClipFields clip(String name);                   // a typed view of one clip
    float defaultFrameDuration();                   // NaN when the file sets none
    void setDefaultFrameDuration(float seconds);    // NaN removes it
    void addClip(String name, ClipFields fields);
    void duplicateClip(String name, String newName);
    void renameClip(String name, String newName);
    void removeClip(String name);
    void moveClip(String name, int toIndex);
    void setClip(String name, ClipFields fields);   // one undo step
    AnimationHistory history();
    String toJson();                                // same line endings as the file
    void save() throws IOException;                 // atomic
    boolean dirty();
}

/** One clip's fields; null or NaN means "not set in the file". */
record ClipFields(Source source, String sheet, int frameWidth, int frameHeight, int first, int last,
        String atlas, String regions, String aseprite, String texture, String tag,
        float frameDuration, String mode, SortedMap<Integer, String> events) {
    enum Source { SHEET, ATLAS, ASEPRITE }
}

/** A *.asm.json file as a lossless JSON tree with undoable edits. */
final class AsmDocument {
    static AsmDocument load(Path file) throws IOException;
    String clipSet();             void setClipSet(String clipSetId);
    String initial();             void setInitial(String state);
    LinkedHashMap<String, String> parameters();    // name to type
    void addParameter(String name, String type);
    void renameParameter(String name, String newName);   // also rewrites when and speedParam
    void setParameterType(String name, String type);
    void removeParameter(String name);
    List<String> stateNames();
    StateFields state(String name);
    void addState(String name, StateFields fields);
    void renameState(String name, String newName);       // also rewrites initial, from and to
    void setState(String name, StateFields fields);
    void removeState(String name);                        // and the transitions that use it
    List<TransitionFields> transitions();
    void addTransition(TransitionFields t);
    void setTransition(int index, TransitionFields t);
    void moveTransition(int from, int to);
    void removeTransition(int index);
    AnimationHistory history();
    String toJson();
    void save() throws IOException;
    boolean dirty();
}

record StateFields(String clip, float speed, String speedParam, boolean exitOnFinish) { }   // speed NaN: not set
record TransitionFields(String from, String to, String when, Integer priority, float minTime, float exitTime) { }

/** Undo and redo for one document (F-048 pattern). */
final class AnimationHistory {
    boolean canUndo(); boolean canRedo(); void undo(); void redo(); void clear();
}

/** The runtime's view of the open documents and the game's assets. */
final class AnimationAssets implements Assets, Disposable {
    AnimationAssets(GameManifest manifest);
    void put(String id, ClipsDocument doc);   // serve unsaved edits
    void put(String id, AsmDocument doc);
    void changed();                           // bump generation()
    // Assets: get, region, contains, isLoaded, path, ids, generation; loadGroup and unloadGroup do nothing
}

/** Runtime validation: the exact messages AnimationLibrary and AsmLibrary give. */
final class AnimationValidator {
    AnimationValidator(AnimationAssets assets);
    List<Problem> clips(String clipSetId);
    List<Problem> asm(String asmId);
    record Problem(String path, String message) { }   // path like "transitions[1].when"
}

/** A private World running the runtime's AsmSystem and AnimationSystem on the edited files. */
final class AsmSimulator {
    AsmSimulator(AnimationAssets assets, String asmId);
    void setBool(String p, boolean v); void setFloat(String p, float v); void setInt(String p, int v);
    void trigger(String p);
    void step(float seconds);                 // in 1/60 s steps
    void restart();
    String state(); float timeInState(); String lastTransition();
    int frame(); TextureRegion region();      // what the game would draw
    List<String> log();                       // state changes and frame events
    String invalidReason();                   // null while the definition is valid
}

/** Draws clip frames with ImGui at a whole-number zoom; owns nothing but view settings. */
final class ClipPreview {
    void draw(TextureRegion region, float zoom, boolean grid, TextureRegion onion);
    void strip(List<TextureRegion> frames, float[] durations, int current, Set<Integer> eventFrames);
}

final class AnimationPanel { /* the tab: tables, graph, simulator, preview; wired by EditorApplication */ }
final class AsmGraph { /* box layout, drag, workspace positions */ }
final class SimClock implements Time { }
final class SimEvents implements EventBus { }
```
`WorkspaceStore` gains `asmGraphPositions` (file path to state name to x and y), like `autotileTilesets`.

## Data model
- `.clips.json` and `.asm.json` exactly as F-007 defines them. Nothing is added.
- Workspace file (editor only), for example:
  ```json
  "asmGraphPositions": {
    "demos/my-game/core/assets/anim/hero.asm.json": {"idle": [40, 40], "run": [220, 40]}
  }
  ```
  Old workspace files without this field load unchanged.

## Dependencies
No new libraries.
- `tools/editor` already reaches `ember-core` through `ember-desktop` (ARCHITECTURE.md rule 13 is unchanged).
- The task runner (F-041) runs `makeClips` and `assetManifest`.
- No `internal` engine package is used.

## Lifecycle/resource ownership
- `AnimationAssets` owns the textures and atlases it loads, and disposes them when the last Animation tab
  closes or the game changes.
- The simulator's `World` is plain Java. It is dropped with its tab.
- Documents hold no native resources.

## Error handling
| Case | Result |
| --- | --- |
| The runtime rejects the clip set or state machine | its messages beside the fields and in the problem list; Save warns "the game will refuse this file" but saves |
| A texture, atlas or Aseprite file is missing | the runtime's message; the preview shows a placeholder |
| JSON syntax error on open | the tab opens read-only with the parser's line and column; the file is not changed |
| Invalid edits while simulating | the simulator keeps the last valid definition and shows why |
| A rename that would collide | refused, with the reason in the status bar |
| The file changed on disk with unsaved edits | ask: reload (lose edits), or keep mine |
| Built-in demo file | editable, never saved (amended 2026-12-08); simulator and preview work |
| `makeClips` fails | the task output panel shows it; nothing reloads |

## Performance considerations
- The simulator steps one entity at 60 Hz. Validation runs after an edit, debounced by 200 ms. Both are
  negligible.
- Textures load once per tab set.
- The graph draws a few dozen boxes with the ImGui draw list.

## Worked example
1. Open `demo-platformer` › `asm.frog` (read-only), and use the simulator as in User-facing behaviour.
2. In a game made with `newGame`, run **Make Clips…** with `from = gfx/hero` and `frame = 32x32`. The new
   `hero.clips.json` opens. Change the `run` clip's `frameDuration` to 0.08, and the preview updates.
3. **File › New Animation…** for clip set `anim.hero` creates `asm.hero` with states idle and run.
   - Add the parameter `speedX` (float).
   - Add the transitions `idle → run when speedX > 0.5` and `run → idle when speedX <= 0.5`.
   - In the simulator, drag `speedX` to 1 and see `idle -> run (transitions[0])`.
   - Save, put an `Animator` and an `AnimationStateMachine` on an entity, and press F5 (Play).

## Acceptance criteria
1. Every `.clips.json` and `.asm.json` in the demos loads and saves byte for byte unchanged, line endings
   included.
2. Each edit operation changes only its target, round-trips, and undoes to the original bytes.
3. Renaming a parameter or a state rewrites every reference. The runtime parser accepts the result.
4. Validation messages equal the runtime's messages for the same JSON. They are tested on the runtime
   tests' bad files.
5. The simulator's state sequence equals the runtime's for scripted parameter changes. This covers
   priority, `*`, triggers cleared, `minTime`, `exitTime`, `exitOnFinish` and `speedParam`. It is shown by
   tests that run the same scripts through a game `World`.
6. The preview frame and duration sequence equals `AnimationSystem`'s for loop, once and pingpong clips.
7. Graph positions are saved to and restored from the workspace file. `.asm.json` never gains a field.
8. The editor tests, `verifyModuleDependencies` and `:ember-android:assembleRelease` pass.
9. The guide `08-editor.md` gains an Animation section written from the delivered code.

## Tests
- `ClipsDocumentTest`, `AsmDocumentTest`: demo round trips (CRLF and LF), each edit and its undo, renames
  with references, removing a state with its transitions, and invalid JSON opening read-only.
- `AnimationValidatorTest`: messages match `AnimationLibrary` and `AsmLibrary` for broken files; problem
  paths are mapped to fields.
- `AsmSimulatorTest`: scripted parameter sequences on `asm.frog` and small fixtures. The simulator is
  compared with a game-style `World` running the same systems: states, `lastTransition` reasons, and frames
  per step.
- `AnimationAssetsTest`: unsaved edits are served, generation bumps, and textures are loaded once and
  disposed.
- `WorkspaceStoreTest`: graph positions round trip, and an old workspace without them loads.
- **Manual checklist (reported as not run):** how the preview looks; the graph view and dragging; the
  simulator's widgets; a Make Clips run; the worked example end to end.

## Risks/open questions
1. **Preview with GL in tests.** Texture loading needs GL, so document, validator and simulator tests use
   the headless stand-ins the engine tests already use. The preview's look stays a manual check.
2. **Two ways to run the game logic.** The simulator relies on `AsmSystem` and `AnimationSystem` staying
   usable in a bare `World`. A test guards this, so a runtime change that breaks it fails in the editor
   build, not silently.
3. **Read-only Aseprite timing.** Per-frame durations from Aseprite cannot be edited here (only an overriding
   `frameDuration`). Changing them means re-exporting from Aseprite and running Make Clips.
   **Proposed:** accept.
4. **Graph editing by dragging arrows** is left for a follow-up. **Proposed:** after F-058, if the table is
   too slow in practice.
5. **New Animation scope.** Creating a new clip set by hand (not by Make Clips) is not in this task.
   **Proposed:** add a "New Clip Set" later if needed.

## Implementation notes (I-1361, 2026-12-07)
Where the code differs from the API sketch above:
- **Documents are immutable.** `ClipsDocument` and `AsmDocument` return a new document from every
  `with...` edit, and `AnimationHistory` keeps the snapshots (the `TableHistory` pattern). The sketch had
  mutating setters with a separate history.
- **Byte-exact saves.** `JsonTree.Node` gained an `inline` flag set by the parser (the writer ignores it), so
  the animation writer keeps one-line arrays and objects where the file had them. Every `*.clips.json` and
  `*.asm.json` in the repository round-trips byte for byte, with LF and CRLF.
- **`AnimationAssets(GameManifest)`** serves open documents by ID and loads textures, atlases and JSON through
  the game's manifest.
- **Validation is cached** by document and asset generation and re-run on change, instead of a 200 ms
  debounce.
- **Open Animation lists the files** under the game's assets, not manifest entries, so a file the manifest
  does not know yet still opens.
- **"Show in Files"** is the name of the reveal button.
- **Renaming a clip does not rewrite state machines** that use it; they show an unknown-clip problem until
  the state's clip is changed.
- Graph box positions are stored in `workspace.json` under `asmGraphPositions` (absolute file path, then
  state name, then rounded `[x, y]`).
