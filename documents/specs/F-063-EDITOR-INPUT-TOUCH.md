# F-063 — Editor Input Bindings and Touch Controls

- Status: Implemented (approved 2026-12-09, decisions 1A–5A; I-1372 done 2026-12-09)
- Phase: 7 (editor Phase G)
- Module / package:
  - `tools/editor`: new package `dev.ember2d.editor.input` (document, history, panel, preview,
    checks), plus `app` (tab, menus) and `assets` (open target);
  - with decisions 2A and 3A, `ember-core` `dev.ember2d.input` (two small read-only additions);
  - with decision 5A, a new feature demo `demos/demo-input`.
- Depends on: ADR-027, F-005 (actions, axes, contexts, `input.json`, `InputBindings`), F-022 and
  I-225/I-320 (touch controls, D-pad, aim stick, safe area, `TouchLayout`), F-054 (Assets panel),
  F-062 (screen profiles in `UiScreen`), F-048 (undo pattern).
- Tasks: I-1372 (second Phase G slice)

## Change request
- **Motivation:** the Phase G plan asks to "edit action bindings, contexts and touch-control layouts
  using existing input contracts; preview touch targets and safe areas for supported screen
  profiles". Today `input.json` is edited by hand, and touch controls can only be moved inside the
  running Android game (`TouchLayoutEditor`), which saves per player in settings, not in the asset.
- **Findings in the code (2026-12-09), which correct the first draft:**
  - **Touch positions are density-independent pixels (dp) from screen edges, not virtual units:**
    joystick and D-pad from the left/bottom; buttons and aim stick from the right/bottom (a button
    with negative `y` is measured from the top). The runtime multiplies by the screen density and adds
    the safe-area insets (`TouchControls.stickHomeX` = `insetLeft + x * density`). So a control can
    never sit *in* the notch; what can go wrong on a phone is a control that leaves the screen, crosses
    the screen's middle, or overlaps another control.
  - **There is also a D-pad** (`touchControls.dpad`, I-225; a game has a joystick or a D-pad, not
    both), and the aim stick has `fire` and `fireAt`.
  - **The binding name table is internal** (`input.internal.InputNames.all()`); there is no public
    list. The editor must not import `internal` packages (ARCHITECTURE rule 11).
  - **The runtime's touch drawing is not reusable as is:** `app.TouchControlsOverlay` is
    package-private and draws from the internal `TouchControls`, which needs a live `Input`. The
    placement math (dp → pixels, insets, the player's moved/scaled layout) lives inside
    `TouchControls`.
  - Seven demos have `touchControls` (ai, gold-in-shadows, physics-platformer, platformer, rpg,
    scene-settings, shooter); twenty `input.json` files exist in `demos/`.
- **Affected specifications:** F-005, F-022 (no format change). ADR-027 (editor scope) unchanged.
- **Impacted data and APIs:** `input.json` written in its existing format; two read-only additions
  to `dev.ember2d.input` with decisions 2A/3A. Player-saved layouts are not touched.

## Goal
Set up the controls for keyboard, mouse, gamepad and touch in one place, see the touch controls on
the phones the game targets, and be told about conflicts and controls that do not fit before running
the game.

## Decisions (for approval)
1. **Where the editor lives:**
   - **A (recommended):** an **Input** tab like the Material and UI Layout tabs: opened by
     File › Open Input Bindings, from the Assets panel (**Open in Input tab** for the `input` asset)
     and a double-click. Left: contexts, actions, axes and bindings; right: Touch settings and the
     touch preview. One tab per game.
   - **B:** a dockable panel that always shows the open game's `input.json`.
2. **Binding names for the pickers and checks:**
   - **A (recommended):** a public, read-only `InputBindings.inputNames()` (every binding name,
     sorted, from the runtime's own table) and `InputBindings.keyName(int keycode)` (a libGDX key
     code's binding name, for Listen). Both delegate to `InputNames`; no behaviour change.
   - **B:** the editor builds its own list from libGDX `Keys` with the same normalisation. Risk: the
     lists drift apart.
3. **Touch preview drawing:**
   - **A (recommended):** move the placement math out of `TouchControls` into a public, read-only
     `dev.ember2d.input.TouchControlsPlacement` (config + screen size + density + insets + optional
     `TouchLayout` → the controls' centres and radii in pixels). `TouchControls` calls it, so the
     game and the editor place controls with the same code. The editor draws circles and labels at
     those places (the runtime's skin drawables are not public; the shapes are plain circles there
     too). Behaviour stays the same: the existing touch tests must pass unchanged.
   - **B:** the editor copies the math. Risk: the preview drifts from the game; no shared test.
4. **Listen (press a key to bind):**
   - **A (recommended):** keyboard keys and mouse buttons. While listening the editor shows
     "Press a key or mouse button… (Esc cancels)", takes the next press through its own libGDX input
     processor, and editor shortcuts are off. Gamepad and touch names are picked from the list.
   - **B:** also gamepads through `gdx-controllers` in the editor (more set-up, a pad must be
     connected; little gain over the list).
5. **Demo:**
   - **A (recommended):** a small feature demo `demos/demo-input`: a dot that walks (`move` axis,
     joystick), dashes (`dash`: Shift, Pad X, a touch button) and jumps (`jump`), with a `ui`
     context; on screen it lists each action's current bindings as the runtime reads them, so an
     edit made in the editor is visible on the next Play. Existing demos are not changed.
   - **B:** no demo; use the seven existing demos read-only.

## Scope
With decisions 1A–5A:
- **`InputDocument`** (`editor.input`): `input.json` as an ordered tree. Load, edit, write. Unknown
  root keys and unknown keys inside `touchControls` are kept as they are (the runtime rejects them;
  Problems shows the runtime's message). Writes are atomic and keep the file's line endings; the
  JSON is written in the layout the demos use (one line per action/axis).
- **Contexts:** list, add, rename, remove (the `gameplay` context cannot be renamed or removed).
- **Actions:** add, rename, remove, move to another context; bindings list per action: add (pick
  from the list or Listen), remove, reorder.
- **Axes:** add a 1D axis (`negative`, `positive`) or a 2D axis (`left`, `right`, `up`, `down`,
  `normalize`); bindings per direction as for actions.
- **Touch thresholds** (`touch`): the six fields with their runtime defaults shown greyed.
- **Touch controls** (`touchControls`): opacity; joystick *or* D-pad (axis, mode `fixed`/`floating`
  for the joystick, `x`, `y`, `radius`, `deadZone` or `diagonals`); aim stick (`axis`, `x`, `y`,
  `radius`, `deadZone`, `fire`, `fireAt`); up to eight buttons (`action`, `label`, `x`, `y`,
  `radius`). Axis and action fields are combos of the file's own axes and actions.
- **Touch preview:** profiles phone landscape (2400×1080, density 2.625, 100 px notch inset on the
  left), phone portrait (the same turned, notch at the top), small phone (1280×720, density 2), and
  tablet (2048×1536, density 2); safe area shaded; controls drawn at their places with their labels;
  the floating joystick's touch area (left half inside the safe area) and the aim stick's area (right
  half) tinted. Dragging a control changes its `x`/`y` in dp (one undo step per drag).
- **Checks, in Problems and next to the item:**
  - the runtime's own parse errors (`InputBindings.parse`, messages unchanged);
  - **conflicts:** one binding used by two actions, or an action and an axis direction, in the same
    context ("F is bound to fire and reload in gameplay"); the same binding in different contexts is
    allowed and not marked;
  - **touch fit, per profile:** a control partly off the screen; a control that crosses the middle
    of the screen (left-side controls past the middle, right-side past it); two controls that
    overlap; a button whose action or a stick whose axis no longer exists;
  - empty actions (no bindings) as information, not errors.
- **Undo/redo** per tab (bounded, as F-048), dirty marker, Save (`Ctrl+S`), close prompt.
- **Built-in demos:** editable to try things, never saved (demo editing rule), as the other tabs.
- **Play** keeps working as now: the game reads `input.json` from the assets, and hot reload already
  applies a saved `input.json` to a running dev game (`HotReload.applyBindings`).

## Non-goals
- New input features (combos, hold-to-repeat, chords).
- Editing a player's saved touch layout (`TouchLayout` in settings) or the in-game layout editor.
- A gamepad mapping database; gamepad Listen (decision 4B).
- Drawing the runtime's skin images in the preview.

## User-facing behaviour
- **Opening `demo-shooter`'s input:** gameplay lists `fire` = `MOUSE_LEFT`, `SPACE`, … and the touch
  preview shows the floating joystick area on the left, the aim stick base 150 dp from the right and
  110 dp from the bottom, and the `R` and `II` buttons.
- **Conflict:** adding `F` to `fire` while `reload` already has `F` marks both rows red and Problems
  says "Input: F is bound to fire and reload in gameplay".
- **Touch fit:** on Phone portrait a button at `x: 300` crosses the middle of a 1080-px-wide screen
  (300 dp × 2.625 = 788 px from the right): "Input: button R crosses the middle of the screen on
  Phone portrait". Dragging it right clears the warning.

## API sketch
**Runtime (`ember-core`, decisions 2A and 3A):**
```java
// dev.ember2d.input.InputBindings (@PublicApi), additions
/** Every binding name the runtime accepts (keys, mouse, touch gestures, gamepad), sorted. */
public static List<String> inputNames();
/** The binding name of a libGDX key code, or null when it has none. */
public static String keyName(int keycode);

// dev.ember2d.input.TouchControlsPlacement (@PublicApi, new)
public final class TouchControlsPlacement {
    /** A placed control: its name (joystick, dpad, aimStick, button0..7), centre and radius in pixels (y up). */
    public record Placed(String name, String label, float x, float y, float radius) { }
    /** Where the controls sit on a screen; layout may be null (no player changes). */
    public static List<Placed> place(TouchControlsConfig config, TouchLayout layout, float screenWidth,
            float screenHeight, float density, float insetLeft, float insetTop, float insetRight,
            float insetBottom);
}
// TouchControls keeps its behaviour and uses place(...) for the home positions.
```
**Editor (`tools/editor`, `dev.ember2d.editor.input`):**
```java
final class InputDocument {
    static InputDocument load(Path file) throws IOException;
    List<String> contexts();
    InputDocument withBinding(String context, String action, int index, String name);  // and the other edits
    InputDocument withTouchControl(String control, String field, Object value);
    String toJson();
    List<String> runtimeProblems();          // InputBindings.parse messages, empty when valid
    List<Conflict> conflicts();
}
record Conflict(String context, String binding, List<String> names) { }
record TouchProfile(String id, String label, int width, int height, float density,
                    int insetLeft, int insetTop, int insetRight, int insetBottom) { }
final class TouchFit { static List<String> problems(TouchControlsConfig c, TouchProfile p); }
final class InputPanel { /* the tab: tree, inspector, preview, undo, save */ }
```

## Data model
`input.json` as in F-005 and F-022, unchanged: `version`; `contexts.<name>.actions` and `.axes`;
`touch`; `touchControls` (`opacity`, `joystick` or `dpad`, `aimStick`, `buttons`).

## Dependencies
No new libraries. `tools/editor` uses only public `ember-core` API (`InputBindings`,
`TouchControlsConfig`, `TouchControlsPlacement`, `TouchLayout`).

## Lifecycle/resource ownership
The document and its history live while the tab is open. The preview draws with ImGui's draw list
(no GL resources of its own). Listen installs an input processor only while listening and removes it
on the next press, on Esc, and when the tab closes.

## Error handling
- A file that does not parse as JSON opens read-only with the parser's message.
- A file the runtime rejects still opens; Problems shows every runtime message; Save is allowed only
  when the runtime accepts the result (so the game never gets a file it cannot start with).
- Write failures keep the edits in the tab and report the reason.

## Performance considerations
Small files (tens of bindings). Checks and placement run once per edit, not per frame.

## Worked example
1. In a generated game, add a `dash` action with `L_SHIFT` (Listen) and `PAD_X` (list), and a
   touch button `D` for it, 48 dp from the right and 140 dp from the bottom.
2. Check the four phone profiles: no warnings. Save.
3. Play: Shift dashes. On the Android emulator the `D` button is where the preview shows it.

## Acceptance criteria
- Every `input.json` in `demos/` loads and writes back byte-for-byte (after line-ending
  normalisation), or with only whitespace layout changes listed in the test.
- Every edit produces a file `InputBindings.parse` accepts; conflicts and touch-fit problems are
  shown.
- `TouchControlsPlacement` gives the same pixel positions `TouchControls` used before the move
  (existing touch tests pass unchanged; a new test compares both for every demo config).
- Built-in demos: editable, never saved.
- Passing: editor, ember-core and demo tests, `verifyModuleDependencies`,
  `:ember-android:assembleRelease`, `:demos:demo-input:android:assembleRelease`.

## Tests
- **ember-core:** `TouchControlsPlacementTest` (fixed/floating joystick, D-pad, aim stick, buttons
  from the right and from the top, density, insets, a moved/scaled `TouchLayout`); the existing
  `TouchControls` tests unchanged; `InputBindings.inputNames()`/`keyName` against `InputNames`.
- **Editor:** `InputDocumentTest` (round trip of every demo file, each edit kind, rename/move,
  conflicts, runtime problems), `TouchFitTest` (off-screen, middle, overlap, missing action/axis,
  portrait turn), `InputHistoryTest` (undo/redo, merged drags).
- **Demo:** a headless test that `demo-input`'s actions read their bindings and the touch button
  maps to `dash`.
- **GL check (scripted):** `EditorMain --screenshot … --input` for `demo-shooter` and
  `demo-input` (one picture of the tab with the phone landscape preview).
- **Manual (for the developer):** Listen, drag in the preview, and the worked example on the
  Android emulator.

## Risks/open questions
- **Decision 3A touches runtime code** (`TouchControls`): kept to moving the home-position math, with
  the existing tests as the guard.
- **Profile densities are assumptions** (2.625, 2): real devices vary; the preview names the
  density it uses.
- **Keeping unknown keys** means a file the runtime rejects can still be edited; Save stays blocked
  until it is valid.
- **Listen and ImGui:** the editor's own key handling must ignore the press that is captured; tested
  manually.

## Implementation notes (2026-12-09, I-1372)
- **Runtime (2A, 3A):** `InputBindings.inputNames()` and `InputBindings.keyName(int)`; the public
  `dev.ember2d.input.TouchControlsPlacement` (`place(...)` returns `Placed(name, button, label, x, y,
  radius)`, plus per-control helpers). `TouchControls` delegates its home positions and radii to it.
  Tests: `TouchControlsPlacementTest`, and `TouchControlsPlacementParityTest`, which checks every demo
  config against `TouchControls` on a notched screen. The existing touch tests are unchanged and pass.
- **Editor (`dev.ember2d.editor.input`):**
  - `InputDocument`: immutable, holds a `JsonTree`, edits by context/action/axis/touch path. Renaming
    an action or axis also renames it in touch buttons, `aimStick.fire` and the stick axes.
  - `TouchProfile`: four profiles. `TouchFit` checks off the safe area, a stick crossing the middle,
    and overlap.
  - `InputHistory`, `InputPanel`.
  - In `app`: one Input tab per game, File › Open/Save/Close Input Bindings, Edit › Undo/Redo, Ctrl+S,
    the close and exit prompts, Problems, and Save All.
  - `AssetsPanel.OpenTarget.INPUT` ("Open in Input tab"); double-click on `input.json` also opens it.
  - `EditorMain --screenshot … --input` writes `input.png`.
- **Shared writer:** the F-058 layout-keeping JSON writer moved from `AnimationDocument` into
  `editor.io.JsonLayout`, so the Animation and Input tabs write files the same way. The animation tests
  are unchanged and pass.
- **Demo (5A):** `demos/demo-input`.
  - A dot moves with `move` (keys, pad, floating touch joystick), dashes with `dash` (`L_SHIFT`, `K`,
    `PAD_X`, touch button D) and jumps with `jump` (`SPACE`, `J`, `PAD_A`, touch button J). It also has
    a `ui` context.
  - The top left lists the live bindings; they update after a save in a dev run.
  - `InputDemoTest` (3 tests).
- **Deviations:**
  - **Round trip:** four demo files wrap lines by hand inside one-line objects (`demo-gold-in-shadows`,
    `demo-physics-platformer`, `demo-platformer`, `demo-tile-shapes`). They load with the same values
    but are written back without those hand breaks. The test lists them and checks that only whitespace
    differs. Every other demo file writes back byte for byte.
  - **Listen** polls libGDX's `Gdx.input.isKeyJustPressed` / `isButtonJustPressed` each frame instead
    of installing an `InputProcessor`. ImGui's GLFW callbacks chain to libGDX's, so this sees the same
    keys and changes no input wiring. While listening, the editor's shortcuts are off.
  - **Placed names:** buttons carry their index in `Placed.button` and their action as `name`, not the
    `button0..7` names in the sketch.
  - **Touch fit:** a missing action or axis is the runtime's own parse problem, so `TouchFit` does not
    repeat it. Fit checks run only once the file parses.
  - **Preview profile:** kept per tab, not saved in the workspace file.
  - **Double-click** opens only `input.json`. Other assets keep their existing behaviour.
- **GL check run 2026-12-09:** `EditorMain --screenshot … --input` for `demo-shooter` and `demo-input`.
  Both pictures show the tab with the phone (landscape) preview, the notch inset shaded, and the
  controls placed as the game places them.
