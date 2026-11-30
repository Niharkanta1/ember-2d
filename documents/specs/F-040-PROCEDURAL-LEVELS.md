# F-040 — Procedural level generation

- Status: Implemented 2026-12-01 (approved by the developer 2026-11-30 with the recommended answers; decisions at the
  end; all tasks approved 2026-11-30). I-1200 to I-1280 done (change notes and measured results at the end); guide
  chapter `06-procgen.md` waiting for review
- Phase: 6 (adopted extras)
- Module / package: new shared kit `kit-procgen` (`dev.ember2d.kit.procgen`, packages `grid`, `gen`, `rooms`,
  `paint`, `place`, `check`, `build`); platformer reachability in `kit-platformer`; dev-tools panel in
  `ember-devtools`
- Depends on: F-009 (Tiled maps and tilesets), F-006 (collision `TileGrid`), F-010 (prefabs, `MapSpawner`), F-008
  (assets), F-031 (occluders from tiles), F-030 (vision), F-014 (overlay)
- Tasks: I-1200 to I-1280 (approved, not started; listed at the end)
- Decision record: ADR-026 (accepted: new shared kit `kit-procgen`)

## Goal
Generate playable levels at run time for any kit (platformer, top-down shooter, RPG, roguelike, runner), from three
kinds of sources the designer already makes:
- **tilesets with autotile rules** (Tiled Wang sets or a bitmask table): algorithms shape the level, the painter
  picks the right tiles;
- **prebuilt rooms** (small Tiled maps with marked doors): rooms are stitched into a level that is always connected;
- **prebuilt levels or segments** (larger Tiled maps): chained or used as samples for wave function collapse.

The result is an ordinary `TileMap`, so rendering, collision, prefab spawning, light occluders, vision and AI work
exactly as with hand-made maps. Levels are **deterministic from a seed** (share a seed, get the same level), always
**checked playable**, and generated fast enough for loading screens on phones.

## Scope
**1. The level grid (`grid`).** An `IntGrid` of cell kinds (empty, floor, wall, water, platform, ... from data),
plus named marks (start, exit, room tags) and regions. Every generator writes it; the painter reads it.

**2. Shape generators (`gen`).** Each is a step with parameters from data:

| Generator | Good for | Notes |
|---|---|---|
| **Cellular caves** | caves, natural areas | fill, smooth n times, remove small pockets, keep the largest region or connect regions with tunnels |
| **BSP rooms and corridors** | dungeons | split, place rooms in leaves, connect siblings, optional loops |
| **Drunkard walk** | winding caves and paths | walkers with turn and branch chances, target fill |
| **Noise terrain** | platformer surfaces, overworld biomes | 1D height lines or 2D value noise with thresholds (own implementation) |
| **Room templates** | everything with designed rooms | see part 3 |
| **Wave function collapse** | towns, overworlds, decorations from a sample | simple tiled model from adjacency rules learned from a sample map, with bounded backtracking |

Steps chain in a **pipeline** (JSON): for example, a cave, then rooms carved into it, then the painter, then
placement. Custom steps are Java classes registered by name.

**3. Prebuilt rooms (`rooms`).**
- **Room files** are Tiled maps (any size) with an object layer `connectors`: each connector has a side (left, right,
  up, down), a position and a width; the map's properties give tags (`start`, `exit`, `boss`, `treasure`, `shop`),
  a weight and min and max counts.
- **Graph stitching** (top-down, roguelike): build a room graph (a main path of N rooms from start to exit, side
  branches, loop chance, special rooms at depths), then place rooms by matching connectors without overlap, with
  bounded backtracking; corridors join connectors that are not adjacent (straight or L-shaped, painted as floor).
- **Grid stitching** (platformers, Spelunky style): a W x H grid of room slots; a guaranteed path from the top row to
  the bottom row; each slot gets a template whose openings match what the path needs (left-right, plus down, plus
  up), others get any template; templates can contain **chance tiles** ("solid 50 %", "one of these 3 chunks") for
  variety inside a room.
- **Linear chains** (runners, linear platformer stages): prebuilt segments joined end to end where the exit edge of
  one matches the entry edge of the next (height and opening), with difficulty tags per segment.
- **Rooms keep their content:** tiles, object layers (enemies, items, lights, places for F-038), properties; objects
  are moved with the room.

**4. Painting tiles (`paint`).**
- **Tiled Wang sets** (corner, edge and mixed sets) read from the tileset's TSX, which libGDX's loader does not parse:
  the designer marks terrains in Tiled once; the painter picks matching tiles, with random choice among variants by
  their probability.
- **Bitmask tables** (JSON) for tilesets without Wang sets: 16-tile (4-bit) and 47-tile (blob) layouts, with variant
  lists.
- **Layers:** cell kinds map to terrains and layers (ground, walls, decoration); decoration passes scatter tiles by
  rules (grass on floors next to walls, 10 %).
- **Collision and properties:** the painted tiles carry their tileset properties, so `TileMap.collision()` works as
  for hand-made maps; one-way platforms included.
- Also usable alone: **autotile a hand-made map** at load time (paint a "terrain" layer in Tiled with one tile per
  terrain, get the final tiles).

**5. Placing content (`place`).**
- Rules from data: which prefab, how many (count range or density per 100 cells), where (on floor with headroom, on
  ground below air for platformers, next to walls, in rooms with a tag, at dead ends), distance from the start and
  from each other, hidden from the start (line of sight), on the main path or off it.
- Output: objects in an object layer with class = prefab name and properties, so `MapSpawner` spawns them as for
  Tiled maps. Also: lights, F-038 places and cover points, triggers.
- **Difficulty:** rules can scale with a `depth` or `difficulty` value passed to the generator.

**6. Checking (`check`).**
- **Connectivity:** flood fill from the start to the exit and to every required room or item.
- **Reachability** is pluggable: top-down walkability by default; `kit-platformer` supplies a jump-aware check (a
  graph of standable cells and jump arcs from the platformer body's jump height and run speed).
- Rules: minimum path length, room counts, no unreachable required content, no spawn inside walls.
- A failed check retries with a derived seed, up to a limit; the result reports attempts. Validation never silently
  returns an unplayable level.

**7. Building the map (`build`).**
- `MapBuilder` turns the grid, painted layers and objects into a libGDX `TiledMap` using the loaded tilesets, then
  `TileMap.of(...)`, ready for `TileMapRenderer`, `MapSpawner`, `Occluders.fromTileGrid`, vision and AI.
- **Background generation:** the data work (grid, stitching, painting, placement, checks) runs off the render thread
  (`generateAsync` returns a future-like handle); the `TiledMap` is assembled on the render thread (fast). Loading
  screens can show progress.
- **Export:** dev builds can write the generated level to a `.tmx` file to open in Tiled (debugging and "bake a good
  seed into a hand-made level").

**8. Debugging and tools.**
- F3 overlay: the seed, the generator's step times, attempts, the room graph drawn over the map.
- Dev tools (F1): regenerate with a new or typed seed, step through the pipeline (grid after each step), export TMX.
- A Gradle task to generate N seeds headless and report failures and timing (for tuning and CI).

**Demos (game-driven):**
- **Shooter:** a dungeon of prebuilt rooms (graph stitching with corridors) with enemies, items and the boss room.
- **Platformer:** a cave stage (cellular caves + Wang painting) and a Spelunky-style stage from room templates, checked
  with the jump-aware reachability.
- **RPG:** a small overworld or town by wave function collapse from a sample map of the existing tileset.
- **Stress Lab (F-037):** generation time per generator and size on desktop and the emulator.

## Non-goals
- Infinite or streamed worlds (chunks generated around the player); possible later on top of the same steps.
- Isometric and hexagonal maps (orthogonal only, like the engine's tilemaps).
- Generating art; generators use the designer's tilesets and rooms.
- Quest or story generation.
- Lock-and-key puzzles beyond tags (a later extension of graph stitching).

## User-facing behaviour
- In the shooter, "New run" builds a dungeon of 12 rooms in under a second on a phone; seed `7F3A-21C9` is shown on
  the pause screen and gives the same dungeon to a friend.
- In the platformer, every generated stage can be finished: the generator rejected the seeds whose gaps were too wide
  for the hero's jump.
- A designer adds a new room file with two connectors and a `treasure` tag, runs the game, and it appears in runs.
- In dev builds, F1 > Level > "Export TMX" opens the generated level in Tiled.

## API sketch
Package `dev.ember2d.kit.procgen` (`@PublicApi`) unless noted.

```java
public final class ProcgenKit { public static void register(StepRegistry steps); }   // built-in steps

public final class LevelGenerator {
    public LevelGenerator(Assets assets, StepRegistry steps);
    public GeneratedLevel generate(String pipelineId, long seed, GenParams params);   // blocking
    public GenerationJob generateAsync(String pipelineId, long seed, GenParams params);  // off the render thread
}
public final class GenParams { public int depth; public float difficulty; public final ObjectMap<String, String> values; }
public final class GenerationJob { public boolean done(); public float progress(); public GeneratedLevel result(); }

public final class GeneratedLevel {
    public TileMap map();                 // build on the render thread when generated async (finish())
    public long seed();
    public int attempts();
    public IntGrid grid();
    public RoomGraph rooms();             // null when no rooms were used
    public Vector2 start(Vector2 out); public Vector2 exit(Vector2 out);
    public void writeTmx(FileHandle file); // dev builds
}

// grid
public final class IntGrid {
    public IntGrid(int width, int height);
    public int get(int x, int y); public void set(int x, int y, int kind);
    public int width(); public int height();
    public void mark(String name, int x, int y); public GridPoint2 mark(String name);
}
public final class CellKinds { public int id(String name); public String name(int id); }   // from data

// custom steps
public interface Step {
    void run(GenContext c);               // read and write the grid, rooms, marks, objects
}
public final class GenContext {
    public IntGrid grid(); public RandomXS rng(); public JsonValue params(); public GenParams gen();
    public RoomGraph rooms(); public PlacedObjects objects(); public CellKinds kinds();
}
public final class StepRegistry { public void step(String name, Supplier<Step> factory); }
public final class RandomXS {             // a fixed, documented algorithm (xoroshiro128**), same on every platform
    public RandomXS(long seed); public int nextInt(int bound); public float nextFloat(); public RandomXS split(String salt);
}

// checking
public interface Reachability {
    boolean reachable(IntGrid grid, CellKinds kinds, GridPoint2 from, GridPoint2 to);
}
public final class WalkReachability implements Reachability { }
// kit-platformer: public final class JumpReachability implements Reachability { JumpReachability(float jumpHeight, float runSpeed, ...); }

// painting, usable alone on hand-made maps
public final class TerrainPainter {
    public static TerrainPainter fromWangSet(Assets assets, String tilesetId, String wangSetName);
    public static TerrainPainter fromBitmaskTable(Assets assets, String tableId);
    public void paint(IntGrid grid, CellKinds kinds, TiledMapTileLayer out, RandomXS rng);
}
```

## Data model
- **Pipelines** `levelgen/<id>.gen.json`:
  ```json
  {"version": 1, "size": [96, 64], "tileSize": 16, "kinds": ["empty", "floor", "wall", "water"],
   "steps": [
     {"step": "cave", "fill": 0.47, "smooth": 5, "minRegion": 40, "connect": true},
     {"step": "rooms_carve", "rooms": "rooms/cave_pockets", "count": [2, 4]},
     {"step": "marks", "start": "leftmost_floor", "exit": "farthest_floor"},
     {"step": "check", "reach": "walk", "minPath": 60},
     {"step": "paint", "tileset": "tiles.cave", "wangSet": "cave", "layers": {"wall": "walls", "floor": "ground"}},
     {"step": "decorate", "layer": "decor", "tiles": "tiles.cave/moss*", "on": "floor", "nextTo": "wall", "chance": 0.1},
     {"step": "place", "rules": [
        {"prefab": "bat",   "density": 0.6, "on": "floor", "minFromStart": 12},
        {"prefab": "chest", "count": [1, 2], "at": "dead_end", "offPath": true},
        {"prefab": "torch", "density": 0.3, "on": "wall_top", "light": true}]}],
   "attempts": 20}
  ```
- **Room sets** `rooms/<set>.rooms.json`: a list of room map asset IDs with tags, weights and counts (or a folder
  with every room's properties in Tiled).
- **Room maps:** Tiled maps; object layer `connectors` (rectangles on an edge; property `side`); map properties
  `tags`, `weight`, `min`, `max`; optional layer `chance` with chance tiles.
- **Bitmask tables** `tiles/<id>.autotile.json`: layout (`blob47` or `wang16`) and tile IDs per mask, variants with
  weights.
- **Saves:** games store the seed and parameters; the level regenerates identically.

## Dependencies
- `kit-procgen` depends on `ember-core` only (ADR-026 extends rule 6 with `kit-procgen`). Genre kits may use it;
  `kit-platformer` adds `JumpReachability`.
- libGDX `TiledMap`, `XmlReader` (TSX Wang sets), `Json`. **No new third-party library.** Random numbers use an own
  implementation of a published algorithm so seeds are stable across JVMs and Android.

## Lifecycle/resource ownership
- Pipelines, room sets and tables are assets (IDs, groups, hot reload). Room maps are loaded as Tiled maps through
  the asset manager in the scene's group.
- The generated `TiledMap` reuses the loaded tilesets' tiles (no new textures); the `GeneratedLevel` owns only the
  map structure and disposes it when the scene exits (the tilesets stay owned by the asset manager).
- Async jobs run on a single background executor owned by the generator; cancelling a job is safe; the render-thread
  part (`finish`) must be called before `map()`.

## Error handling
- Validation lists every problem with file and path: unknown steps and kinds, missing Wang sets, bitmask tables with
  missing masks, rooms without connectors or with connectors off the edge, impossible counts, unknown prefabs.
- A pipeline that fails its checks after all attempts throws `LevelGenerationException` with the last failure reason
  and seeds tried; games can fall back to a hand-made level.
- A Wang painter that finds no matching tile for a pattern uses the terrain's fill tile and reports the pattern once
  (dev builds draw a marker).
- Stitching that cannot place a required room within its backtracking budget counts as a failed attempt, with the
  reason.

## Performance considerations
- Grids are flat int arrays; flood fills and smoothing are iterative, allocation-light; WFC uses bitsets and a bounded
  backtracking stack.
- **Targets (release builds):**
  | Level | Desktop | API 23 emulator |
  |---|---|---|
  | 128 x 128 cave + paint + place | under 30 ms | under 150 ms |
  | 12-room dungeon, graph stitching | under 20 ms | under 100 ms |
  | 64 x 64 wave function collapse | under 200 ms | under 1 s |
  Measured by the Stress Lab; misses are reported with their cause.
- Map building on the render thread under 10 ms for 128 x 128 x 3 layers.
- Generation never runs during gameplay frames unless a game asks for it.

## Worked example
```java
// scene enter (a loading scene)
StepRegistry steps = new StepRegistry();
ProcgenKit.register(steps);
steps.step("lava_lakes", LavaLakes::new);                     // a game's own step
LevelGenerator generator = new LevelGenerator(context.assets(), steps);
GenParams params = new GenParams();
params.depth = run.depth();
job = generator.generateAsync("levelgen.dungeon", run.seed() + run.depth(), params);

// each frame of the loading scene
if (job.done()) {
    GeneratedLevel level = job.result();
    level.finish();                                            // builds the TiledMap on the render thread
    context.scenes().replace(new DungeonScene(level));
}

// DungeonScene.enter: everything else as for a Tiled map
TileMap map = level.map();
new TileMapRenderer(map, context.renderer(), context.time()).attachTo(sprites);
new MapSpawner(context.prefabs()).spawn(world, map);
collision.setTileGrid(map.collision());
```

## Acceptance criteria
1. The three demo generators (shooter dungeon, platformer cave and room grid, RPG wave function collapse) produce
   playable levels for 1,000 consecutive seeds each in a headless test: connected, required content reachable, no
   spawns in walls; platformer stages pass the jump-aware check.
2. The same seed and parameters give the identical level (tiles and objects) on desktop and Android (a checksum
   compared in the emulator run).
3. Wang-set painting matches Tiled's own result for a test map painted in Tiled (corner and edge sets).
4. Generated maps work with `MapSpawner`, collision, light occluders, vision and F-038 places with no changes to
   those systems.
5. Performance targets above are met or the measured times and causes are reported.
6. Every data error is reported with file and path; pipelines and rooms hot-reload (regenerate with F1).
7. TMX export opens in Tiled with layers, tilesets and objects intact.

## Tests
- Unit: the random generator against published reference values; each generator's invariants (cave connectivity
  after connect, BSP rooms inside leaves and non-overlapping, walker fill, WFC constraint satisfaction); stitching
  (connector matching, no overlap, main path length); bitmask and Wang painting on small grids against expected tile
  IDs; placement rules; reachability (walk and jump); map building.
- Property tests: 1,000 seeds per demo pipeline (criterion 1), with timing statistics.
- Determinism: checksums of generated levels stored in the test resources.
- Allocation: none per cell in the hot loops (smoothing, flood fill, painting), measured per generation.
- Architecture: `kit-procgen` depends only on `ember-core`.
- Manual: the three demo stages on desktop and the emulator; Stress Lab timings.

## Decisions (approved by the developer, 2026-11-30)
1. **Module:** a new shared kit `kit-procgen`, depending on `ember-core` only (ADR-026); `kit-platformer` provides
   `JumpReachability`.
2. **Wave function collapse ships after the other generators:** I-1250 comes last among the generators, after caves,
   BSP, walkers, noise, rooms and painting are delivered and measured.
3. **Platformer reachability** is an approximation of the hero's jump arc; designers tune room templates around it.
4. **Room art:** demo rooms are built from the demos' existing tilesets (original layouts, no new art).

## Risks
1. Determinism across platforms depends on integer arithmetic for decisions; floats only for parameters (checked by
   the checksum test in acceptance 2).
2. Wave function collapse may miss its time targets on phones; if so it is documented as a desktop or loading-screen
   generator.

## Tasks (approved; not started)
- **I-1200** `kit-procgen` core: grid, kinds, steps, pipeline JSON, random generator, map building, TMX export (ADR-026)
- **I-1210** Shape generators: cellular caves, BSP rooms and corridors, drunkard walk, noise terrain
- **I-1220** Painting: Wang sets from TSX, bitmask tables, decoration; autotiling hand-made maps
- **I-1230** Rooms: room files, graph stitching with corridors, grid stitching with chance tiles, linear chains
- **I-1240** Placement rules and checks; `JumpReachability` in `kit-platformer`; async generation
- **I-1250** Wave function collapse (simple tiled model) from a sample map
- **I-1260** Demos: shooter dungeon, platformer cave and room grid, RPG overworld; dev-tools panel
- **I-1270** Seed sweep Gradle task, determinism checksums, Stress Lab timings
- **I-1280** Guide chapter and wiki page

## Change notes (I-1200, 2026-12-01)
1. **Module `kit-procgen`** (ember-core only) with packages `grid` (`IntGrid`: cells y up like tile maps, marks,
   tagged regions; `CellKinds`), `build` (`TileLayers` of Tiled global ids, `PlacedObjects` in cell units,
   `MapBuilder`, `TmxWriter`, `Checksum`), `gen` and `paint` (first steps), and the root package: `RandomXS`
   (xoroshiro128** seeded by SplitMix64; `split(salt)` streams), `Step`, `StepRegistry`, `GenContext`, `GenParams`,
   `Pipeline` (JSON as in the data model, plus `"tiles"`: the map asset whose tilesets painted tiles come from),
   `LevelGenerator`, `GenerationJob`, `GeneratedLevel`, `LevelGenerationException`, `ProcgenDataException`,
   `GenerationFailed`, `ProcgenKit`.
2. **Attempts:** each step gets its own stream from the attempt's seed and its index and name; a step rejects an
   attempt with `GenContext.fail(reason)`; attempt n > 0 uses a seed derived from the seed
   (`GenerationJob.attemptSeed`); after `attempts` the exception lists every seed tried and the last reason.
3. **Deviation (architecture, Threading: no threads in kits):** `generateAsync` returns a `GenerationJob` that a
   loading screen advances with `work(millis)` each frame (steps run whole; `progress()`, `cancel()`), instead of a
   background executor. `GeneratedLevel.finish(pixelsPerUnit)` builds the map on the render thread.
4. **Deviation (rule 11: file types stay out of public APIs):** `GeneratedLevel.toTmx()` returns the TMX text instead
   of `writeTmx(FileHandle)`; tilesets are embedded (image path and tile properties as the source map gave them), so
   the file belongs next to the source map.
5. **Built-in steps so far:** `fill`, `border`, `rect`, `mark`, and `tiles` (one tile or a random one of a list per
   cell kind, on a named layer with properties). Objects of class `place` and `cover` go to a `markers` layer with
   `spawn = false`.

## Change notes (I-1210, 2026-12-01)
1. **Steps:** `cave` (`fill`, `smooth`, `minRegion`, `connect`, `tunnel`), `bsp` (`minLeaf`, `roomMin`, `padding`,
   `corridor`, `loops`, `tag`: rooms become tagged regions), `walk` (`walkers`, `fill`, `turn`, `branch`,
   `maxWalkers`, `width`; mark `walk_start`), `noise` (`height` mode: a surface from `base` and `amplitude`; `map`
   mode: `bands` of kinds by noise value). Kind names default to `floor`, `wall`, `empty` and are parameters.
2. **Helpers:** `GridRegions` (iterative flood-fill labelling, sizes, largest), `Carve` (L corridors, lines, joining
   every floor region to the largest by a breadth-first shortest tunnel), `ValueNoise` (lattice values from an integer
   hash, smoothed, octaves).

## Change notes (I-1220, 2026-12-01)
1. **`TerrainPainter`** (`paint`): `fromWangSet(tsxText, setName, file)` reads corner, edge and mixed Wang sets
   (colours, Wang ids, tile and colour probabilities) with `XmlReader`; `fromBitmaskTable(json, file)` reads
   `wang16` and `blob47` tables (missing masks are an error unless the table has `fill`). From a terrain per cell, a
   tile corner takes the highest terrain of its four cells (later colours win: walls over floor) and an edge the
   shared terrain or the lower one; the matching tile is chosen by probability; no match uses the terrain's full tile
   and is logged once. `autotile(map, terrainLayer, outLayer, firstgid, rng)` paints a hand-made map whose terrain
   layer's tiles name their terrain in a `terrain` property.
2. **Steps:** `paint` (Wang set; `tileset` is a `text` asset with the TSX, `terrains` maps cell kinds to colours,
   `firstgid`), `autotile` (bitmask table; `kinds`), `decorate` (`tiles`, `on`, `nextTo`, `chance`); all take
   `layer` and layer `properties`. `GenContext.assets()` for steps that read data.
3. **Engine:** a manifest asset type `text` (a `String`), for TSX files; the wiki's asset table lists it.
4. **Deviation (acceptance 3):** no map painted in Tiled is part of the test (Tiled is not available to the agent);
   the tests check the tiles Tiled defines for each corner and edge pattern of hand-made Wang sets.
5. Cell kinds map to one painting step per layer (instead of one step with a kind-to-layer map).

## Change notes (I-1230, 2026-12-01)
1. **Rooms (`rooms`):** `Room.fromMap(map, id, problems)` reads a room map: cells (wall: a `solid` tile or
   `kind = wall`; floor: any other tile; chance: a tile on the layer `chance` with a `chance` property), tile layers
   (global ids of the level's tileset), objects (moved with the room), connectors (rectangles on the object layer
   `connectors` with `side`), map properties `tags`, `weight`, `min`, `max`, `difficulty`. `RoomSet.load(assets, id)`
   reads `rooms/<set>.rooms.json` (entries override the map properties) and reports rooms without connectors,
   connectors off the edge and missing maps. `RoomGraph` (shared as `"rooms"`): placed rooms, links, depth, main path.
2. **Steps:** `rooms_graph` (main path of `count` rooms from a `start` to an `exit` room, `branches` with `special`
   tags first, straight corridors `corridor` [min, max] long with walls beside them, `loops`; it picks among every
   fitting option by weight and the space left to grow on; unused connectors are walled up), `rooms_grid` (equal
   rooms in `slots`, a path from the top row to the bottom row with the openings it needs; chance cells; the outer
   frame walled), `rooms_chain` (segments joined at their left and right connectors' heights; segments harder than
   `GenParams.difficulty` are left out). Marks `start` and `exit`; tags become grid regions.
3. **Changes from the spec:** path and plain branch rooms are the set's untagged rooms (tagged rooms only where their
   tag is asked for); lists, not libGDX arrays, in `RoomGraph` and `RoomSet` (nested iteration).

## Change notes (I-1240, 2026-12-01)
1. **Checks (`check`):** `Reachability` gives moves from a cell to every cell (`distances`); `WalkReachability`
   (registered as `walk`, `wall` blocking); the step registry keeps reachabilities by name (`reach(name, r)`), steps
   find them with `GenContext.reachability(name)`. Step `check`: `reach`, `marks` (default `exit`) reachable from
   `start`, `minPath`, `rooms` (a reachable region per tag), `objects` (every placed object on a reachable cell, not
   in a `solid` kind).
2. **Placement (`place`):** step `marks` (`leftmost`, `rightmost`, `top`, `bottom`, `center`, `random`, `farthest`,
   optional kind suffix; `on`, `ground`; existing marks kept unless `force`); step `place` with rules: `count` or
   `density`, `perDepth`, `required`, `on`, `at` (`any`, `ground`, `ceiling`, `dead_end`), `nextTo`, `room`,
   `minFromStart`, `maxFromStart`, `path` (`on`/`off` the shortest start-exit path, walk only), `hidden`,
   `minApart`, `anchor`, `layer`, `properties`; never on unreachable cells; one object per cell.
3. **`JumpReachability` (kit-platformer, which now depends on kit-procgen):** standing cells, walking, stepping off
   and falling, jumps up to `jumpHeight` and across `jumpDistance` (further when landing lower) with a clear arc
   (up, across at the higher height plus head room, down); one-way platforms passed from below; cells in the air up
   to a jump above a reached standing cell count as reached; `fromBody(body, cellSize, ...)` from the jump speed,
   gravity and run speed.
4. **Async:** done in I-1200 as cooperative jobs (`GenerationJob.work`).

## Change notes (I-1250, 2026-12-01)
1. **`WaveCollapse`** (simple tiled model, `gen`): learns neighbour pairs (right and up, so left and down) and tile
   frequencies from a sample; collapses the lowest-choice cell by frequency, propagates with bitsets (up to 1,024
   tiles), backtracks up to a budget (the last 64 decisions kept) and bans the failed choice; not periodic.
2. **Step `wfc`:** `sample` is a map asset (tile layer `layer`; a tile's kind from its `kind` property, `solid` as
   `wall`, else `floor`) or inline `rows`/`tiles`/`kinds`; writes the `out` layer and the grid's kinds; a collapse that
   fails every backtrack rejects the attempt. Learned rules are kept until the assets reload.
3. **Measured in the unit test (desktop, dev run):** 64 x 64 from a 4-tile sample, worst of 20 seeds 51 ms
   (the target is 200 ms); the emulator timing comes with I-1270.

## Change notes (I-1260, 2026-12-01)
1. **Demo (deviation, developer's rule 2026-11-30: existing demos are not edited):** a new feature demo
   `demo-procgen` instead of stages in the shooter, platformer and RPG demos and a Stress Lab option. One scene shows
   four pipelines (`levelgen/*.gen.json`): **Dungeon** (seven prebuilt dungeon-tileset rooms stitched by a room graph
   with corridors, a treasure room, slimes and coins placed by rules, a walk check), **Cave** (a side-on cellular cave
   autotiled with a wang16 table on Pixel Adventure's grass block, checked with `JumpReachability`, the exit the
   farthest reachable ground), **Rooms** (a 4 x 4 grid of side-on slot templates with chance tiles), **Town** (wave
   function collapse with neighbour context from a 16 x 10 sample, joined up and painted). The level is generated
   6 ms a frame (`GenerationJob.work`), shown whole (camera zoom), its objects spawned by `MapSpawner`, the start and
   exit marked; "New seed", "Again" (same checksum), and the dev tools' **Level** panel (`ProcgenPanel`: seed,
   attempts, checksum, step times, regenerate). Data and rooms come from `assets-src/demo-procgen/make_assets.py`.
2. **Kit additions found by the demo:** step `connect` (joins regions with tunnels), `wfc` with `"out": ""` (kinds
   only) and `"context": true` (tiles learned with which neighbours match, so shapes carry over), room maps with
   `empty = floor` (side-on rooms where no tile is air), `ProcgenPanel` (`kit.procgen.debug`).
3. **Acceptance 1:** `SeedSweepTest` runs all four pipelines for seeds 0 to 999 headless (a small TMX reader stands in
   for the asset manager): every seed gives a level, the exit and every placed object are reachable from the start
   (walk or jump) and nothing stands in a wall. Desktop, dev run: dungeon 0.14 ms mean (3.4 attempts), cave 0.8 ms
   (1.8), rooms 0.1 ms (1.0), town 81 ms mean, worst 611 ms (4.9 attempts: the context model meets contradictions).
4. **Not done:** TMX export from the dev tools (the panel cannot write files; `GeneratedLevel.toTmx()` gives the text);
   a playable hero in the stages (the demo is a viewer; playability is checked by the reachabilities).

## Change notes (I-1270, 2026-12-01)
1. **Seed sweep:** `gradlew :demos:demo-procgen:core:seedSweep -Pseeds=N` (headless, every pipeline, timings,
   attempts, failures; fails the build when a seed gives no level). `SeedSweepTest` keeps the 1,000-seed check in the
   test suite.
2. **Stored checksums:** `demos/demo-procgen/core/src/test/resources/checksums.txt` (seeds 0 to 3 and 7F3A21C9 of every
   pipeline), checked by `ChecksumTest`; `gradlew :demos:demo-procgen:core:checksums` prints the current values after
   a deliberate change.
3. **Deviation (developer's rule: existing demos are not edited):** timings come from the demo's **Time** button
   (20 seeds of each pipeline, every attempt counted) instead of a Stress Lab scene; the demo logs each level's full
   checksum, generation time and map build time.
4. **Fix found on Android 6:** `String.lines()` is missing there (the demo's timing log used it).

## Measured results (I-1270, 2026-12-01)
Generation (data work, every attempt), mean and worst over consecutive seeds:

| Pipeline (size) | Desktop, dev run, 200 seeds | API 23 emulator, release, 20 seeds | Attempts |
| --- | --- | --- | --- |
| Dungeon, 7 + 3 rooms (56 x 40) | 0.5 ms, worst 38 ms (first, JIT) | 0.4 ms, worst 1.0 ms | 2.7 to 3.5 |
| Cave + autotile + place (64 x 36) | 1.8 ms, worst 13 ms | 1.4 ms, worst 3.7 ms | 1.9 to 2.0 |
| Room grid 4 x 4 (40 x 32) | 0.2 ms, worst 4.7 ms | 0.3 ms, worst 0.7 ms | 1.0 |
| Town, wave function collapse with context (48 x 28) | 82 ms, worst 435 ms | 194 ms, worst 469 ms | 5.0 |

- **Determinism (acceptance 2):** the emulator's release build showed the same full checksums as desktop for seed
  7F3A-21C9 of all four pipelines (dungeon 533c40f44b79233d, cave ad67c0368f5df919, rooms d237825f04d84b2a, town
  b4a4f3c378eeeb34).
- **Map building** on the render thread: 0.06 to 0.37 ms on the emulator for these sizes (two or three layers).
- **Targets:** the room-stitched dungeon is far under its 100 ms (emulator) target; the cave pipeline is under its
  150 ms target at this size (128 x 128 was not measured); wave function collapse meets its 1 s emulator target
  (worst 469 ms) but the town needs about 5 attempts on average, because the context model (tiles with their
  matching neighbours) meets contradictions; more backtracking or a sample with more variety would cut that. In a
  loading screen it spreads over frames (the demo's town took 9 frames at 6 ms a frame on the emulator, 329 ms).

## Change notes (I-1280, 2026-12-01)
1. **Docs:** guide chapter `documents/guide/06-procgen.md` (draft), wiki page `Procedural-Levels` with Home, the
   sidebar, the dev tools' Level panel and kit-platformer's `JumpReachability`; ROADMAP lists the chapter.
