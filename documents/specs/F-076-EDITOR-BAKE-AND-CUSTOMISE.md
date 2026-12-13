# F-076 — Editor: Bake to Map, Bake to Room, and pinned edits

- Status: Implemented 2026-12-13 (I-1440 Bake to Map, I-1442 `connectors` step and Bake to Room, I-1444 pinned
  levels; spec written 2026-12-09 under the developer's standing approval for Phase I: "go with best recommended
  options"; decisions 1A–5A below); spec, guide sections and demo await the developer's review
- Phase: 7 / editor Phase I (ADR-030 decisions 4A, 5A, 6A)
- Module / package: `tools/editor` package `levelgen`; `kit-procgen` package `state` (`PinnedLevel`, `*.level.json`
  reader) and a `connectors` node for room graphs
- Depends on: F-073 (`LevelExport`, `LevelChanges` format), F-075 (preview), F-074 (object editing on the canvas),
  F-056 (Map tab), F-040 (room maps)
- Used by (planned): F-077 (generated rooms at run time use room graphs written the same way)
- Tasks: I-1440 (Bake to Map), I-1442 (Bake to Room), I-1444 (pinned edits); I-1441 is F-082's World view
- Decision record: ADR-030 (4A, 5A, 6A)

## Goal
Turn a generated level into something a designer can finish by hand: **Bake to Map** writes it as an ordinary Tiled
map in the project; **Bake to Room** writes a generated room (with connectors) for room sets; **pinned edits** keep a
level tied to its graph and seed with the designer's changes on top, so the graph can still change and the level
regenerate with the edits kept.

## Scope
1. **Bake to Map (I-1440):** from the Level Graph preview: writes `maps/<graph>_<seed>.tmx` (name editable) through
   `LevelExport` (TSX references, map properties with source, seed, attempt seed, checksum, parameters), adds a
   manifest entry (type `map`, group chosen), opens it in a Map tab. Re-baking the same seed asks before overwriting
   a map that was edited since (map checksum property differs from the file's content).
2. **Bake to Room (I-1442):** a room graph is a graph whose output node is preceded by a `connectors` node (new
   `kit-procgen` step: openings on edges where the level's floor meets the border, or at marks named `door_<side>`),
   with room properties in the graph header (`room`: tags, weight, min, max). Bake to Room writes a room map in
   `rooms/` with the `connectors` layer and properties, and optionally adds it to a room set (F-074's Room Set tab).
   Bake N variants: seeds n..n+N-1 as `rooms/<graph>_<k>.tmx`.
3. **Pinned edits (I-1444):** `levels/<name>.level.json` = graph ID, seed, parameters, and changes in F-073's format
   (tiles per layer, objects removed, moved, changed, added). The editor opens it in a Pinned Level tab: the level
   generated and the changes applied, edited with the Map tab's tools (tiles, objects); each edit recorded as a
   change; changes whose target is gone after a graph edit listed as orphaned (kept, with a Remove button). Games load
   it with `PinnedLevel.load(assets, id)` → `GeneratedLevel` with changes applied (the same as `LevelState` restore
   with `EXACT`, except a changed fingerprint is not an error: the designer's file follows the graph). Bake to Map
   works from a pinned level too.
4. Built-in demos: Bake and pinned edits are disabled for demos (they are never saved).

## Non-goals
- Merging hand edits from a baked map back into a graph.
- Pinned edits on cell kinds (the grid); edits are on the map (tiles, objects), as F-073.

## User-facing behaviour
- In the preview of `dungeon_graph` seed 42, Bake to Map writes `maps/dungeon_graph_2A.tmx`, opens it; the developer
  paints a secret room in the Map tab and opens the file in Tiled: one tileset shared with the project.
- Pinned: the developer moves the exit and adds a chest; later changes the graph's room count; the pinned level
  regenerates with the chest and the moved exit where the targets still exist; one orphaned change listed.

## API sketch
```java
// kit-procgen, dev.ember2d.kit.procgen.state
public final class PinnedLevel {
    public static PinnedLevel parse(JsonValue json, String source);
    public static GeneratedLevel load(LevelGenerator generator, Assets assets, String levelAssetId);
    public String source(); public long seed(); public GenParams params(); public LevelChanges changes();
    public String toJson();
    public List<String> orphans(GeneratedLevel generated);   // change keys whose targets are missing
}
// kit-procgen step "connectors": {"type": "connectors", "width": [2, 4], "sides": ["left", "right"]}
// tools/editor, dev.ember2d.editor.levelgen
final class Bake { static Path toMap(...); static List<Path> toRooms(...); }
final class PinnedLevelPanel { /* the Map canvas over a generated level, edits recorded as changes */ }
```

## Data model
`*.level.json`: `{"version": 1, "source": "levelgen/dungeon_graph", "seed": "000000000000002A", "params": {...},
"changes": { F-073 change format: tiles, objects, added }}` (the `LevelState` text without fingerprint and snapshot).
Manifest type `json`.

## Dependencies
Inside `kit-procgen` and `tools/editor`. No new libraries.

## Lifecycle/resource ownership
Files written atomically by the editor; the game reads them as assets.

## Error handling
- Overwriting an edited baked map: a confirm dialog naming the file.
- Pinned changes whose targets are missing: logged once per change in games (warning), listed in the editor.
- A room graph without a `connectors` node: Bake to Room disabled with the reason.

## Performance considerations
Baking is one export (milliseconds); pinned levels cost a generation plus applying changes (F-073 measured).

## Worked example
See User-facing behaviour.

## Acceptance criteria
1. A baked map passes the round-trip gate, loads in the game with the same tiles and objects as the preview, and has
   the source map properties; the manifest entry works.
2. Baked rooms read by `Room.fromMap` without problems; a room set using them stitches (checksum test).
3. Pinned edits: edits recorded, saved, reopened equal; regeneration after a graph change keeps changes whose targets
   exist and lists the others; the game's `PinnedLevel.load` gives the editor's level (checksum).
4. Demos: bake and pin disabled.

## Tests
- `kit-procgen`: `ConnectorsStepTest`, `PinnedLevelTest` (parse, load, orphans).
- Editor: `BakeTest` (map and rooms, manifest, overwrite guard), `PinnedLevelPanelTest` (edits to changes, undo).
- Manual (developer; not run): bake, edit in Tiled.

## Risks/open questions
- `genId`s change when the graph changes the objects a node places: orphans are expected and shown; documented.

## Decisions (standing approval 2026-12-09: the recommended option of each)
1. **Bake target:** **1A** a TMX in `maps/` with TSX references and a manifest entry / 1B TMJ.
2. **Room graphs:** **2A** a `connectors` step finding openings / 2B connectors drawn by hand after baking.
3. **Pinned edits:** **3A** `*.level.json` with F-073's change format, editable on the canvas (ADR-030 5A) / 3B Bake
   only.
4. **Changed graphs:** **4A** apply what still fits, list orphans / 4B refuse to load.
5. **Demos:** **5A** bake and pin disabled for demos / 5B write to a temporary folder.

## Tasks
- **I-1440** Bake to Map from the preview, overwrite guard, manifest entry; tests; guide `08-editor.md` "Baking".
- **I-1442** `connectors` step, room graphs, Bake to Room and variants; tests.
- **I-1444** `PinnedLevel`, Pinned Level tab; tests; guide section "Pinned levels"; wiki.

## Implementation notes (2026-12-13)
- **I-1440 Bake to Map:** `tools/editor` `levelgen.Bake`:
  - `defaultName` gives `<graph>_<SEED HEX>`; `planMap` gives the text and whether the file holds other content;
    `write` runs the Map tab's round-trip gate on a temporary file beside the target, then writes atomically.
  - The tilesets come from the tile source map's manifest entry (`LevelExport.tilesetsOf`).
  - The preview's **Bake to Map...** popup; `LevelGraphPanel.Host.baked` updates the manifest and opens the map.
  - `MapFiles.roundTripProblems` exposes the Map tab's gate.
- **I-1442 Bake to Room:**
  - `kit-procgen` `rooms.ConnectorsStep` (`connectors`, with `StepInfo`): openings are runs of `floor` on the
    outermost row or column, or marks named `door_<side>`. It writes connector rectangles on the layer
    `connectors`.
  - `PlacedObjects.PlacedObject` gains `width` and `height` (cells, 0 for a point): `MapBuilder`, `LevelExport`
    (TMX and TMJ) and `LevelSnapshot` write them. The checksum includes them only when they are not 0, so earlier
    checksums are unchanged.
  - `LevelGraph.room()` reads the header `room` (`tags`, `weight`, `min`, `max`, `difficulty`, `empty`; other
    fields are problems). `LevelExport.tmx(level, tilesets, params, extra)` adds the header's map properties.
  - Editor:
    - `Bake.planRooms` bakes seeds n..n+N-1 (at most 64) and reads each room with `Room.fromMap` first.
    - `GraphDocument.roomGraphProblem` is the reason the button is off.
    - `Bake.manifestIds` gives the IDs Update Manifest will give (`map.<name>`), and `Bake.addToRoomSet` adds them
      to a room set: an open Room Set tab as an edit, a closed file saved at once.
- **I-1444 pinned levels:**
  - `kit-procgen` `state.PinnedLevel`:
    - `of`, `parse(text|JsonValue, file)`, `load(generator, assets, id)`, `generate`, `applyTo`.
    - `changeKeys`, `describe`, `orphans`, `removeChange`, `withChanges` and `logOrphans`.
    - `toJson`, one line per change.
    - The file's changes use the F-073 model (`LevelChanges`), in JSON: tiles `{layer, x, y, gid}`, objects
      `{id, type, layer, removed, x, y, props}`.
  - The Pinned Level tab is a **Map tab**:
    - `levelgen.PinnedLevelSession` generates the level with the game's steps and applies the changes. It writes a
      working TMX in a temporary folder that refers to the project's TSX files by absolute path.
    - `MapEditorPanel.afterSave` (new) saves the session after each save of the Map tab: `PinnedDiff` compares the
      working map with the level as generated (tiles by layer and cell, objects by `genId`). The changes, plus the
      orphans, are written atomically.
    - The strip above the map shows the source, seed and changes, **Bake to Map**, the orphans with **Remove**,
      and what the last save could not keep.
  - The preview has **Pin Level...**; the Assets panel opens `*.level.json` as a pinned level.
- Feature demo `demos/demo-bake`. Its baked rooms, room set and pinned level were written by the editor's own code
  (Bake to Room, Pin Level and a save of edits in the working map).
  - Levels: the pinned dungeon, the same seed without the pins, and a level stitched from the baked rooms.
  - `-Ddemo.bake.exit=true` quits after the first level for scripted runs.
- Tests: `ConnectorsStepTest` (3), `PinnedLevelTest` (3), `BakeTest` (4), `PinnedLevelPanelTest` (3), `demo-bake`
  `BakeDemoTest` (2).

## Deviations
- API sketch: `Bake.toMap` and `Bake.toRooms` became `planMap`, `planRooms` and `write`, so the overwrite question can
  come between planning and writing. There is no `PinnedLevelPanel` class: the Pinned Level tab is a Map tab
  (`PinnedLevelSession` plus `PinnedDiff`), which gives it every Map tool and undo instead of a copy of them. The test
  keeps the planned name `PinnedLevelPanelTest`. `PinnedLevel.parse`'s second argument is the file name used in
  messages.
- The overwrite guard compares the file's content with the new text, not the checksum property: any hand edit
  counts, including edits that leave the tiles' checksum alone.
- The editor regenerates a pinned level when it is opened, not while it is open: reopen the tab after a graph edit.
- Edits that F-073's change format cannot hold are reported as "Not kept" and dropped on save: a new tile layer, an
  object moved to another layer, a removed property, a resized object.
- The room header also takes `difficulty` and `empty`, the other room map properties.
- Bake to Room's IDs follow Update Manifest's (`map.<name>`), not the hand-written `room.<name>` of the older demos.
- Wiki: not updated; it is published by a push, which this work does not do.
