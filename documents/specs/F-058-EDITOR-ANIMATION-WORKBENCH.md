# F-058 — Editor Animation Workbench (Clips and State Machines)

- Status: Draft (awaiting approval; I-1361)
- Phase: 7 (editor Phase F)
- Module / package: `tools/editor`
- Depends on: ADR-027, F-007 (clips, `.clips.json`, `.asm.json`, `AnimationLibrary`, `AsmLibrary`),
  F-041 (`makeClips` task), F-050 (preview rendering). F-054 (asset browser) is not needed
  (amended 2026-12-07): clip and state machine files open from `File › Open Animation` (the game's
  `*.clips.json` and `*.asm.json`); the asset browser adds another way in when it lands.
- Tasks: I-1361 (first Phase F slice; moved ahead of F-053 to F-055 on 2026-12-07)

## Change request
- **Motivation:** The Phase F plan asks to "preview clips and frame timing; edit
  animation-state-machine states, transitions, conditions and parameters using the existing JSON
  contract", keeping `makeClips` as the import path. Today `.clips.json` and `.asm.json` are
  written by hand or by `makeClips`, and checked only by running the game.
- **Requirement change:**
  1. **Clip editor** for `*.clips.json`:
     - a list of clips;
     - per clip: sheet (texture or atlas id), frame size, frames (a range or a list), frame
       duration or per-frame durations, play mode, and events on frames;
     - a **live preview** with play, pause and step, at the game's pixel scale, with a frame strip.
  2. **State machine editor** for `*.asm.json`:
     - parameters (bool, float, int, trigger) and the initial state;
     - states (clip, speed, speedParam, exitOnFinish, minTime…);
     - transitions (from, including `*`, to, `when` condition, priority, exitTime).
     - It is shown as a list with a simple node graph view (read-only layout, see Risks).
  3. **Simulator:** set parameter values with widgets and watch the state machine move and play
     the right clip. It uses the runtime's own `AnimationStateMachine` logic, not a copy.
  4. **Validation** through the runtime parsers (`AnimationLibrary`, `AsmLibrary`/`AsmDefinition`).
     Their errors, with file and transition index (F-007), show beside the field.
  5. **Make Clips** stays the importer. The workbench offers it from its toolbar and reloads after
     it runs.
- **Affected specifications:** F-007 (no format change), F-054 (open in workbench, once it exists).
- **Impacted data and APIs:** writes `.clips.json` and `.asm.json` in the existing formats. A
  runtime class may need a small public entry point to be driven without a `World`; any such
  change is listed for approval first.
- **Risks:** the simulator depends on the runtime ASM being usable outside a running scene.
- **Tests:** `ClipsDocumentTest`, `AsmDocumentTest` (round trip, validation errors with index),
  `AsmSimulatorTest` (simulator result equals runtime behaviour for scripted parameter changes),
  and a manual check.
- **Rollout:** editor only. Built-in demos are read-only.

## Goal
Build and debug animations and their state machines with immediate visual feedback, in the exact
JSON the runtime reads.

## Scope
- **Documents:** `ClipsDocument` and `AsmDocument` hold the JSON tree, so unknown keys are rejected
  as the runtime does. Edits go through typed setters and histories (F-048 pattern). Writes are
  atomic.
- **Panels:**
  - **Clip list and properties:** edits with typed widgets.
  - **Preview:** draws frames with libGDX from the sheet texture or atlas, using the same
    `ClipSet` building code as the runtime. Controls: speed 0.25–4×, an onion-skin toggle, and a
    pixel grid.
  - **ASM:**
    - Parameters table; states list; transitions table, with drag to reorder (order matters for
      equal priority).
    - The `when` expression is edited as text, with the runtime's parser errors underlined.
    - The graph view draws states as boxes and transitions as arrows. Positions are kept in the
      editor workspace, not in the asset.
  - **Simulator:**
    - Widgets per parameter, and Fire for triggers.
    - It shows the current state, the time in that state, the last transition taken and why.
    - It drives a headless `AnimationStateMachine` with the edited definition, stepping at 60 Hz.
- **Make Clips** button, and a reload after file changes made outside the editor.

## Non-goals
- No sprite-sheet slicing or atlas packing (later, with a tested import/export contract).
- No Aseprite file editing. Aseprite JSON import stays `makeClips`.
- No skeletal animation. No storing node positions in `.asm.json`.

## User-facing behaviour
- **Opening `asm.frog`** (platformer demo): the states show in the graph. Setting `grounded` on
  and `speedX` 1.0 moves the machine to `run`, and the preview plays the run clip. Firing `hit`
  jumps to `hit`, then returns when the clip finishes.
- **A typo in `when: "groundd"`** underlines the condition with "unknown parameter 'groundd'
  (transition 1)".

## API sketch
```java
// tools/editor (package-private)
final class ClipsDocument { static ClipsDocument load(Path f); List<String> clipIds(); ClipsDocument update(String clip, JsonValue fields); String toJson(); List<String> validate(AssetLookup assets); }
final class AsmDocument   { static AsmDocument load(Path f); /* parameters, states, transitions edits */ String toJson(); List<String> validate(ClipsDocument clips); }
final class AsmSimulator  { AsmSimulator(AsmDocument asm, ClipsDocument clips); void set(String param, Object value); void fire(String trigger); void step(float dt); String state(); String lastTransitionReason(); }
final class ClipPreview implements Disposable { void show(ClipsDocument clips, String clipId, Path assetsDir); void draw(float w, float h, float dt); }
```

## Data model
`.clips.json` and `.asm.json` as defined by F-007, unchanged. Editor-only graph node positions are
stored in the workspace state (F-041), keyed by asset id.

## Dependencies
None new.

## Lifecycle/resource ownership
Preview textures are owned by `ClipPreview` and disposed on close or switch. Simulators are plain
objects.

## Error handling
- Parser errors show per field and block saving only when the runtime would reject the file.
- A missing sheet texture shows a placeholder and a problem.

## Performance considerations
The preview draws one sprite per frame, and the simulator steps one state machine. Both are
negligible.

## Worked example
1. Open `demo-platformer` › `asm.frog` read-only, and use the simulator as above.
2. In a generated game, run Make Clips on an Aseprite export, open the clips, and change the run
   clip's duration. The preview updates.
3. Create `asm.player` with idle and run plus one transition, and test it in the simulator. Save,
   then put an `Animator` on an entity, and press F5.

## Acceptance criteria
- Clips and ASM files saved by the editor load in the runtime unchanged in meaning (round-trip
  test).
- Validation messages match the runtime's.
- The simulator follows the runtime's transition rules (priorities, `*`, triggers reset, minTime,
  exitTime, exitOnFinish), shown by tests that compare against the runtime class.
- The editor tests, `verifyModuleDependencies` and `:ember-android:assembleRelease` pass.

## Tests
- `ClipsDocumentTest`, `AsmDocumentTest`: round trips of demo files, edits, and validation.
- `AsmSimulatorTest`: scripted parameter sequences against expected state sequences, taken from
  the runtime's own tests.
- Manual: the worked example.

## Risks/open questions
- **Runtime reuse:** if `AnimationStateMachine` cannot run without a `World`/`Animator`, the
  implementation proposes the smallest public hook (for example a static "evaluate" helper) for
  approval. It does not copy the logic.
- **Graph editing** (dragging new transitions between boxes) is left for a follow-up. Transitions
  are added in the table in this task.
- **Decisions after Phase E:** none expected.
