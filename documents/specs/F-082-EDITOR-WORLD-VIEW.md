# F-082 — Editor: World view for Tiled `.world` files

- Status: Ready (written 2026-12-09 under the developer's standing approval for Phase I: "go with best recommended
  options"; decisions 1A–5A below); waiting for the developer's review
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
