# F-063 — Editor Input Bindings and Touch Controls

- Status: Draft (awaiting approval; I-1372)
- Phase: 7 (editor Phase G)
- Module / package: `tools/editor`
- Depends on: ADR-027, F-005 (input actions, `input.json`, `InputBindings`), F-022 (touch controls,
  `touchControls`, safe area, `TouchLayoutEditor`), F-050 (preview rendering)
- Tasks: I-1372 (second Phase G slice)

## Change request
- **Motivation:** The Phase G plan asks to "edit action bindings, contexts and touch-control layouts
  using existing input contracts; preview touch targets and safe areas for supported screen
  profiles". `input.json` is edited by hand today. Touch layouts can be moved only inside the
  running Android game (`TouchLayoutEditor`, saved per player in settings, not in the asset).
- **Requirement change:**
  1. **Input editor** for the game's `input.json`:
     - **Contexts** (gameplay, ui…) contain **actions**, each with a list of bindings, and
       **axes**, each with left, right, up and down binding lists.
     - **Adding a binding:** pick from the runtime's key, mouse and pad names, or press "Listen"
       and press a key or button.
     - **Conflicts:** two actions in one context bound to the same key are marked.
  2. **Touch section** (`touch` thresholds and `touchControls`): opacity, joystick (axis, mode,
     radius, deadZone, position), aim stick, and buttons (action, label, x, y, radius).
  3. **Touch layout preview:**
     - phone profiles (portrait and landscape, with and without a notch) at the game's virtual
       resolution;
     - controls drawn as the runtime draws them, and dragged to move;
     - the safe area shaded, and controls outside it flagged.
  4. **Validation** with `InputBindings`' own parser: unknown key names, unknown sections, axes
     without directions. The messages are the runtime's.
- **Affected specifications:** F-005 and F-022 (no format change).
- **Impacted data and APIs:** writes `input.json` in the existing format. Player-saved layouts
  (settings) are not touched.
- **Risks:** the "Listen" capture under the ImGui host must not trigger editor shortcuts. It uses a
  modal capture state.
- **Tests:** `InputDocumentTest` (round trip of every demo `input.json`, edits, conflicts),
  `TouchLayoutMathTest` (profile scaling, safe-area checks), and a manual check including the
  Android emulator.
- **Rollout:** editor only. Built-in demos are read-only.

## Goal
Set up controls for keyboard, mouse, gamepad and touch in one place, and see the touch layout on
the phones the game targets.

## Scope
- **`InputDocument`:**
  - The JSON tree. Unknown keys are rejected as by the runtime.
  - Order is kept, so diffs stay small. Writes are atomic, and there is a history.
- **Binding names:** taken from the runtime's binding name table, read through
  `InputBindings`' public parse/validate entry. If no public list exists, a minimal read-only
  accessor is proposed for approval.
- **Touch preview:**
  - Uses the runtime's touch control drawing code when it can run outside a game; otherwise it
    draws matching shapes (see Risks).
  - Coordinates follow the runtime's convention: virtual units from the corner the runtime uses,
    and the `floating` joystick mode drawn as its activation area.
- **Validation and Problems:** each problem names the context, action or control.

## Non-goals
- No new input features (for example combos or hold-to-repeat).
- No editing of a player's saved touch layout.
- No gamepad mapping database.

## User-facing behaviour
- **Opening `demo-ai`'s input:** gameplay shows `fire` = Mouse Left, Space. Adding `F` to `fire`
  and also to `reload` marks both red: "F is bound to fire and reload in gameplay".
- **Touch, phone landscape with a notch:** the aim stick sits partly in the notch. A warning shows,
  and dragging it inward clears the warning.

## API sketch
```java
final class InputDocument { static InputDocument load(Path f); List<String> contexts(); /* action/axis/binding edits */ InputDocument withTouchControl(TouchControlEdit e); String toJson(); List<String> validate(); List<Conflict> conflicts(); }
record Conflict(String context, String binding, List<String> actions) { }
record ScreenProfile(String name, int width, int height, Insets safeArea) { }
final class TouchLayoutMath { static Rectangle controlBounds(JsonValue control, ScreenProfile p, float virtualW, float virtualH); static boolean insideSafeArea(Rectangle r, ScreenProfile p); }
```

## Data model
`input.json` as in F-005 and F-022, unchanged:
- `version`;
- `contexts.<name>.actions` and `.axes`;
- `touch`;
- `touchControls` (opacity, joystick, aimStick, buttons).

## Dependencies
None new.

## Lifecycle/resource ownership
The document and history live while the tab is open. The preview owns its GL resources.

## Error handling
Runtime parser messages are shown. Saving is blocked only when the runtime would reject the file.

## Performance considerations
Trivial.

## Worked example
1. In a generated game, add a `dash` action (Shift and Pad X) and a touch button for it.
2. Check it in the phone profiles, save, and run on desktop and on the Android emulator. The
   button appears and works.

## Acceptance criteria
- Every demo `input.json` round-trips.
- Edits produce files the runtime accepts. Conflicts and safe-area problems are shown.
- The touch preview positions match the emulator for the same profile (manual, screenshots).
- The editor tests, `verifyModuleDependencies` and `:ember-android:assembleRelease` pass.

## Tests
- `InputDocumentTest`, `TouchLayoutMathTest`.
- Manual: the worked example on desktop and the emulator.

## Risks/open questions
- **Reusing the runtime's touch drawing:** if it is tied to a live `Input`, the editor draws
  equivalent shapes from the same numbers, and a screenshot comparison checks them.
- **The binding name list** may need a small public accessor in `ember.input`. It is proposed
  during implementation if needed.
