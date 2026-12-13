# F-082 — Editor: World view for Tiled `.world` files

- Status: Implemented 2026-12-13 (I-1441; spec written 2026-12-09 under the developer's standing approval for
  Phase I: "go with best recommended options"; decisions 1A–5A below); spec, guide section and demo await the
  developer's review
- Phase: 7 / editor Phase I (ADR-030 amendment 1, decision 15A)
- Module / package: `tools/editor` package `levelgen` (`WorldDocument`, `WorldPanel`)
- Depends on: F-079 (`MapWorld`, exits, doors), F-080 (`ProgressionCheck`, gating properties), F-081 (`MinimapData`,
  `MinimapWidget` look), F-056 (runtime map renderer in the editor, Map tab), F-074 (objects, for doors and gates)
- Tasks: I-1441 (as in `IMPLEMENTATION_PLAN_EDITOR.md` Phase I)
- Decision record: ADR-030 amendment 1 (15A)

## Goal
See and arrange a world of rooms: all rooms of a `.world` drawn where they are, moved by dragging on a screen-cell
grid, new rooms added in empty cells, exits and locked doors drawn, the progression check's problems listed, and the
minimap the game will show, previewed.

## Scope
1. **World tab:** opens `*.world` (Tiled JSON): rooms drawn with the runtime map renderer at their positions (zoomed
   out: tile layers; far out: room outlines and names), pan and zoom, a grid of screen cells (cell size from the
   game's virtual screen, editable per world under the editor key of the project settings).
2. **Arranging:** drag rooms (snap to cells, Alt free to the tile), multi-select, the `.world` written atomically with
   unknown fields kept (Tiled round trip); overlapping rooms shown red and refused on save with a message.
3. **New Room in a cell:** right-click an empty cell (or a range): a room map of that size from a template (F-074 New
   Room), added to the world and the manifest (its own group, F-079); open in a Map tab.
4. **Exits and gating:** edge exits drawn as openings (from `MapWorld` geometry and the rooms' walls), door objects
   as arrows to their target rooms, `requires` labels and colours (`key:red` red), `grants` icons on pickups.
5. **Checks:** the progression check (F-080) with the game's ability profiles (from the game's setup class, as the
   Level Graph preview loads steps) and a chosen start room: unreachable rooms tinted, problems in Problems with a
   click-through to the room and object; F-079 load errors (missing maps, unknown door targets).
6. **Minimap preview:** a panel with the game's own `MinimapData` and `MinimapWidget` (F-081) for the world, all
   cells visited or with a step-through of the discovery order from the check.
7. **Open in Tiled:** opens the `.world` in Tiled (F-056's Tiled launcher).
8. Built-in demos: editable, never saved.

## Non-goals
- Editing room contents in the World tab (double-click opens the room in a Map tab).
- Tiled world `patterns`.

## User-facing behaviour
- Open `maps/castle.world`: six rooms appear; drag the tower one cell right: the opening between hall and tower
  disappears (they no longer touch) and Problems shows "tower unreachable from hall"; drag it back.
- The minimap preview looks like the game's corner minimap.

## API sketch
```java
// tools/editor, dev.ember2d.editor.levelgen
final class WorldDocument { static WorldDocument load(Path p); void move(String room, int x, int y);
    void addRoom(String name, Path map, int x, int y, int w, int h); void save(); MapWorld toMapWorld(...); }
final class WorldPanel { /* canvas, problems, minimap preview */ }
```

## Data model
Tiled `.world` JSON unchanged; editor settings (cell size) in the project's editor settings file.

## Dependencies
`tools/editor` → `ember-core`, `kit-common` (minimap), `kit-procgen` (progression check). No new libraries.

## Lifecycle/resource ownership
Room maps loaded for drawing are cached by path and released when the tab closes.

## Error handling
Missing room maps drawn as red outlines with the path; overlapping rooms refused on save; check failures in Problems.

## Performance considerations
Drawing 50 rooms at 60 fps with level-of-detail; the progression check runs in the background after edits
(debounced).

## Worked example
See User-facing behaviour.

## Acceptance criteria
1. Load, move, add room, save: the `.world` round trips in Tiled (golden file) and `MapWorld` reads it.
2. Exits and doors drawn match `MapWorld.exits` and `doors` (test on the geometry the panel computes).
3. Problems equal the progression check's for the demo worlds.
4. The minimap preview uses the runtime classes (no editor copy).
5. Demos editable, never saved.

## Tests
- Editor: `WorldDocumentTest` (round trip, moves, add room, overlap), `WorldPanelGeometryTest`, `WorldChecksTest`
  (problems on `demo-map-world` and a broken fixture).
- Manual (developer; not run): drag feel, look.

## Risks/open questions
- Large rooms drawn at many zoom levels: level-of-detail by zoom.

## Decisions (standing approval 2026-12-09: the recommended option of each)
1. **Format:** **1A** Tiled `.world` edited in place / 1B an editor file.
2. **Drawing:** **2A** the runtime map renderer with level-of-detail / 2B outlines only.
3. **Checks:** **3A** the runtime progression check with the game's profiles / 3B geometry only.
4. **Minimap preview:** **4A** the runtime minimap classes / 4B an editor drawing.
5. **New rooms:** **5A** from F-074 templates into a cell, with manifest entry / 5B in Tiled only.

## Tasks
- **I-1441** World tab: document, canvas, arranging, New Room, exits and gating, checks, minimap preview, Open in
  Tiled; tests; guide `08-editor.md` section "Worlds".

## Implementation notes (2026-12-13)
- **Document** `levelgen.WorldDocument`:
  - `load` and `parse` read the Tiled JSON; rooms are named after their map files.
  - Edits: `move`, `moveAll` (one undo step for a multi-room drag), `addRoom` and `resize`, with undo/redo.
  - `JsonTree` keeps the key order, number text and unknown fields; `patterns` are kept but not drawn
    (`unsupported()`).
  - `overlaps()` and `overlapping()` find overlapping rooms. `save()` refuses to save while rooms overlap
    (`saveProblem()`); otherwise it writes atomically with `MapFiles.writeAll`.
  - `toMapWorld` builds the runtime `MapWorld` (`MapWorld.builder`) from the manifest's IDs. It lists rooms whose
    map is missing or not in the manifest as problems, and still draws them.
- **Geometry** `levelgen.WorldGeometry`:
  - The exits are `MapWorld.exits`, each pair once.
  - The openings are the runs along an exit where neither room's cell next to the edge is solid.
  - The doors are `MapWorld.doors`, with their target and the arrival point: the target map's `to` or `arrive`
    object, else the room's centre.
  - `requires` gates and `grants` pickups are classified as the progression check classifies them. Key colours come
    from the key name (`key:red` red); abilities are blue.
- **Checks** `levelgen.WorldChecks`:
  - `snapshot` builds the room grids and objects from the loaded maps. `run` calls `ProgressionCheck.run` with the
    chosen profiles and start room.
  - The start cell is a `start`, `spawn`, `player` or `arrive` object, else floor near the room's centre.
  - Each problem carries the room and object it names, for the click-through in the tab.
  - The check runs on a background thread, 0.3 s after the last edit.
  - Ability profiles: kit-procgen's `StepRegistry` gains `profiles(name, AbilityProfiles)`, `profiles(name)` and
    `profileNames()`. `ProcgenKit` registers `walk` (from the `walk` reach). A game's `StepSetup` registers its own,
    and the tab loads them from the game's classpath as the Level Graph preview does (`GameSteps`).
- **Per-world settings** `levelgen.WorldSettings`:
  - Cell size, start room and profiles are kept in `editor-settings.json` in the game's folder, under
    `worlds.<world path>`. Built-in demos write nothing.
  - The default cell is the game's virtual screen rounded up to whole tiles: 320×180 with 16-pixel tiles gives
    320×192.
- **Panel** `levelgen.WorldPanel`, the **World** tab:
  - **Drawing:** room thumbnails are rendered once per map with the runtime `TileMapRenderer` into frame buffers.
    Below 40 screen pixels a room is drawn as an outline and its name. A missing map is a red outline with its path.
  - **Arranging:** drag snaps to cells (Alt: to the tile); Ctrl adds to the selection; the wheel zooms; the middle
    button or Space-drag pans; Frame All. Until the user zooms or pans, the view keeps the whole world framed.
  - **Rooms:** right-drag over empty cells opens **New Room** (`map.NewWorldRoom`, from F-074's templates). A
    double-click opens the room in a Map tab, and the right-click menu has the room's actions.
  - **Side panel:** the check's status, the problems (click: centres the room), and the minimap preview with a
    step slider over the order in which the check enters rooms.
  - **Toolbar:** Save, Undo, Redo, Frame All, Open in Tiled, cell size, start room and ability profiles.
- **Minimap preview** `levelgen.WorldMinimapPreview`: kit-common's `MinimapData.ofWorld` and `MinimapWidget`, on
  a Stage drawn into a frame buffer.
- **Editor integration:**
  - The editor now depends on `kit-common` (architecture allowlist).
  - The Assets panel opens `.world` files in a World tab, and File gains Open, Save and Close World.
  - The tab follows the usual pattern: Ctrl+S, Ctrl+Z and Ctrl+Y, the dirty count, the close and exit questions,
    and Save All.
  - Its problems also appear in the Problems panel, prefixed `World <file>:`.
  - Screenshot runs take `--world <path>`, which writes `world.png`.
- **Feature demo** `demos/demo-world-view`:
  - The castle from `demo-map-world`, with a `start` point in the hall, a `red gate` (`requires=key:red`) on the
    tower's edge to the garden, and a `red key` in the vault (`grants=key:red`, `mapIcon=key`).
  - `WorldViewSteps` registers the hero's jump profiles as `hero`.
  - The game checks the castle with them, shows the minimap with a step-through of the discovery order, and logs
    the result. `-Ddemo.worldview.exit=true` quits after the first frame for scripted runs.
- **Tests:**
  - `WorldDocumentTest` (5), `WorldPanelGeometryTest` (3), `WorldChecksTest` (3) and `WorldPanelTest` (4).
  - `demo-world-view` `WorldViewDemoTest` (3).

## Deviations
- **API sketch:**
  - `addRoom` takes the map file and derives the room name from it, as Tiled does.
  - The geometry, checks, settings and minimap preview are classes of their own beside `WorldPanel`.
- **Settings:** the cell size, start room and profiles are in a new per-game `editor-settings.json`. No project
  editor-settings file existed to extend.
- **Problems:**
  - Problems are listed in the tab, where a click centres the room and object, and are also copied to the Problems
    panel as text.
  - The wording is the check's own: `room "tower": no way in from the reached rooms`, rather than "tower
    unreachable from hall".
- **Worked example:** in the castle, moving the tower one cell right makes it overlap the garden below it, so the
  test moves the garden too. The gallery–tower exit then disappears, and the tower and garden become unreachable.
- **kit-procgen:** `StepRegistry` gains named ability profiles. The spec did not list this, but the tab needs it to
  use "the game's ability profiles".
- **Demo:** the spec named no demo. `demo-world-view` follows the feature-demo rule.
