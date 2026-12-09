# ADR-030: One level generation framework: level graphs, level files and level state on `kit-procgen`

- Status: Accepted (approved by the developer 2026-12-09, decisions 1A, 2A, 3A, 4A, 5A, 6A, 7A, 8A, 9A)
- Date: 2026-12-09
- Context:
  - The developer asked for an "Advanced Level Generator": (1) a room generator (rooms by hand or generated,
    with the existing tilesets and autotiles; platformers, caves, dungeons, top-down worlds); (2) a node-based level
    generator in the editor that assembles levels from rooms, tiles, enemies, spawn points, points of interest and
    other gameplay objects, with the result editable in the editor; (3) level persistence: save, load, edit and
    export complete levels as map files, with Tiled; (4) run-time room-based generation that games can save and
    restore; (5) fully procedural run-time generation of whole maps, saved and reloaded. One framework should cover
    manual design, room-based generation, node-based assembly and fully procedural run-time generation.
  - Much of this exists. `kit-procgen` (ADR-026, F-040, implemented 2026-12-01) has the level grid, linear JSON
    pipelines (`levelgen/*.gen.json`), the seeded `RandomXS` (xoroshiro128**, same numbers on Android), cooperative
    `GenerationJob`s with attempts, the shape generators (`cave`, `bsp`, `walk`, `noise`, `wfc`), painting
    (`TerrainPainter`: Wang sets from TSX, `wang16`/`blob47` bitmask tables, `decorate`), room maps with
    `connectors` and three stitchers (`rooms_graph`, `rooms_grid`, `rooms_chain`), placement and checks (walk and
    jump reachability), `MapBuilder` to an ordinary `TileMap`, `toTmx()` and stored checksums
    (`demos/demo-procgen`). The editor (ADR-027) edits TMX/TMJ maps losslessly (F-056), autotile tables and the
    Terrain brush with the runtime painter (F-057), prefabs (F-053) and scene files (F-045, F-046, F-070).
  - **Gap analysis** (what is missing per requirement):

    | # | Requirement | Exists | Missing |
    | --- | --- | --- | --- |
    | 1 | Room generator | Room maps (Tiled, `connectors` layer, tags, weight, min, max, difficulty, `chance` layer, `empty = floor`), room sets (`*.rooms.json`), the three stitchers, autotile tables, the Map tab | The editor cannot place or edit Tiled objects (connectors, spawn points, points of interest: "stay in Tiled", guide 08 §9); no room checks in the editor (`Room.fromMap` problems), no room set editor, no room preview with its openings; no way to *generate* a room (a pipeline's result cannot be saved as a room map with connectors); all rooms must share one tileset; room tiles are pasted as drawn, so walls do not autotile across room seams and corridors |
    | 2 | Node-based generator | Linear pipelines of named steps, `StepRegistry`, `Step.validate`, the dev tools' Level panel (seed, attempts, step times) | No graph format (branches and merges), no evaluator, no editor canvas, no parameter forms per step, no live preview per node, no exposed parameters; random streams are keyed by step *index*, so inserting a step changes every later step's numbers |
    | 3 | Level persistence and Tiled | `GeneratedLevel.toTmx()` (tilesets embedded, dev only), the editor's lossless map writer | No export that references the project's TSX files (so the result passes the editor's round-trip gate and stays one tileset with the project), no TMJ export, no "bake to map" in the editor, no link from a baked map back to the graph and seed that made it, no pinned designer edits on top of a seed |
    | 4 | Run-time room-based generation with save and restore | Run-time generation, attempts, `attemptSeed`, checksums; `ember.save` (`SaveData`, `WorldFlags`, `SaveCodec`) | No standard level state for saves (graph or pipeline ID, seed, parameters, a content fingerprint, changes made in play); no stable IDs for generated objects (so a save cannot say "chest 3 of room 5 is open"); no restore that skips the failed attempts; no multi-level runs (a seed per floor or zone) |
    | 5 | Fully procedural worlds, persisted | Whole bounded maps (measured up to 64 x 36 on the emulator; 128 x 128 targeted, not measured) | Larger worlds and regions with their own generators (biomes), a snapshot for saves when regenerating is not safe (the game's data changed), timings for large maps; streamed or infinite worlds are an F-040 non-goal |

  - Constraints: D-011 (no visual scripting), ADR-016 (Tiled is the level format; no own tilemap format), ADR-015
    and the Android rules (no reflection outside `ember.data`, R8, no threads in kits), the dependency register,
    ADR-029 (this repository's engine is a copy; engine changes reach `ember-2d` only by cherry-pick).
- Decision (approved 2026-12-09: the recommended option of each item):
  1. **Room format.**
     **1A (recommended):** keep F-040's room maps (a Tiled map per room, object layer `connectors`, map properties),
     extended with an optional `terrain` layer (rooms that are autotiled with the level after stitching) and a
     `markers` object layer (spawn points and points of interest, `spawn = false` like today's markers).
     1B: an own JSON room format (would need a second editor and breaks "Tiled is the level format").
  2. **Graph model.**
     **2A (recommended):** a directed acyclic graph whose edges carry the whole level state (grid with marks and
     regions, tile layers, objects, shared values). Every existing step is a node type unchanged; new built-in nodes
     `merge` (combine two levels by kind, mask or region) and `output`. Random numbers per node are keyed by the
     node's ID, so editing one node does not change the others' numbers.
     2B: typed ports (grid, mask, rooms, objects as separate values): more flexible, but every existing step would
     have to be rewritten.
     2C: linear pipelines only, with a node-style view in the editor.
  3. **Graph files.**
     **3A (recommended):** a new file kind `levelgen/<id>.graph.json` (manifest type `json`), loaded by the same
     `LevelGenerator`; existing `*.gen.json` pipelines keep working unchanged and can be imported as a graph with
     identical results; node positions are stored in the graph file under `editor` (ignored by games).
     3B: grow the `*.gen.json` format into graphs. 3C: as 3A, with node positions in the editor's workspace file
     (as the state-machine graph does, F-058).
  4. **What a generated level is saved as (games and the editor).**
     **4A (recommended):** the recipe plus changes: graph or pipeline ID, seed, parameters, a fingerprint of the
     generator data, and the changes made since (tiles set or cleared per layer, objects removed, moved or changed,
     by stable generated IDs). A full snapshot is stored as well when the game asks for it, and is used when the
     fingerprint no longer matches (the game's rooms or graph changed after the save).
     4B: always a full snapshot. 4C: seed and parameters only (today's guidance).
  5. **Customising a generated level in the editor.**
     **5A (recommended):** first **Bake to Map**: the level is written as a normal map (decision 6) and from then on
     edited in the Map tab or Tiled like any hand-made level; the map records the graph, seed and parameters it came
     from. Later (F-076) **pinned edits**: a `*.level.json` file keeps graph, seed and the designer's edits (decision
     4A's change format), so the level can still be regenerated with the edits on top.
     5B: pinned edits only. 5C: Bake to Map only.
  6. **Export format.**
     **6A (recommended):** TMX that refers to the project's TSX tilesets by relative path (passes the editor's
     round-trip gate, opens in Tiled, one tileset shared with the project); TMJ on request.
     6B: today's `toTmx()` with embedded tilesets.
  7. **World size.**
     **7A (recommended):** bounded maps, measured up to 256 x 256, plus multi-level worlds (one derived seed per
     level key, a level state per visited level) and regions generated by their own graph (`subgraph`, biomes).
     Streamed or infinite worlds stay a non-goal until a demo needs them (then their own spec).
     7B: chunked streaming now.
  8. **Node canvas in the editor.**
     **8A (recommended):** drawn by the editor itself, like the state-machine graph (`AsmGraph`, F-058): theme
     colours (F-068), pan and zoom, no new native surface.
     8B: the imnodes extension that ships inside the registered imgui-java binding (`imgui.extension.imnodes`; no new
     dependency), after a half-day spike S-08 (natives, docking, input, no zoom).
  9. **Scope and placement.**
     **9A (recommended):** level graphs are generation data (a DAG of generation steps with parameters), not visual
     scripting: no events, loops, variables or game logic; D-011 is unchanged. All run-time parts stay in
     `kit-procgen` (ember-core only, rule 6 unchanged), Android-safe (node types registered by name with factories,
     no reflection, no threads). Editor parts live in `tools/editor` (package `levelgen`). Engine changes are made in
     this repository's engine copy and carried to `ember-2d` by cherry-pick when the developer asks (ADR-029).
     Every slice gets its own small feature demo; `demo-procgen` and the other demos are not edited.
- Alternatives:
  - **A third-party generator or node library:** none in the register; the steps are small and already owned,
    tested and deterministic.
  - **Generation in the editor only (bake everything):** simpler, but no seeds per run (roguelikes, replayable
    stages) and no run-time worlds, which items 4 and 5 require.
  - **An own level format instead of Tiled:** rejected by ADR-016; baked levels are ordinary Tiled maps.
- Consequences:
  - `kit-procgen` grows (packages `graph`, `state`; new steps), its public API stays additive: pipelines, steps and
    stored checksums keep working.
  - The editor gains a Level Graph tab, object editing on maps (useful far beyond rooms), a room view and Bake.
  - Generated levels can be saved by recipe, so saves stay small; a snapshot covers data changes after release.
  - The dependency register is unchanged (8A; 8B uses a registered artifact).
- Risks:
  - Determinism across graph edits and platforms: node-keyed streams, integer decisions, checksum tests on desktop
    and the emulator (as F-040).
  - Copying the level state at branches costs memory and time on large maps; measured in F-072 and F-078.
  - A save restored after the game's generator data changed: the fingerprint detects it; without a snapshot the
    game must fall back (documented, never a silent different level).
  - Editor scope: object editing and the node canvas are large; delivered in slices with their own specs.
- Impacted specifications: F-040 (extended, not replaced), F-072 (new, level graphs), F-073 to F-078 (planned),
  F-056 (object editing in the Map tab), F-013 (level state in saves), ARCHITECTURE.md (`kit-procgen` packages,
  `tools/editor` package `levelgen`), TECHNICAL_DECISIONS.md (D-030).

## Amendment 1 (Accepted 2026-12-09): metroidvania worlds and minimaps

- Status: Accepted (approved by the developer 2026-12-09, decisions 10A, 11A, 12A, 13A, 14A, 15A; decisions 1 to 9 unchanged)
- Context: the developer asked whether Ember2D can make metroidvania-style maps, and for minimap support.
  A metroidvania world is many side-on rooms laid out on a coarse grid of screen-sized cells, joined at doors on
  their edges, explored with backtracking, and gated by abilities and keys (double jump, dash, a red key). A minimap
  shows that grid: rooms as cells with walls and doors, unseen, seen and visited states, icons (save, boss, shop) and
  the player.
- **What works today:**
  - A hand-made metroidvania as **one large map** (Tiled or the editor's Map tab), with `kit-platformer`'s optional
    double jump, dash, wall slide and wall jump (F-015), camera bounds (`CameraFollow.bounds`), scene changes with
    transitions (`SceneManager`, F-010) for separate areas, and `WorldFlags` for collected items and opened doors.
  - Generated levels: `rooms_grid` makes Spelunky-style stages and `rooms_graph` top-down dungeons, each as one map;
    `JumpReachability` checks a single jump profile.
- **Gaps:**

  | Area | Missing |
  | --- | --- |
  | World layout | No world of several maps: Tiled's `.world` files (maps with world positions) are not read; no room-to-room neighbours, edge or door exits, or per-room camera bounds |
  | Playing a world | No loading of the current room and its neighbours, no room transitions (scroll or fade) inside one scene, no visited-room state in saves |
  | Gating | No locks and keys or ability requirements on doors (F-040 non-goal "lock-and-key puzzles beyond tags"); reachability has one jump profile, so no progression check ("with dash and double jump, everything is reachable; without, the start area only") |
  | Generation | No generator that lays rooms out on a screen-cell grid with backtracking loops and places keys before their locks |
  | Minimap | Nothing exists (the wiki only says to draw one in the UI): no map data from tile maps or worlds, no explored state, no widgets for a corner minimap or a full map screen, no editor preview |

- Decision (approved 2026-12-09: the recommended option of each item):
  10. **World layout format.** **10A:** Tiled's own `.world` JSON (maps with x and y; room tags and icons in each
      map's properties), read by a new `ember.tilemap.MapWorld` (libGDX `Json`, Android-safe); hand-made in Tiled or
      the editor, written by the generator. 10B: an own `*.world.json`.
  11. **How a world is played.** **11A:** one map per room; the current room and its neighbours loaded, the rest
      unloaded; exits at room edges and door objects; scroll or fade transitions inside one scene; camera bounds per
      room. 11B: the whole world as one big map with camera bounds switched per room region (simpler, more memory on
      phones, slower to edit).
  12. **Progression (lock-and-key).** **12A:** in `kit-procgen`: doors and connectors carry `requires` (an ability or
      key name), placed pickups carry `grants`; a `progression` check expands reachability with named ability
      profiles (`kit-platformer` builds `JumpReachability` profiles from a body with and without double jump, dash and
      wall jump) and reports what is unreachable; a `rooms_world` step lays rooms out on a screen-cell grid (main path,
      branches, loops, special rooms) and places keys before their locks. The check also works on hand-made worlds.
      12B: the check only, gating placed by hand.
  13. **Where minimaps live.** **13A:** `kit-common`, new package `minimap` (genre-neutral; built from a `TileMap` or
      a `MapWorld`; exploration state saved in `SaveData`; Scene2D widgets). 13B: `ember.ui` (would need a new
      `ui → tilemap` dependency rule). 13C: a new kit module.
  14. **Minimap styles.** **14A:** both: **room cells** (one cell per screen area; walls, doors, icons from room tags
      and `markers`; unseen, seen, visited) and **tiles** (one dot per tile or block of tiles, colour from a tile
      property `mapColor` or the cell kind, hidden until explored), each as a corner minimap and a full-screen map with
      pan, zoom, markers and a legend. 14B: room cells only first.
  15. **Editor.** **15A:** a World view in Phase I (rooms of a `.world` on a grid, drag to move, exits and gating
      drawn, problems from the progression check, minimap preview) after the Level Graph tab. 15B: worlds edited in
      Tiled only.
- Consequences: an engine change (`ember.tilemap.MapWorld`, reading Tiled `.world` files; no new dependency rule), a
  new `kit-common` package, new steps in `kit-procgen`; the F-040 non-goal "lock-and-key puzzles beyond tags" is lifted
  by F-080. F-077's multi-level runs move into F-079 (one world type for hand-made and generated worlds).
- Risks: loading neighbours on a phone within a frame budget (measured; preloading through asset groups); generated
  progression that is technically reachable but unpleasant (tuning, path length and backtracking limits as
  parameters); `mapColor` adds a tile property convention (documented in the tilesets guide).
- Impacted specifications: F-079 (map worlds), F-080 (progression), F-081 (minimaps), F-077 (multi-level runs move to
  F-079), F-015 (ability profiles for reachability), F-009 (Tiled `.world` files), F-013 (explored state in saves),
  ARCHITECTURE.md (`kit-common` package `minimap`).
