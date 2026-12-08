# F-068 — Editor Look and Feel

- Status: Implemented (approved 2026-12-08, options 1A, 2A, 3A, 4A, 5A; I-1311 done 2026-12-08)
- Phase: 7 (editor Phase B shell polish)
- Module / package: `tools/editor` — `dev.ember2d.editor.app` (theme, fonts, toolbar), new
  `dev.ember2d.editor.ui` (theme, icons, small widgets); resources under
  `tools/editor/src/main/resources/dev/ember2d/editor/fonts/`
- Depends on: ADR-027, F-041 (workbench), F-044 (shell layout, status bar), I-1310 (system UI font, theme)
- Tasks: I-1311 (developer request 2026-12-08)

## Change request
- **Motivation:** The developer asked for a more modern look and feel. Today the editor uses the
  system font (Segoe UI, Arial, DejaVu), one dark palette with an orange accent, text-only buttons
  and menus, a dock layout rebuilt at every start, and one fixed size.
- **Requirement change:**
  1. **Fonts:** a bundled UI font and a monospace font for JSON, shader text, logs and Task Output,
     the same on every OS (decision 1).
  2. **Icons:** an icon font merged into the UI font, used on the toolbar, menus, panel tabs, tree
     rows and file types (decision 2).
  3. **Themes:** a refined dark theme and a light theme, chosen in View › Theme and remembered
     (decision 3).
  4. **UI scale:** View › UI Scale (80–150 %) and `Ctrl+=` / `Ctrl+-` / `Ctrl+0`, remembered.
  5. **Toolbar:** one row under the menu with Save, Undo/Redo, Play / Pause / Step / Stop, the open
     game's name and a task indicator.
  6. **Layout memory:** the dock layout and the open panels are kept between sessions (decision 4).
  7. **Styling pass:** spacing, rounding, borders, hover and selection colours, tab and header
     styles, status bar and empty-panel messages, applied the same way in every panel.
- **Affected specifications:** F-044 (menus, status bar, layout reset), F-041 (workspace file gains
  UI settings).
- **Impacted data and APIs:** editor only. `~/.ember2d/editor/workspace.json` gains a `ui` block;
  a new `~/.ember2d/editor/layout.ini`. No runtime, game or build-output change.
- **Risks:** a look is a matter of taste. Screenshots from an automated run (Tests) are given to the
  developer before the task is called done.
- **Rollout:** editor only.

## Goal
The editor looks and feels like a current desktop tool: crisp text, clear hierarchy, icons where
they help, a theme to suit the room, and a layout that stays as the developer left it.

## Scope
### Fonts (decision 1)
- UI text: **Inter** (SIL Open Font License 1.1), Regular and SemiBold (headings, selected tab).
- Monospace: **JetBrains Mono** (OFL 1.1), for the JSON and shader text fields, Task Output, Raw
  JSON component editors, the text preview and the log viewer.
- The `.ttf` files live in the editor's resources with their licence texts. They are loaded from
  the classpath; the system-font lookup becomes the fallback if a resource is missing.
- ImGui 1.92 renders fonts at any size, so scale changes need no atlas rebuild.

### Icons (decision 2)
- **Lucide** icon font (ISC licence), merged into the UI font, so an icon is a character in any
  label: `Icons.PLAY + " Play"`.
- A small `Icons` class holds the code points used; nothing else in the editor knows the font.
- Where icons appear:
  - toolbar buttons (with tooltips and shortcuts);
  - menu items for the common actions (Open, Save, Undo, Redo, Play, Stop, Import, Refresh…);
  - panel tab titles (Workspace, World, Prefabs, Assets, Scene View, Inspector, Problems…);
  - tree and list rows: folders, file types in Assets, entities, prefabs, map layers;
  - state marks: unsaved dot, error, warning, missing.

### Themes (decision 3)
- `ui.Theme` builds an `ImGuiStyle` from a palette of about 14 named tokens (background levels,
  text levels, border, accent, accent-hover, selection, success, warning, error).
- **Dark** (default): neutral grey surfaces with three elevation levels (menu and toolbar, panels,
  fields), the Ember orange as the single accent for focus, active tab, checkmarks and drag
  targets, softer borders, row hover.
- **Light**: the same tokens with light surfaces.
- Status colours (warning, error, missing, unsaved) come from the theme, replacing the colours now
  written inline in about 40 places (`textColored(1f, 0.45f, 0.4f, …)` and similar).
- Style: 6 px rounding for windows, frames, popups and tabs; no frame borders; 1 px window and
  separator lines; slightly larger padding; scrollbars 12 px.

### UI scale
- View › UI Scale: 80, 90, 100, 110, 125, 150 %, plus `Ctrl+=`, `Ctrl+-` and `Ctrl+0`.
- Uses `ImGuiStyle.FontScaleMain` and scales spacing; the screen's DPI is still applied on top.

### Toolbar
- One row, docked above the dock space:
  - left: **Save** (`Ctrl+S`), **Undo**, **Redo**, each disabled when it does nothing;
  - centre: **Play** (`F5`), **Pause**, **Step**, **Stop** (`Shift+F5`), as in the Scene panel today,
    with the running state highlighted;
  - right: the open game's name, and a spinner with the task name while a Gradle task runs.
- The buttons call the same actions as the menus; no new behaviour.

### Layout memory (decision 4)
- ImGui keeps the dock layout and window sizes in `~/.ember2d/editor/layout.ini`. The default
  layout (F-044) is built only when the file is missing, or by View › Reset Layout.
- Which panels are open is saved in `workspace.json` with the theme and scale.

### Styling pass
- Panel headers use the SemiBold font; empty panels show an icon and one dimmed line ("No ECS World
  open…") centred.
- The status bar gets the icon marks, the theme's colours and a little more height.
- No panel's behaviour, labels or layout logic changes, apart from icons added before labels.

### Screenshot run (for review and tests)
- `EditorMain` accepts `--screenshot <folder>` with `--project <repo> --game <name>`: it opens the
  game, renders a few frames, writes `dark.png` and `light.png` (each at 100 % and 125 %), and
  exits. Used by the developer review and by a smoke test; not shown in menus.

## Non-goals
- A custom window frame or title bar (the OS frame stays).
- Animations and transitions, a command palette, or user-editable colour themes.
- Changing what any panel does, its shortcuts, or its layout inside the panel.
- Icons in the game runtime or the in-game devtools.

## User-facing behaviour
- On first start after the update: the dark theme, Inter at 100 %, the default layout, a toolbar.
- View › Theme › Light switches at once; restarting keeps Light.
- `Ctrl+=` twice makes everything 125 %; restarting keeps it.
- Moving the Inspector to the left and restarting keeps it on the left; View › Reset Layout puts
  it back.
- The Assets tree shows a picture icon for textures, a music note for audio, a map icon for maps,
  a cube for prefabs and a brace icon for JSON.

## API sketch
```java
// dev.ember2d.editor.ui
public final class Theme {
    public enum Kind { DARK, LIGHT }
    public record Palette(int bg0, int bg1, int bg2, int border, int text, int textDim,
                          int accent, int accentHover, int selection, int success, int warning, int error) { }
    public static Palette palette(Kind kind);
    public static void apply(ImGuiStyle style, Kind kind, float scale);
    public static void warning(String text);     // textColored with the theme's colours
    public static void error(String text);
}
public final class Fonts {
    public record Loaded(ImFont ui, ImFont uiBold, ImFont mono) { }
    public static Loaded load(ImGuiIO io);        // classpath fonts + merged icons; system fallback
    public static void mono(Runnable body);       // push/pop the mono font
}
public final class Icons {                        // code points of the Lucide glyphs used
    public static final String PLAY = "\uE..."; /* … about 40 */
    public static String forAsset(String type, String path);
}
public final class Toolbar { static void draw(Actions actions, ToolbarState state); }

// dev.ember2d.editor.project.WorkspaceStore.WorkspaceState gains:
public record UiSettings(Theme.Kind theme, int scalePercent, Set<String> openPanels) { }
```

## Data model
`workspace.json` (schema version stays 1; the block is optional and defaults apply when absent):
```json
"ui": { "theme": "dark", "scale": 100, "panels": ["Workspace", "World", "Assets", "Inspector"] }
```
`layout.ini` is ImGui's own format, written by ImGui.

## Dependencies
- No new Gradle dependency.
- Bundled font files (decisions 1 and 2), recorded in the register in `TECHNICAL_DECISIONS.md` as
  bundled editor resources with their licences:
  - Inter 4.x, `Inter-Regular.ttf`, `Inter-SemiBold.ttf` (OFL 1.1);
  - JetBrains Mono 2.x, `JetBrainsMono-Regular.ttf` (OFL 1.1);
  - Lucide, `lucide.ttf` (ISC).
  They are downloaded once from the projects' GitHub releases during implementation, with the
  developer's go-ahead for each download (file, source and size stated first).

## Lifecycle/resource ownership
- Fonts load once in `create()`; ImGui owns the atlas. Theme and scale changes only change the
  style. `layout.ini` is written by ImGui when the layout changes and on exit.

## Error handling
| Case | Result |
| --- | --- |
| A bundled font is missing or unreadable | Falls back to the system font (today's behaviour); icons show as their label only; a warning in the log (F-069) |
| `layout.ini` is broken or from an older layout | ImGui ignores what it cannot read; View › Reset Layout rebuilds it |
| `ui` block has unknown values | Defaults for those values; the rest of `workspace.json` loads |

## Performance considerations
- Three font faces plus about 40 icon glyphs: a few hundred KB of atlas, built once.
- Theme switch: one style rewrite. No per-frame cost beyond today's.

## Worked example
1. Start the editor, open `demo-platformer`: dark theme, toolbar with Play.
2. View › Theme › Light; `Ctrl+=` once (110 %).
3. Drag Problems next to the Inspector. Quit and restart: light, 110 %, Problems still there.
4. View › Reset Layout: the default layout returns; theme and scale stay.

## Acceptance criteria
- Both themes and every scale draw every panel without overlapping or clipped toolbar items
  (checked in screenshots at 100 % and 125 %).
- Theme, scale, open panels and dock layout survive a restart; Reset Layout restores F-044's layout.
- The editor starts and works with the font resources removed (fallback).
- No change to panel behaviour: all existing editor tests pass unchanged.
- `tools/editor` tests, `verifyModuleDependencies` and `:ember-android:assembleRelease` pass.

## Tests
- `ThemeTest`: both palettes set every `ImGuiCol` the editor uses; text-on-background contrast at
  least 4.5:1 for body text in both themes.
- `FontsTest` (headless ImGui context, no window): the bundled fonts load, every `Icons` code point
  exists in the merged font, and loading falls back when a resource is missing.
- `WorkspaceStoreTest`: the `ui` block round-trips; missing and unknown values use defaults.
- `ToolbarTest` (headless ImGui context): the toolbar draws for idle, running and paused states, and
  each button calls its action.
- Screenshot smoke run (`--screenshot`) on `demo-platformer`, both themes, 100 % and 125 %; the PNGs
  are attached to the completion report for the developer to judge.
- **Manual (not run, listed in the report):** the look itself, on the developer's screen and DPI.

## Risks/open questions
1. **Fonts.**
   - Option A (**recommended**): bundle Inter + JetBrains Mono (OFL). Same look on every OS,
     designed for screens; about 1 MB of resources in a build-time tool.
   - Option B: system fonts only (Segoe UI Variable / Cascadia Mono on Windows, SF on macOS,
     Noto on Linux). No download, but each OS looks different and Linux may lack them.
2. **Icons.**
   - Option A (**recommended**): Lucide (ISC), a clean line style, about 1,500 glyphs, one TTF.
   - Option B: Material Symbols (Apache 2.0), larger variable font.
   - Option C: no icons; styling only.
3. **Themes.** Option A (**recommended**): refined Dark plus Light. Option B: refined Dark only.
4. **Layout memory.** Option A (**recommended**): keep the layout in `layout.ini` (as most editors
   do); the default is built only when the file is missing or on Reset Layout. Option B: keep
   today's fresh layout at every start.
5. **Inline colours.** Option A (**recommended**): replace the inline warning and error colours in
   all panels with the theme's (a mechanical change across about 40 lines, needed for the light
   theme to be readable). Option B: leave them; the light theme then has a few hard-to-read lines.

## Implementation notes (2026-12-08)
- **Fonts (1A):** `ui.Fonts` loads Inter 4.1 Regular and SemiBold and JetBrains Mono 2.304 Regular from
  `tools/editor/src/main/resources/dev/ember2d/editor/fonts/` at 18 px (the system font was 20 px; Inter
  is larger at the same size). Each face has Lucide 1.89.0 merged in for U+E000–U+E5FF. Inter has its own
  glyphs in that range, so the text faces exclude it (`GlyphExcludeRanges`). `FontsTest` checks this by
  giving every icon a fixed advance. Without the bundled fonts the editor uses the old system font
  lookup and `Icons.available()` is false. Task Output uses the mono face.
- **Icons (2A):** `ui.Icons` holds 45 Lucide code points. `Icons.label` and `Icons.title` drop the icon
  when the font is missing. Window titles now use fixed `###` IDs, so a title can carry an icon and a
  changing count. Icons appear on the toolbar, panel tabs, map, table and animation tabs, Assets
  folders and rows (`Icons.forAsset`), the View › Theme menu and the status bar.
- **Themes (3A):** `ui.Theme` has 12 tokens per palette (the API sketch's list). The light palette's
  fields are light grey (`0xE9ECF0`), not white: white fields disappeared on the light panels in the
  first screenshots. `ThemeTest` checks 4.5:1 for text, dim text and the status colours on all three
  surfaces, and 3:1 for the accent.
- **Scale:** `Theme.apply(style, kind, scale)` sets every size it uses from base values times the scale
  and sets `FontScaleMain`. It does not call `ScaleAllSizes`, which would compound on each change.
- **Layout memory (4A):** `layout.ini` sits beside `workspace.json`. ImGui writes it. The F-044 layout
  is built only when the file is missing or on Reset Layout. The open panels are saved in
  `workspace.json` when they change.
- **Data model:** the `ui` block is `WorkspaceStore.UiSettings(String theme, int scale, List<String>
  panels, boolean verboseLog)`. Plain strings keep `project` free of `ui`. Unknown themes become
  `dark`, scales outside 80/90/100/110/125/150 become 100, and missing panels mean the default set.
- **Toolbar:** `ui.Toolbar` with `Toolbar.State`. `editButtons` and `playButtons` give each button's
  enabled and highlighted state (tested), and `draw` renders them. Save, Undo and Redo act on the same
  document as `Ctrl+S` and `Ctrl+Z`. The Scene panel keeps its own Play button.
- **Inline colours (5A):** all 77 inline status colours (`textColored` with literal or constant RGB,
  and two `pushStyleColor` calls) now go through `Theme.error`, `Theme.warning`, `Theme.success`,
  `Theme.accent` or `Theme.pushText`.
- **Screenshot run:** `EditorMain --screenshot <folder> --project <repo> --game <name>` writes
  `dark.png`, `light.png`, `dark-125.png` and `light-125.png`, each after 30 frames, then exits. It does
  not read or write `layout.ini` or the `ui` block, and it logs into `<folder>/logs`.
- **Not done (deviations):** panel headers in SemiBold (ImGui draws tab titles with the window's
  font); centred icon-and-line empty states; icons on every common menu item and on entity, prefab
  and map-layer rows. `Fonts.bold` and `Fonts.mono` are available for that follow-up.
