# F-062 — UI Layout Data (`ember.ui`) and Editor UI Layout Editor

- Status: Draft (awaiting approval; I-1371). **Needs a decision first** (see Risks/open questions):
  layouts as data loaded by a small `ember.ui` adapter (this spec's recommendation), or emitted as
  Java source.
- Phase: 7 (editor Phase G)
- Module / package: `ember-core` (`ember.ui`, new `UiLayout` loader), `tools/asset-tools`
  (manifest rule), `tools/editor`
- Depends on: ADR-027, F-012 (game UI, Scene2D, `Ui`, `UiSkins`), F-022 (safe area), F-025
  (strings), F-005 (UI input context), F-050 (preview rendering)
- Tasks: I-1371 (first Phase G slice)

## Change request
- **Motivation:** The Phase G plan asks for "a constrained visual layout editor for existing
  Scene2D widgets and skins", and requires approving the representation first. Game UI is built in
  Java today (`Ui`, `MenuList`, `HudBar`, `HudCounter`, `DialogueBox`, `ConfirmDialog`…). The editor
  cannot read or write it.
- **Requirement change (recommended option):**
  1. **New runtime data format `*.ui.json`** (manifest type `ui`, id `ui.<name>`). It describes a
     tree of a small set of Scene2D widgets with skin styles, anchors and padding, string keys
     (F-025), and action names for buttons.
  2. **`ember.ui.UiLayout`** loads it into Scene2D actors on the game's `Ui` stage. The game looks
     up widgets by `name` to bind data and behaviour in code. Buttons fire named events.
     - Validation lists every problem with file and path, and the file has a `version` with a
       migration hook, as prefabs do.
  3. **Editor:**
     - a UI Layout editor with a widget palette (the small set), a hierarchy, and an Inspector of
       typed properties;
     - a preview using the real `UiLayout` and skin at chosen screen profiles, with safe-area
       insets;
     - a language switcher for string keys.
- **Affected specifications:**
  - F-012 (new data path beside code UI; code UI keeps working);
  - F-008 (new manifest type);
  - F-025 (string keys in layouts);
  - TECHNICAL_DECISIONS (a short ADR for the new format).
- **Impacted data and APIs:** a new public `UiLayout` API and a new file format. It is Android-safe
  (Scene2D and libGDX `Json` only).
- **Risks:**
  - Scope creep into a full UI system. This is held by a fixed widget list and no custom
    widgets in v1.
- **Tests:**
  - `UiLayoutTest` (headless: every widget and property, validation problems, version);
  - asset-tools rule test;
  - `UiLayoutDocumentTest` (editor round trip);
  - a new feature demo `demo-ui-layout` (desktop and Android), as the demo policy requires.
- **Rollout:** additive. Existing games are unchanged.

## Goal
Lay out menus and HUDs visually, see them at phone and desktop sizes, and load the same layout in
the game.

## Scope
- **Widget set v1:**
  - containers: `Table` (rows and cells with expand, fill, align, pad, colspan), `Stack` and
    `Container`;
  - widgets: `Label`, `TextButton`, `ImageButton`, `Image`, `ProgressBar`, `Slider`, `CheckBox`
    and `ScrollPane`.
  - Each widget takes a skin style name.
- **Common properties:** `name`, `visible`, `fillParent` (root), `touchable`, and `safeArea` (pad
  the root by the F-022 insets).
- **Text:** `text` is either `{"key": "menu.play"}` (resolved through `Strings`, and updated on
  `LanguageChanged`) or a literal.
- **Actions:** `TextButton` and `ImageButton` have `event` (a string). `UiLayout` publishes
  `UiLayoutEvent(layoutId, event)` on the event bus when clicked, or when the UI context's confirm
  action fires on a focused button (F-005 UI navigation).
- **Runtime API:**
  - `UiLayout.load(assets, skin, strings, events, id)` returns a root `Actor`.
  - `UiLayout.find(root, name, type)` finds a named widget, for code to bind data.
- **Editor:**
  - Documents: `*.ui.json`, with history, atomic save and New Layout.
  - Palette: drag widgets into the hierarchy or the preview.
  - Inspector: typed fields per widget. The style combo is filled from the skin JSON, and the
    string key combo from `strings.<default>`.
  - Preview profiles: desktop 1280×720, phone 1080×2400 with notch insets, and tablet 4:3, at the
    game's virtual resolution and the `UiViewport` rules.
  - Problems: unknown style, missing string key, missing image region.

## Non-goals
- No custom or game-specific widgets in v1. Games add those in code under a named placeholder
  `Container`.
- No animation or tween authoring. No data binding language. No Java code generation (unless that
  option is chosen instead).
- No changes to existing UI classes' behaviour.

## User-facing behaviour
- **New Layout `ui.main_menu`:** add a Table with a Label (key `menu.title`) and three TextButtons
  (events `play`, `options`, `quit`). In the phone preview with a notch, the table stays inside the
  safe area. Switching the preview language to `de` shows German text.
- **In the game:** `UiLayout.load(…, "ui.main_menu")` and subscribe to `UiLayoutEvent`. Pressing
  Play starts the game.

## API sketch
```java
// ember-core, dev.ember2d.ui
public final class UiLayout {
    public static Actor load(Assets assets, Skin skin, Strings strings, EventBus events, String layoutId);
    public static <T extends Actor> T find(Actor root, String name, Class<T> type);   // throws with the layout id if missing
    public static void setVersion(int version); public static void addMigration(int from, UnaryOperator<JsonValue> step);
}
public record UiLayoutEvent(String layoutId, String event) { }
public final class UiLayoutException extends RuntimeException { /* file + problem list */ }

// tools/editor
final class UiLayoutDocument { static UiLayoutDocument load(Path f); /* tree edits */ String toJson(); List<String> validate(SkinInfo skin, Set<String> stringKeys); }
final class UiLayoutPreview implements Disposable { void show(UiLayoutDocument doc, ScreenProfile profile, String language); }
```

## Data model
```json
{ "version": 1, "skin": "skin.ui",
  "root": { "type": "Table", "fillParent": true, "safeArea": true, "children": [
    { "type": "Label", "name": "title", "style": "title", "text": {"key": "menu.title"}, "cell": {"padBottom": 24, "row": true} },
    { "type": "TextButton", "name": "play", "text": {"key": "menu.play"}, "event": "play", "cell": {"width": 240, "row": true} }
  ] } }
```
- Unknown keys are errors.
- R8 keep rules: none needed, because no reflection is used (types are mapped by name in a switch).

## Dependencies
None new.

## Lifecycle/resource ownership
- The runtime's actors belong to the game's `Ui` stage. The layout asset is reference-counted like
  other assets.
- The editor preview owns its own stage, skin and textures.

## Error handling
`UiLayoutException` lists every problem with file and path, the same style as prefabs and scenes.

## Performance considerations
Loaded once per screen. No per-frame cost beyond Scene2D's own.

## Worked example
Above, plus `demo-ui-layout`: a main menu and a HUD from layouts, running on desktop and in the
Android emulator.

## Acceptance criteria
- `UiLayout` loads every v1 widget and property (headless tests), and reports all problems
  together.
- The editor round-trips layouts value by value.
- The editor preview matches the game for the demo's layouts at two profiles (screenshots in the
  notes).
- `demo-ui-layout` runs on desktop and in a minified Android release.
- The ember-core and editor tests, architecture tests, `verifyModuleDependencies` and
  `:ember-android:assembleRelease` pass.

## Tests
- `UiLayoutTest`, asset-tools rule test, `UiLayoutDocumentTest`, `demo-ui-layout` smoke test.
- Manual: desktop and the Android emulator.

## Risks/open questions
- **Decision (blocks the task):** data plus a `UiLayout` adapter (recommended), or Java source
  generation?
  - With **data**, the editor can read the layout back and the game can hot-reload it.
  - With **Java source**, there is no runtime change, but editing back from code is not possible,
    so it would be a one-way generator.
- **ADR:** the new runtime format needs a short ADR (ADR-028) if the data option is chosen. It
  would be written with this task.
- **Widget list:** is the v1 set right for your games? Add or remove before approval.
