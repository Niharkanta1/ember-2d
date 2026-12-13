# F-077 — Room-based levels at run time: seamless terrain, markers, generated rooms, several tilesets

- Status: Implemented 2026-12-13 (I-1450, I-1451; spec written 2026-12-09 under the developer's standing approval for
  Phase I: "go with best recommended options"; decisions 1A–5A below); spec, guide section and demo await the
  developer's review
- Phase: 6 (level generation framework, ADR-030 decisions 1A and 7A; multi-level runs moved to F-080 by amendment 1)
- Module / package: `kit-procgen` (`rooms` stitchers, `paint`, `build`, new node `room`); feature demo
  `demos/demo-room-terrain`
- Depends on: F-040 (room maps, stitchers, `TerrainPainter`, autotile tables), F-072 (graphs), F-073 (export),
  F-076 (Bake to Room writes generated rooms; this spec also generates them at run time)
- Used by (planned): F-080 (`rooms_world` uses the seamless terrain and markers), F-078 (regions of rooms)
- Tasks: I-1450, I-1451
- Decision record: ADR-030 (1A, 7A)

## Goal
Levels stitched from rooms look like one piece: walls and ground autotile across room seams and corridors instead of
showing each room's pasted edges. Rooms say where things spawn and where points of interest are without becoming
entities. Rooms can themselves be generated (a small graph per room) at run time. A level can use more than one
tileset (a dungeon tileset and a water tileset).

## Scope
1. **`terrain` layer in room maps (seamless):** a room map may have a tile layer named `terrain` whose tiles belong
   to a Wang set or autotile table (F-057). The stitchers read it as cell kinds (each terrain tile's Wang colour or
   table kind) instead of pasting tiles; after stitching and corridors, the level's `terrain` cells are painted by
   `TerrainPainter` in one pass over the whole level, so seams and corridor walls autotile. Other layers of the room
   (decoration, `chance`) are pasted as today, above. Rooms without `terrain` behave as before (checksums of existing
   demos unchanged).
2. **`markers` layer in room maps:** an object layer `markers` (`spawn = false`) with point objects named or typed as
   the game likes (`spawn`, `poi`, `enemy_spot`); stitching copies them into the level's `markers` layer with world
   cell positions and a `room` property (the room's map ID); `place` rules can target them (`at: "marker:enemy_spot"`)
   and the level keeps them for the game (`level.markers()`).
3. **Generated rooms at run time (`room` node):** a node that runs a room graph (a graph whose output has a
   `connectors` result, as Bake to Room uses in F-076) with a derived seed and adds the result as a room to the room
   set the next stitcher uses (`rooms: ["rooms/dungeon", {"graph": "levelgen/cave_room", "count": 2}]`). Generated
   rooms get stable map IDs (`gen:<graph>/<k>`) for `genId`s and saves.
4. **Several tilesets per level:** the tile source map may list several tilesets (as `tiles_flooded.tmx` already
   does); room maps may use any of them by the same first GIDs; the stitcher checks each room's tilesets against the
   source map's (by TSX path and first GID) and reports mismatches; the export (F-073) writes every tileset.
5. **Feature demo `demo-room-terrain`:** the same dungeon room set twice, pasted (today) and with `terrain` (seamless),
   side by side for one seed; a cave room graph generating two rooms per level; markers shown as icons; a water
   tileset from a second TSX; New seed; stored checksums; 1,000-seed sweep.

## Non-goals
- Autotiling decoration layers (only `terrain`).
- Rooms with different tile sizes.
- Multi-level runs and room worlds (F-080).

## User-facing behaviour
- In Tiled, a room's walls are drawn with the terrain brush on layer `terrain`; in the game, the wall around a
  corridor joins the room's wall with the right corner tiles.
- A `markers` object `enemy_spot` in a room becomes a spot where `place` puts a slime; the game reads
  `level.markers()` for the boss arena's camera point.

## API sketch
```java
// kit-procgen
GeneratedLevel.markers();                    // List<PlacedObject> on the markers layer, with "room" property
// room set entries (JSON): {"map": "room.hall"} | {"graph": "levelgen/cave_room", "count": 2, "tags": ["cave"]}
// place rule: {"prefab": "slime", "at": "marker:enemy_spot", "count": [1, 3]}
// rooms_* steps: "terrain": {"layer": "terrain", "table": "tiles/dungeon_walls"}   (or "wang": "walls")
```

## Data model
- Room map layers: `terrain` (tile layer), `markers` (object layer, `spawn = false`).
- Room set entries gain `graph` (generated rooms) with `count`, `tags`, `weight`, `min`, `max`.
- Stitcher parameter `terrain`: the autotile table or Wang set used to read and repaint the `terrain` layer.

## Dependencies
Inside `kit-procgen` only (`rooms`, `paint`, `graph`). No new libraries.

## Lifecycle/resource ownership
Generated rooms live for the generation run (not cached across levels, so seeds stay independent).

## Error handling
- A `terrain` tile without a kind in the table or Wang set: data error naming the room map, cell and GID.
- A room tileset that does not match the source map: data error naming both TSX paths and first GIDs.
- A generated room whose graph does not output connectors: data error naming the graph.

## Performance considerations
- The terrain pass adds one painter run over the level: about the cost of painting a cave of the same size (measured
  in the demo; target under 2 ms for 56 x 40 on the emulator).
- Generated rooms cost their graph per room; measured.

## Worked example
```json
{"id": "rooms", "type": "rooms_graph", "rooms": ["rooms/dungeon", {"graph": "levelgen/cave_room", "count": 2}],
 "count": 8, "terrain": {"layer": "terrain", "table": "tiles/dungeon_walls"}}
```

## Acceptance criteria
1. A stitched level with `terrain` rooms equals, cell for cell, painting the same kinds with `TerrainPainter` over the
   whole level (no seam differs from the inside of a room).
2. Existing pipelines and graphs without `terrain` keep their stored checksums (`demo-procgen`, `demo-level-graphs`).
3. Markers keep names, types, properties and room IDs; `place` with `marker:` uses only those cells.
4. Generated rooms: same seed, same rooms; each has connectors; stable IDs.
5. A level with two tilesets exports with both and passes the editor's round-trip gate.
6. 1,000 seeds of the demo's levels: playable, desktop and emulator checksums equal.

## Tests
- `kit-procgen`: `TerrainStitchTest`, `MarkersTest`, `GeneratedRoomTest`, `TilesetMatchTest`.
- Demo: sweep, stored checksums, export round trip in the editor tests (stored file), architecture; emulator
  checksums.
- Manual (developer; not run): look at seams in the demo.

## Risks/open questions
- Rooms whose `terrain` kinds differ from the level's: the kinds are read through the table, so they must share it.
- Generated rooms may make room sets less predictable; their weight is set per entry.

## Decisions (standing approval 2026-12-09: the recommended option of each)
1. **Seamless terrain:** **1A** a `terrain` layer read as kinds and repainted over the whole level / 1B repaint the
   seams only.
2. **Markers:** **2A** a `markers` layer copied with room IDs, usable by `place` / 2B game-only.
3. **Generated rooms:** **3A** room set entries with `graph` run at generation time / 3B baked rooms only (F-076).
4. **Tilesets:** **4A** several tilesets matched by TSX path and first GID / 4B one tileset per level.
5. **Feature demo:** **5A** new `demo-room-terrain` / 5B extend `demo-level-graphs` (existing demos not edited).

## Tasks
- **I-1450** `terrain` and `markers` layers in the stitchers, the terrain pass, `marker:` placement, tileset matching,
  generated rooms in room sets; tests.
- **I-1451** Feature demo `demo-room-terrain`, sweeps, stored checksums, emulator run, guide section (chapter
  `06-procgen.md` "Seamless rooms"), wiki.

## Implementation notes (2026-12-13)
- **Seamless terrain** (`rooms.RoomSteps`): `rooms_graph`, `rooms_grid` and `rooms_chain` take `terrain`:
  `{"layer": "terrain", "table": "<bitmask table>", "kind": "<cell kind>"}` (kind defaults to the table's terrain), or
  `{"layer": ..., "tileset": "<TSX text asset>", "wangSet": "<name>", "terrains": {"<kind>": "<colour>"}}`, plus
  `firstgid` (default 1) and `properties` for the painted layer.
  - While a room is stamped, each tile of its terrain layer gives the cell's kind through
    `TerrainPainter.terrainOfTile` (new: Wang tiles by their colours, corner sets the lowest corner, edge and mixed
    sets the highest edge; table tiles are the table's terrain). The layer is not pasted.
  - After stitching and corridors, before the start and exit marks, the layer is painted once over the whole level.
  - A terrain tile with no kind is a `ProcgenDataException` naming the room map, the cell and the GID.
  - Without `terrain`, nothing changes: demo-procgen, demo-level-graphs, demo-bake and demo-graph-preview keep their
    stored checksums.
- **Markers**: objects on a room's `markers` layer use their name as type when they have none. They are copied with
  their properties and a `room` property (the room's map ID) onto the level's `markers` layer (`spawn = false`).
  `GeneratedLevel.markers()` lists them. `place` rules with `at: "marker:<name>"` use only marker cells (the rule's
  `on` is not checked there), and markers never count as taken cells.
- **Generated rooms**: room set entries `{"graph": ..., "count": 1..64, "tags", "weight", "min", "max",
  "difficulty"}` (`RoomSet.Generated`), and a stitcher's `rooms` may also be a list of set IDs and such entries.
  - When the set loads for a level, each room is generated with a seed from the level's random numbers. They are
    not cached across levels.
  - `Room.fromLevel` makes a room from the result: wall kind gives wall, other kinds floor; layers and objects are
    copied; `connectors` objects become connectors; the graph's `room` header gives tags and weights. IDs are
    `gen:<graph>/<k>`.
  - A graph without connectors fails the level with a message naming the graph.
- **Several tilesets**: `Room.tilesets()` (`TilesetRef(name, firstGid, image)`). When a set loads, every room's
  tilesets must be among the tile source map's; otherwise it is a data error naming both. The export already writes
  every tileset (F-073/F-076); `TilesetMatchTest` and the editor's `RoomTerrainBakeTest` check it.
- **Editor**: the Room Set tab lists a graph entry as "generated: <graph> x <count>" and keeps it when editing.
- **Demo** `demo-room-terrain`:
  - One room set (six maps whose walls are drawn with the terrain table, plus two cave rooms a level from
    `levelgen/cave_room`) stitched by `levelgen/seamless` and `levelgen/pasted`.
  - Buttons: Seamless, Pasted (same seed), New seed, Time. Markers show as icons, slimes stand on `enemy_spot`
    markers, and the pool room's water uses the second tileset (`water.tsx`, first GID 243).
  - The assets are written by `assets-src/demo-room-terrain/make_assets.py`.
- **Measured** (mean of 20 seeds, 64 x 44 level), rooms step with and without the terrain pass:

  | Where | Seamless | Pasted |
  |---|---|---|
  | Desktop | 0.87 ms | 0.37 ms |
  | Emulator (API 24) | 1.96 ms | 1.25 ms |

  The terrain pass costs about 0.5 to 0.7 ms, under the 2 ms target.
- **Checksums**: the seamless level of seed 7 is `643c825d500baf31` on desktop (tests and the scripted run) and on
  the emulator.

## Deviations
- Tilesets are compared by name, first GID and image file, not by TSX path: libGDX's TMX loader does not keep the
  TSX path.
- There is no separate `room` node. Generated rooms are room-set entries, or entries of a stitcher's `rooms` list,
  which gives the same result with less wiring.
- The demo switches between the seamless and the pasted level of a seed instead of showing both side by side: two
  64 x 44 levels do not fit readably in the 480 x 270 view.
- Acceptance 6: the 1,000-seed sweep runs on desktop (tests). On the emulator, the first level's checksum and the
  timings were compared.
