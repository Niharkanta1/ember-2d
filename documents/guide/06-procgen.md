# 06 — Procedural levels

This chapter generates levels at run time with Ember2D's procedural kit, `kit-procgen` (F-040, tasks I-1200 to
I-1280):
- a **level grid** of cell kinds that every step reads and writes, with marks (start, exit) and tagged regions;
- **pipelines** in JSON: shape generators, room stitching, painting, placement and checks, run with a seed;
- the result is an **ordinary tile map**: rendering, collision, `MapSpawner`, lights, vision and AI work unchanged;
- the **same seed gives the same level** on every device, and every level is **checked playable**;
- **level graphs** (F-072, section 8a) branch and merge: shapes made apart and put together;
- **saving and exporting** (F-073, section 8b): a save holds the recipe and the changes made in play; a level exports
  as a Tiled map that uses the project's tilesets.
- **progression** (F-080, section 8e): locks and keys checked before play, held at run time, and generated worlds of
  rooms whose locks open in order.
- **large worlds** (F-078, section 8f): regions filled by their own graphs, roads between them, maps up to
  256 x 256.

The example is the **procedural levels demo**, `demos/demo-procgen`.

> Status: draft, written 2026-12-01 from the delivered code and demo; waiting for the developer's review.
> Section 8a (level graphs, F-072) added 2026-12-09 from `kit-procgen`'s `graph` package and `demo-level-graphs`;
> waiting for review. Section 8b (saving and exporting, F-073) added 2026-12-09 from the `state` package and
> `demo-level-saves`; waiting for review. Section 8e (progression, F-080) added 2026-12-11 from kit-procgen's `world`
> package, kit-common's `Gates` and `demo-metroidvania-gen`; waiting for review.
> Section 7 gained `StepInfo` (F-075) 2026-12-12, then `StepSetup` and Play this seed (`DevLevel`, I-1431)
> 2026-12-12; waiting for review.
> Section 8e gained the World tab and `StepRegistry.profiles` (F-082) 2026-12-13; waiting for review.
> Section 8f (large worlds, F-078) added 2026-12-13 from the `subgraph` node, the `regions` and `road` steps and
> `demo-overworld`; waiting for review.

| Dungeon (rooms) | Cave (side on) | Room grid | Town (wave function collapse) |
|---|---|---|---|
| ![Rooms joined by corridors](../../wiki/images/procgen-dungeon.png) | ![A cave with grass edges](../../wiki/images/procgen-cave.png) | ![A 4 x 4 grid of rooms](../../wiki/images/procgen-rooms.png) | ![Streets and blocks](../../wiki/images/procgen-town.png) |

Run it: `gradlew :demos:demo-procgen:desktop:run` (`-Ddemo.procgen.level=0..3` through `JAVA_TOOL_OPTIONS` opens a
pipeline directly). The buttons switch pipelines, **New seed**, **Again** (the same seed: the same checksum), **Time**
(20 seeds of every pipeline, logged). A green coin marks the start, a heart the exit. F1 > Panels > **Level** shows the
seed, attempts, checksum and each step's time.

## 1. How it works
A **pipeline** is a list of steps. The `LevelGenerator` runs them in order on a `GenContext`: the `IntGrid` (one cell
kind per cell, y up like tile maps), painted `TileLayers`, `PlacedObjects`, marks and regions. Each step gets its own
random numbers (`RandomXS`, xoroshiro128**: the same on every platform) from the seed, the attempt and its place in the
pipeline. A step can reject the attempt (`c.fail(reason)`): a failed check starts again with a seed derived from the
first, up to `attempts` times; after that a `LevelGenerationException` lists every seed and the last reason.

```java
StepRegistry steps = new StepRegistry();
ProcgenKit.register(steps);                                  // the built-in steps and the "walk" reachability
steps.reach("jump", new JumpReachability(3, 5, new String[] {"rock"}, new String[0]));   // kit-platformer
LevelGenerator generator = new LevelGenerator(context.assets(), steps);

GenerationJob job = generator.generateAsync("levelgen/cave", seed, params);   // in a loading scene
// every frame:
if (job.work(6f)) {                                          // a few milliseconds of steps, then back to the frame
    GeneratedLevel level = job.result();
    level.finish(context.renderer().pixelsPerUnit());        // builds the TiledMap on the render thread
    TileMap map = level.map();                               // then exactly as for a Tiled map
    new TileMapRenderer(map, context.renderer(), context.time()).attachTo(sprites);
    new MapSpawner(context.prefabs()).spawn(world, map);
}
```
Kits run no threads (ARCHITECTURE.md), so `work(millis)` is how generation stays off the gameplay frames; `progress()`
feeds a loading bar. `generate(...)` does it all at once.

## 2. A pipeline
```json
{"version": 1, "size": [64, 36], "tileSize": 16, "kinds": ["empty", "air", "rock"],
 "tiles": "map.tiles_terrain", "attempts": 40,
 "steps": [
   {"step": "cave", "floor": "air", "wall": "rock", "fill": 0.47, "smooth": 5, "minRegion": 60, "tunnel": 3},
   {"step": "marks", "on": "air", "ground": true, "solid": ["rock"], "start": "leftmost"},
   {"step": "marks", "on": "air", "ground": true, "solid": ["rock"], "reach": "jump", "exit": "farthest"},
   {"step": "check", "reach": "jump", "minPath": 8},
   {"step": "autotile", "table": "tiles/grass", "kinds": ["rock"], "layer": "terrain"},
   {"step": "place", "reach": "jump", "solid": ["rock"], "rules": [
      {"prefab": "pickup/coin", "on": "air", "at": "ground", "density": 3, "minApart": 2},
      {"prefab": "enemy/slime", "on": "air", "at": "ground", "anchor": "bottom", "count": [3, 6],
       "minFromStart": 12, "minApart": 4}]}]}
```
`tiles` names a small map asset whose tilesets the painted tiles come from (load it like any map). Errors list every
problem with file and JSON path; pipelines reload with the assets.

## 3. Shape generators
| Step | Makes | Main parameters |
| --- | --- | --- |
| `cave` | cellular caves, joined by tunnels | `fill`, `smooth`, `minRegion`, `connect`, `tunnel` |
| `bsp` | rooms in a binary split, joined by corridors | `minLeaf`, `roomMin`, `padding`, `corridor`, `loops` |
| `walk` | drunkard walks | `walkers`, `fill`, `turn`, `branch` |
| `noise` | a side-on surface (`height`) or bands of kinds (`map`) | `base`, `amplitude`, `scale`, `octaves`, `bands` |
| `wfc` | wave function collapse from a sample | `sample`, `context`, `backtracks`, `out` |
| `fill`, `border`, `rect`, `mark`, `connect` | the basics | `kind`, ... |
| `regions`, `road` | tagged rectangles for subgraphs; cheapest roads between marks (section 8f) | `tag`, `size`, `count`; `to`, `costs` |

**Wave function collapse** learns which tiles sit next to which in a small sample and fills the grid so every pair was
seen. With `"context": true` each tile is learned with which neighbours match, so shapes (blocks, streets) carry over
even from a two-tile sample; the town uses it, then `connect` joins any islands.

## 4. Prebuilt rooms
A room is a small Tiled map: its tiles (solid tiles are wall), objects (moved with the room), and **connectors** on an
object layer `connectors` (rectangles on the edges, property `side`). Map properties `tags` (start, exit, treasure,
...), `weight`, `min`, `max`, `difficulty`; `empty = floor` for side-on rooms where no tile means air. A room set lists
the room maps:
```json
{"version": 1, "rooms": [{"map": "room.start", "max": 1}, {"map": "room.exit", "max": 1},
  {"map": "room.vault", "max": 1}, {"map": "room.hall", "weight": 3}, {"map": "room.cross", "weight": 2}]}
```
- `rooms_graph`: a main path of `count` rooms from the start room to the exit room, `branches` (the `special` tags
  first), straight corridors between matching connectors, `loops`; unused doorways are walled up.
- `rooms_grid`: equal rooms in `slots`, a path from the top row to the bottom row with the openings it needs
  (Spelunky style); tiles on a `chance` layer are rock or air by their `chance`.
- `rooms_chain`: segments left to right, doorways at matching heights; segments above the difficulty are left out.

The stitched `RoomGraph` (rooms, links, depth, main path) is shared as `level.shared("rooms")`.

**Generated rooms (F-076):** a level graph can make rooms too. End it with a `connectors` node:
`{"type": "connectors", "floor": "floor", "width": [3, 3], "sides": ["left", "right"]}` finds the runs of floor
on the grid's edges and adds one connector per opening (shorter ones are left out, longer ones cut to the maximum,
centred). Marks named `door_<side>` place that side's connectors instead. A `room` header in the graph,
`"room": {"tags": ["hall"], "weight": 2, "max": 3}`, gives the map properties. The editor's **Bake to Room** writes
such rooms into `rooms/` (guide `08-editor.md`, "Baking"); `demos/demo-bake` stitches three baked rooms.

### Seamless rooms (F-077)
Rooms drawn one by one show their edges where a corridor or another room joins them. To avoid that, draw the walls
on a tile layer named `terrain` with the terrain brush, and give the stitcher a `terrain` parameter:
```json
{"step": "rooms_graph", "rooms": "rooms/caverns", "count": 8,
 "terrain": {"layer": "terrain", "table": "tiles/grass", "kind": "wall"}}
```
- The stitcher reads each terrain tile as a cell kind, does not paste the layer, and paints it once over the whole
  level after the corridors. Walls then join across seams.
- `table` is a bitmask table (F-057); `kind` defaults to the table's terrain.
- With a Wang set, give `"tileset": "<TSX text asset>", "wangSet": "walls"` and, if the colour names are not
  cell kinds, `"terrains": {"wall": "stone"}`. `firstgid` is the tileset's first GID in the tile source (default 1).
- A terrain tile that is not in the table or set is an error naming the room, the cell and the GID.
- Other layers (floor, decoration, `chance`) are pasted as before. Levels without `terrain` are unchanged.

**Markers.** Point objects on an object layer `markers` in a room (`enemy_spot`, `poi`, `spawn`: the name is the
type) are copied into the level's `markers` layer (not spawned), with their properties and a `room` property (the
room's map ID).
- The game reads them with `level.markers()`.
- `place` can use them: `{"prefab": "enemy/slime", "at": "marker:enemy_spot", "count": [2, 5]}` puts slimes only
  on those cells.

**Rooms generated per level.** A room set entry can name a room graph (see "Generated rooms" above) instead of a map:
`{"graph": "levelgen/cave_room", "count": 2, "weight": 2}`. The stitcher's `rooms` may also be a list:
`["rooms/caverns", {"graph": "levelgen/cave_room", "count": 2}]`.
- Each level generates its own rooms from its seed. Their IDs are `gen:levelgen/cave_room/0` and `/1`.
- The entry's `tags`, `weight`, `min`, `max` and `difficulty` replace the graph's `room` header.

**Several tilesets.** The tile source map may list several tilesets (`terrain.tsx` at 1, `water.tsx` at 243).
- Room maps may use any of them, with the same first GIDs.
- A room tileset that differs (name, first GID or image) is an error naming both.
- Exported and baked levels write every tileset.

`demos/demo-room-terrain` stitches one room set both ways. Press **Seamless** and **Pasted** to compare the seams for
the same seed:
- blue hearts mark points of interest; faint red coins mark enemy spots, where the slimes stand;
- the pool's water comes from the second tileset;
- two cave rooms per level are generated;
- **Time** compares the two; the terrain pass costs about 0.5 ms a level on desktop, 0.7 ms on the API 24 emulator.

## 5. Painting
- `paint` with a **Tiled Wang set** (corner, edge or mixed), read from the tileset's TSX (a `text` asset; libGDX skips
  Wang sets): `terrains` maps cell kinds to the set's colours; later colours win at corners (walls over floor).
- `autotile` with a **bitmask table** (`wang16` or `blob47` JSON), for tilesets without Wang sets: the cave paints
  Pixel Adventure's grass block this way.
- `tiles` (one tile, or a random one of a list, per kind) and `decorate` (scatter tiles by kind and neighbour).
- Hand-made maps: `TerrainPainter.autotile(map, "terrain", "ground", firstgid, rng)` paints a terrain layer at load.

## 6. Placement and checks
- `marks`: `leftmost`, `rightmost`, `top`, `bottom`, `center`, `random`, `farthest` (by moves from the start); `ground`
  for platformers.
- `place`: rules with `count` or `density`, `perDepth`, `on`, `at` (`ground`, `ceiling`, `dead_end`), `nextTo`,
  `room`, `minFromStart`, `path` (on or off the way to the exit), `hidden`, `minApart`, `layer`, `properties`.
  Objects never go where the player cannot get. They become Tiled objects with the prefab as class; places and cover
  points go to a `markers` layer that is not spawned.
- `check`: the exit (and listed marks) reachable from the start, `minPath`, a reachable room per listed tag, every
  object reachable and not in a wall.
- **Reachability** is pluggable: `walk` (built in) or kit-platformer's `JumpReachability` (stand, walk, fall, and jump
  up to a height and across a distance with a clear arc; `fromBody` from a `PlatformerBody`).

## 7. Your own step
```java
steps.step("lava_lakes", () -> c -> {
    IntGrid g = c.grid();
    int lava = c.kinds().id("lava");
    for (int i = 0; i < 3; i++) {
        g.fill(c.rng().nextInt(g.width() - 6), c.rng().nextInt(g.height() - 4), 6, 4, lava);
    }
});
```
Keep state in the context (steps are shared by every generation of their pipeline); read data through `c.assets()`.

To give the editor's Level Graph tab a form for your step (guide `08-editor.md`, "Level graphs"), register it with
a `StepInfo`: a palette category, a help line, and its parameters with their types, defaults and ranges. Steps without
one still work; the editor shows their fields as JSON.
```java
steps.step("lava_lakes", LavaLakes::new, new StepInfo(StepInfo.SHAPE, "a few lakes of lava",
        List.of(ParamInfo.number("count", ParamInfo.Type.INT, "3", 1, 20, "lakes"))));
```
Every built-in step is described this way (`StepRegistry.info(name)`). `steps.describe(name, info)` describes a step
that is already registered.

So that the editor's preview can run your steps, put them in a `StepSetup` and list that class in
`core/src/main/resources/META-INF/services/dev.ember2d.kit.procgen.StepSetup`. Your game should register through the
same class, so the game and the editor use the same registry. After **Build** in the preview, the editor finds the
class on the game's classpath. The example is `demos/demo-graph-preview` (`DemoSteps`: a `lanterns` step and the
`jump` check):
```java
public final class DemoSteps implements StepSetup {
    @Override
    public void register(StepRegistry steps) {
        steps.reach("jump", new JumpReachability(3, 5, new String[] {"rock"}, new String[0]));
        steps.step("lanterns", Lanterns::new, new StepInfo(StepInfo.PLACE, "...", List.of(...), false));
    }
}
// in the game
StepRegistry steps = new StepRegistry();
ProcgenKit.register(steps);
new DemoSteps().register(steps);
```

**Play this seed.** The editor's preview can start the game's dev run at a graph, seed and set of values. It passes
them as the system properties `ember.levelgen.graph`, `ember.levelgen.seed` and `ember.levelgen.params`
(`name=value;name=value`). `LevelGenerator.generateAsync(id, seed, params)` applies them by itself, once, to the
first generation of that ID; later generations, such as "New seed", use your own seed again. If your game picks its
first level itself, read the properties with `DevLevel.requested()`; `demo-graph-preview` does this to open the
requested graph. Only the editor's Gradle init script sets these properties, on the desktop `run` task, so release
builds and Android never see them.

## 8. Testing and tuning
- `gradlew :demos:demo-procgen:core:seedSweep -Pseeds=1000` generates every pipeline over that many seeds and reports
  timings, attempts and failures; `SeedSweepTest` does it in the test suite with its own reachability checks.
- `ChecksumTest` compares fixed seeds with `checksums.txt`, so a level never changes by accident; `GeneratedLevel
  .checksum()` is the same on desktop and Android (checked on the API 23 emulator).
- `GeneratedLevel.toTmx()` gives the level as a Tiled map to inspect or to bake a good seed into a hand-made level.

## 8a. Level graphs
A **level graph** (`*.graph.json`, F-072) is a pipeline that can branch and merge: every node is a step with an
`id`, its input (`in`) and its own parameters. Two branches make shapes on their own, a `merge` node puts one into the
other, and the nodes after it work on the result. The example is `demos/demo-level-graphs`:

| Graph | What it does |
| --- | --- |
| Dungeon (converted) | demo-procgen's dungeon pipeline turned into a graph: the same levels, the same checksums |
| Flooded dungeon | a dungeon of rooms and a cave branch merged where the dungeon has floor; water painted after the merge, slimes on dry floor |
| Platformer | a chain of room segments and a noise-hills branch merged around them; the exit is the farthest spot a jump reaches |

Run it: `gradlew :demos:demo-level-graphs:desktop:run` (`-Ddemo.levelgraphs.level=0..2` through `JAVA_TOOL_OPTIONS`
opens a graph directly, `-Ddemo.levelgraphs.time=true` runs Time once the first level shows). The sliders are the
graph's declared parameters: releasing one makes the level again with the new value. **New seed**, **Again** and
**Time** work as in demo-procgen; F1 > Panels > **Level** lists every node's time.

```json
{ "version": 1, "size": [56, 40], "tileSize": 16, "kinds": ["empty", "floor", "wall", "water"],
  "tiles": "map.tiles_flooded", "attempts": 30,
  "params": [ {"name": "rooms", "type": "int", "default": 7, "min": 4, "max": 10} ],
  "nodes": [
    {"id": "base", "type": "fill", "kind": "empty"},
    {"id": "dungeon", "type": "rooms_graph", "in": "base", "rooms": "rooms/dungeon", "count": {"$": "rooms"}},
    {"id": "caves", "type": "cave", "fill": 0.56, "smooth": 4, "minRegion": 0, "floor": "water", "wall": "empty"},
    {"id": "flood", "type": "merge", "in": {"a": "dungeon", "b": "caves"}, "mode": "kinds", "kinds": ["water"],
     "where": ["floor"], "tiles": "keep"},
    {"id": "water", "type": "tiles", "in": "flood", "layer": "floor", "tiles": {"water": [73, 74, 75, 76]}},
    {"id": "out", "type": "output", "in": "water"} ] }
```
(Shortened from `levelgen/flooded_dungeon.graph.json`, which also places enemies and checks the level.)

- **Nodes:** `id` (unique), `type` (any step name, `merge` or `output`), `in` (one input, or `{"a": ..., "b": ...}`
  for `merge`); a node without `in` starts a branch on an empty level. `enabled: false` passes its input through;
  `label` and `editor` are for the editor. Every other field is the step's parameter, as in a pipeline.
- **Order:** inputs before the nodes that use them, otherwise file order. Nodes that do not lead to `output` are not
  run and are listed as warnings.
- **`merge`** picks cells and puts b's kind there (or `as`), b's tiles (`tiles: "keep"` keeps a's) and b's objects
  (`objects`: `split`, `a`, `b`, `both`). `mode`: `over` (every cell where b is not empty), `kinds` (b's kind in
  `kinds`), `rect`, `region` (a's tagged region); `where` limits it to cells where a's kind is in the list.
- **Parameters:** `params` declares names with a type, default, `min` and `max`; `{"$": "rooms"}` anywhere in a node
  uses the value. `depth` and `difficulty` are built in. A game passes values in `GenParams.values`; a wrong type or a
  value out of range is an error, not a guess.
- **Random numbers:** each node has its own stream from the attempt seed and its ID, so changing one node leaves the
  nodes that are not after it unchanged. Placed objects get a `genId` (`"pickups/3"`), the same for the same seed.
- **Pipelines still work:** `generate(id, ...)` takes either; `PipelineGraphs.convert(pipeline)` turns a pipeline into
  a graph with the same results (the demo's `ConversionTest` checks all four demo-procgen pipelines over 1,000 seeds).
- **Tools:** `generateAsync(graph, seed, params, GraphRun.defaults().keepStates())` keeps every node's result
  (`job.nodeState(id)`); `job.failedNode()` and `job.lastReason()` say which node failed and why.

## 8b. Saving and exporting levels
The example is the **level saves demo**, `demos/demo-level-saves`: `gradlew :demos:demo-level-saves:desktop:run`.
A hero walks a generated dungeon (arrow keys or WASD, the on-screen arrows on phones), takes coins, opens chests by
walking into them and digs walls (X, Space or **Dig**). **Save**, **Quit**, then **Continue** on the title: the same
level comes back with the coins gone, the chests open and the walls dug.

A save does not store the level. It stores the **recipe** and the **changes** (package
`dev.ember2d.kit.procgen.state`):

```java
GeneratedLevel level = generator.generate("levelgen/dungeon", seed, params);
LevelState state = LevelState.of(level, params);   // graph ID, seed, the attempt that worked, parameters, checksum
state.keepSnapshot(level);                         // optional: the level as generated, for after an update
level.finish(ppu);
IntArray spawned = new MapSpawner(prefabs).spawn(world, level.map());
LevelEntities ids = LevelEntities.of(level, spawned);   // generated object ID <-> entity

state.changes().removeObject(ids.genId(coin));          // a coin taken
state.changes().setProperty(ids.genId(chest), "Chest.open", true);
state.changes().setTile("walls", x, y, 0);              // a wall dug
save.put("level", state, LevelState.CODEC);             // in your SaveData, under any key
```

Continue:

```java
LevelRestore r = generator.restore(save.get("level", LevelState.CODEC, null));
GeneratedLevel level = r.level();   // changes applied; finish, draw and spawn it as usual
```

- **Changes:** `setTile(layer, x, y, gid)` (0 clears), `removeObject`, `moveObject`, `setProperty` (string, int,
  float or boolean; `MapSpawner` passes `Chest.open` to the component's field as for a hand-made map), `addObject`
  (returns an ID such as `"+1"` for the other calls). A later change to the same cell or object replaces the earlier
  one. Changes name objects by their `genId`, which stays the same for the same seed.
- **Only the attempt that worked runs again:** the save keeps its seed, so a level that took five attempts restores
  in one.
- **After an update** that changed the generator data (a room set, a graph, a step), the regenerated level no longer
  has the saved checksum. `r.outcome()` says what happened:

  | Outcome | When | The level |
  |---|---|---|
  | `EXACT` | the data gives the same level | regenerated, changes applied |
  | `SNAPSHOT` | the data changed, the save kept a snapshot | the saved level, changes applied |
  | `DATA_CHANGED` | the data changed, no snapshot | a new level from the same seed, changes **not** applied |

  With `DATA_CHANGED` the game decides what to tell the player (`r.message()` has a line). The demo's title has
  **Rooms: changed** (the room set a later version might ship) and **Saves keep a snapshot** to try all three.
- **Size:** the demo's save is about 950 bytes of JSON; with a snapshot about 7 KB (56 x 40, two tile layers).
- **Grid kinds are not saved:** play changes the map (tiles and objects). A game whose movement reads the grid, like
  the demo's, updates it from the tiles (the demo walks where the `walls` layer is empty).

**Export as a Tiled map:** `LevelExport.tmx(level, tilesets, params)` returns TMX text that refers to the project's
own TSX tilesets (`LevelExport.tilesetsOf(tileSourceTmxText, "maps", "levels")` finds them and makes the paths
relative), so the file opens in Tiled and the editor's Map tab. Its map properties record `ember.level.source`,
`.seed`, `.attemptSeed`, `.checksum` and `.param.<name>`; objects keep their type, name, properties and `genId`.
`LevelExport.tmj` writes Tiled JSON and needs JSON (`.tsj`) tilesets. The kit returns text; your tool writes the file.
In the demo, desktop dev runs have **Export TMX**, which writes `levels/dungeon_<seed>.tmx` next to the demo's maps
(`assets/levels/dungeon_7F3A21C9.tmx` is one).

**Pinned levels (F-076):** a designer's changes kept with the recipe, as a file the game ships
(`levels/<name>.level.json`):

```json
{"version": 1, "source": "levelgen/dungeon_graph", "seed": "000000000000002a", "params": {},
 "changes": {"tiles": [{"layer": "walls", "x": 3, "y": 4, "gid": 0}], "added": 2,
  "objects": [{"id": "2:place/9", "removed": true}, {"id": "2:place/0", "x": 42.5, "y": 28.5},
   {"id": "+1", "type": "pickup/heart", "layer": "objects", "x": 28.5, "y": 19.5}]}}
```

```java
GeneratedLevel level = PinnedLevel.load(generator, assets, "levels/keep");   // generated, the changes applied
```

The changes are the same as a save's (above), so `PinnedLevel.load` gives the level a restore with the same changes
would. Unlike a restore, a changed graph is not an error: the file follows the graph. Changes whose target is gone
(an object the graph no longer places, a missing layer) are skipped with a warning, and `pinned.orphans(generated)`
lists them. The editor writes these files (guide `08-editor.md`, "Pinned levels"); `PinnedLevel.of`, `changes()` and
`toJson()` let a tool of your own write them too.

## 8c. Map worlds
Not every world is generated. A **map world** is a set of hand-made room maps placed side by side in Tiled's World
view (a `.world` file). The example is the **map world demo**, `demos/demo-map-world`: `gradlew
:demos:demo-map-world:desktop:run`. Run with the arrow keys and jump with Space. Walking off an open edge scrolls into
the next room. Up in front of a door fades to the other door. **F5** saves, and the next start continues there. **N**
starts a new game. On phones: the joystick, **A** to jump, **^** for doors, **S** to save.

Six rooms of two sizes, in `assets/maps/castle.world`:

| Room | Size (tiles) | Exits |
| --- | --- | --- |
| hall | 20 x 12 | gallery (right), door to the crypt |
| gallery | 40 x 12 | hall, tower; the camera follows inside it |
| tower | 20 x 24 | gallery (upper half), garden (lower half) |
| garden | 20 x 12 | tower only (a dead end) |
| crypt | 20 x 12 | vault, door to the hall |
| vault | 20 x 12 | crypt only (a dead end) |

**Reading the world** (`ember-core`, `dev.ember2d.tilemap`). `MapWorld.load(assets, "world.castle", ppu)` reads the
`.world` file as a `json` asset. Each map it names must be in the manifest. Every room has a name (its file name), a
map asset ID, a size, and a place in world units, with y up. Two rooms whose edges touch are neighbours. Each touching
stretch of edge is a `WorldExit` on both rooms, so the world has no extra data for exits. Use `world.exitAt(room, side,
along)` to look one up. A gap in a room's outer wall should only be where an exit is; the demo's `WorldDataTest`
checks this for every room. **Doors** are objects with an `exit` property (the target room). `to` names the object
in the target room where the player arrives (its bottom centre). `transition` is `fade` (the default), `scroll` or
`cut`. Put doors on a layer with `spawn = false` so they are not spawned. `MapWorld.builder(ppu)` makes worlds in
code.

**Playing the world** (`kit-common`, `dev.ember2d.kit.common.world`). One scene plays every room through a
`RoomRunner`:

```java
MapWorld map = MapWorld.load(context.assets(), "world.castle", r.pixelsPerUnit());
rooms = new RoomRunner(context, world, collision, map, hero, new RoomListener() {
    public void roomEntered(WorldRoom room, TileMap tiles) {        // draw the new room
        renderers.put(tiles, new TileMapRenderer(tiles, r, context.time()).attachTo(sprites));
    }
    public void roomLeft(WorldRoom room, TileMap tiles) {           // stop drawing the old one
        sprites.removeLayerContent(renderers.remove(tiles));
    }
}).camera(r.camera(), follow);
rooms.enter("hall", 2f, 1f);
// every frame, also while paused:
rooms.update(context.time().unscaledDelta());
if (input.justPressed("door")) rooms.useDoor();
```

- Each room keeps **its own coordinates**: (0, 0) is its bottom-left corner. Entering a room builds its map, adds
  its collision grid (the old grid is removed with `Collision.removeTileGrid`) and spawns its objects with
  `MapSpawner`. It sets the camera bounds to the room and moves the player, an entity your game made once.
- When the player's position crosses an edge with a neighbour, the runner **scrolls**. Game time pauses while the
  camera slides from the old view to the new one (0.4 s, `scrollSeconds`), and the old map is drawn beside the new
  one. The player keeps their world position and velocity. A **door fades**: `cover()` goes from 0 to 1 and back over
  0.3 s each way (`fadeSeconds`). Draw a black full-screen image with that opacity; the demo uses a Scene2D `Image`.
- Entities spawned from a room are destroyed when you leave it, so enemies reset. Tag an entity `persistent` to keep
  it.
- **Asset groups:** give every room map its own group, named by its asset ID (`"group": "room.hall"`). The runner
  then starts loading the neighbours and door targets after each entry, and unloads rooms two steps away.
  `manageGroups(false)` turns this off when all maps share one group. `maps(RoomMaps)` supplies maps built in code.
- **Saving:** `rooms.progress()` is a `WorldProgress`: the rooms visited, in order, plus the current room and
  position. Save it with `WorldProgress.CODEC`. To continue, call `rooms.restore(saved)` and then
  `rooms.enter(saved.room(), saved.x(), saved.y())`.

The demo has a **scripted walk** through all six rooms that moves the hero by script, not by physics:
`-Ddemo.mapworld.walk=true` on desktop, or
`adb shell am start -n dev.ember2d.demo.mapworld/.android.AndroidLauncher --ez walk true`. The headless
`WalkTest` runs the same walk.

Measured on the API 23 emulator (release build, scripted walk, fresh boot): the world file read in under 1 ms, and
each room change in 0.09 to 0.68 ms. The longest frame in the three frames after any room change was 19.1 ms. On an
emulator that had run for a long time, ordinary frames took about 31 ms and frames after a change up to 47 ms, so
measure on a fresh start.

## 8d. Minimaps
A **minimap** shows what the player has explored. The example is the **minimap demo**, `demos/demo-minimap`:
`gradlew :demos:demo-minimap:desktop:run`. It has the castle of the map world demo (§8c) and a generated cave. **M**
(Tab, Select on gamepads, the **M** button on phones) opens the full map. **C** switches between the castle and the
cave. **F5** saves both maps' exploration.

Everything is in `kit-common`, package `dev.ember2d.kit.common.minimap`. There are three parts:

- **`MinimapData`:** what the map shows. Build it once per world or level.
- **`Exploration`:** what the player has seen. It is saved with the game.
- **Two Scene2D widgets:** `MinimapWidget` (the corner map) and `FullMapView` (the full map).

**Two styles.**

| Style | Built with | One cell is | Shows |
| --- | --- | --- | --- |
| Room cells | `MinimapData.ofWorld(world, cellW, cellH, maps)` | a screen of a room (the demo: 20 x 12 units) | rooms, walls, open exits, icons |
| Tiles | `MinimapData.ofTileMap(map, block)` | a block of `block x block` tiles | a coloured dot |
| Colour grid | `MinimapData.ofColours(colours, cols, rows, cellW, cellH)` | one grid cell | a coloured dot |

- **Room cells:** cells are counted from the world's top-left corner, as Tiled lays the rooms out. Put rooms on
  multiples of the cell size. The demo's crypt and vault are at y = 576 px, not 480 as in `demo-map-world`.
  - A side of a cell is a **wall** unless the room continues there or an edge exit (§8c) leads out.
  - **Icons** come from three places:
    - a room map's `mapIcon` property (the demo: `save` in the hall, `boss` in the vault, `shop` in the garden);
    - objects with a `mapIcon` property (the tower's `chest`);
    - door objects, which get the `door` icon.
  - `maps` loads each room's map to read icons. The demo loads each room's asset group once for this, then unloads
    it. With `null` no maps are read; call `addIcons(room, map)` when a room is entered instead.
- **Tiles:** a block takes its colour from the first tile, top layer first, that has a **`mapColor`** tile property
  (`#RRGGBB` or `#RRGGBBAA`, set in the tileset). Without one, a block is wall colour if any tile in it is solid,
  floor colour if it has any tile, and not drawn if empty. Hidden layers are skipped. A bad `mapColor` logs a warning
  naming the map and tile, and the tile counts as floor.
- **Generated levels:** kit-common does not know kit-procgen, so `MinimapGrids.of(level, colours)` in kit-procgen
  returns a plain `int[]` of colours by cell kind. `MinimapGrids.defaults()` gives colours for wall, floor, corridor,
  door, platform and water. Pass the array to `ofColours`. The demo's cave uses `ofTileMap`, with colours from its
  tileset.

**Exploration.** Call `explored.visit(worldX, worldY)` every frame with the player's world position. For a map world,
use `world.toWorld(rooms.room(), x, y, out)` to get it. The call allocates nothing.

- **Room cells:** entering a room marks all its cells **visited**. Rooms behind its open exits become **seen** and
  are drawn dimmed. Rooms behind doors stay hidden.
- **Tiles:** the blocks within `revealRadius` of the player are revealed. The default is 6 cells.
- **Other ways to show the map:**
  - `reveal(rect)` shows an area without visiting it, for example a map item.
  - `seeRoom(name)` shows one room.
- **Markers:** the player places markers by tapping the full map (up to 16). Tapping a marker again removes it.
- **Saving:** save with `Exploration.codec(data)`. The codec needs the map to read a save back:

```java
MinimapData data = MinimapData.ofWorld(map, 20f, 12f, room -> TileMap.load(assets, room.mapId(), ppu));
Exploration explored;
try {
    explored = save.get("map", Exploration.codec(data), null);
} catch (IllegalArgumentException e) {      // a save for another map size
    explored = null;
}
if (explored == null) explored = new Exploration(data);
MinimapStyle style = MinimapStyle.plain(whitePixel);   // any plain white TextureRegion
MinimapWidget mini = new MinimapWidget(data, explored, style);
FullMapView full = new FullMapView(data, explored, style);
full.setFillParent(true);
ui.stage().addActor(full);
// every frame
explored.visit(px, py);
mini.setPlayer(px, py);
full.setPlayer(px, py);
if (input.justPressed("map")) full.toggle();
full.update(input, delta);
// saving
save.put("map", explored, Exploration.codec(data));
```

- **The save** holds the map's kind and size, `seen` and `visited` as run-length text (`"12*0,3*1"`), and the
  markers. The demo's 128 x 128 cave saves in well under 4 KB.
- **A save made for another map** (different kind or size) throws `IllegalArgumentException` naming both sizes.
  Start fresh then.

**The widgets.** Both draw through the UI batch: shapes are a tinted white region, and icons are images from
`style.icons` or coloured dots from `style.iconColours`. `MinimapStyle.plain(white)` has colours for `save`, `boss`,
`shop`, `exit` and `door`. Any other icon name is drawn as a `marker` dot and logged once.

- **`MinimapWidget`:** centres on the player at a fixed scale (`cellPixels`, `dotPixels`) and clips to its box.
- **`FullMapView`:** starts fitted to the screen and zooms up to 4x.
  - **Zoom:** the mouse wheel, pinch, or the `map_zoom_in` and `map_zoom_out` actions (E/Q, PageUp/PageDown,
    shoulder buttons in the demo).
  - **Pan:** drag, or the `move` axis (arrows, stick).
  - **Legend:** set `style.font` to list the icons.
  - **Player movement:** lock it while the full map is open, as the demo does.
  - **On phones:** touches on the on-screen buttons and stick pass through the open map, so the button that opened
    it closes it again; other taps place markers. In the demo, Back also closes the map.

**Scripted walk.** The demo has a scripted walk. It walks the castle route of §8c, then the shortest way across the
cave:

- Desktop: `-Ddemo.minimap.walk=true`.
- Android: `adb shell am start -n dev.ember2d.demo.minimap/.android.AndroidLauncher --ez walk true`.
- Headless: `CastleWalkTest` and `MapDataTest` run the same walks.

Measured on the API 23 emulator (release build, scripted walk, fresh boot):

| What | Desktop | Emulator |
| --- | --- | --- |
| Castle room cells: data and maps (6 rooms) | 14.5 ms | 11.2 ms |
| Castle room cells: data alone | 0.4 ms | 0.03 ms |
| Cave tile data (128 x 128) | 3.0 ms | 3.0 ms |
| Cave from the level grid (`MinimapGrids`) | 0.5 ms | 0.1 ms |
| Both maps drawn, castle walk | 0.008 ms a frame | 0.10 ms a frame, max 0.32 ms |
| Both maps drawn, cave walk | 0.012 ms a frame | 0.12 ms a frame, max 0.33 ms |

The cave is generated in 23 ms on the emulator and 70 ms on desktop (first run, JIT not warm).

## 8e. Progression and generated worlds
**Progression** means rooms that open in order: a red door needs the red key, a high ledge needs the double jump, a
wide pit needs the dash. Ember2D can prove a world finishable before anyone plays it, hold the player back at locks
while they play, and generate side-on worlds whose locks open in order. The example is the **generated Metroidvania
demo**, `demos/demo-metroidvania-gen`: `gradlew :demos:demo-metroidvania-gen:desktop:run`.

**Gating properties.** Put these on Tiled objects (any object layer):

| Property | On | Meaning |
| --- | --- | --- |
| `requires` | an edge gate (an object within one tile of a room edge), a door (an object with `exit`) | the names the player must hold to pass, comma separated |
| `grants` | a pickup | the names the player gets on touching it |
| `consumes` | a gate or door | `false` keeps the key; keys are used up by default |
| `oneWay` | a door | reported by the check; doors are one way in the check anyway |

Names are `key:<name>` (counted: two red keys open two red doors), `ability:<name>` (kept), or `flag:<name>` (any
flag the game sets). A malformed name such as `key:` is an error naming the map and object.

**The check.** `ProgressionCheck.run` (kit-procgen, package `world`) walks the world as the player would: it enters
rooms, takes every pickup it can reach, opens a lock only when it holds what the lock needs, and prefers free ways over
using a key. The **profiles** say how far the player reaches with each set of abilities. Build them from the hero's
body with `JumpReachability.profiles` (kit-platformer): jump height and distance come from the body's speeds and
gravity, with `double_jump` adding the air jumps and `dash` the air dash.

```java
AbilityProfiles profiles = JumpReachability.profiles(heroBody, 1f, "wall");
ProgressionCheck.Result r = ProgressionCheck.run(world, RoomGrids.fromMaps(rooms), profiles, "hall", 2f, 3f, "vault");
if (!r.finishable()) r.problems().forEach(LOG::warn);
```

- `RoomGrids.fromMaps(room -> TileMap.load(...))` reads hand-made rooms: solid tiles are walls, one-way tiles are
  platforms, objects with gating properties are read from every layer.
- **The result:** `finishable()`, `order()` (the order of discovery: `room r02`, `take key:red in r11`,
  `open key:red: r05 -> r06`), `problems()`, `backtracks()` (rooms entered again), `unreachableRooms()`. `clean()`
  is finishable with no problems.
- **Problems** name the room and the reason: `needs key:red, never granted`, `needs key:red; the only key:red is in
  "vault", not reached` (a key behind its own lock), `needs key:red, every one found was used (2)` (a soft lock: two
  doors, one key), `no way in from the reached rooms`, and pickups never reached.
- Wall jumps are not in the profiles, so the check may call a world unfinishable that an expert finishes; it never
  calls one finishable that the default body cannot finish.
- **In the editor:** the World tab (guide `08-editor.md`, "Worlds") runs this check as you arrange rooms. To give
  it your hero's profiles, register them in your `StepSetup`, next to your steps:
  `steps.profiles("hero", JumpReachability.profiles(new PlatformerBody(), 1f, "wall"))`. kit-procgen registers
  `walk` itself.

**At run time.** Turn gating on in the room runner (§8c) with `rooms.gates(new Gates(flags))`. The state lives in
`WorldFlags`, so it is saved with the game.

- An edge or door whose `requires` the player does not meet holds the player inside the room. The listener's
  `exitBlocked(ExitBlocked)` is called once per lock, with the missing names: show "Locked: red key".
- Walking into a pickup's area (its rectangle, or one tile around a point object) grants its names, destroys the
  entities spawned inside that area, and calls `granted(Granted)`. Taken pickups are not spawned again.
- Opening a lock with a key uses the key up and remembers the lock as open (`open:<lock>` flag).
- Abilities are flags: give the hero the ability in `granted`. The demo sets `airJumps = 1` for `ability:double_jump`
  and `dash = true` for `ability:dash`.

**Generated worlds.** `RoomsWorld.generate(params, seed, profiles)` makes a world of rooms on a grid of screens:

- A **main path** of `length` rooms from the start to the goal, `branches` side rooms and `loops` extra joins
  between rooms of the same part of the world.
- Rooms are 1 x 1 to `maxRoomWidth` x `maxRoomHeight` screens (default 20 x 12 cells each), carved side on: a solid
  border and floor, doorways where rooms join, one-way platform stairs up to upper floors and holes in the ceiling.
- **Locks** (`locks`, in order) sit on joins along the main path; each lock's item goes in a room reached before it,
  side rooms first. The ability named `ledgeAbility` (`double_jump`) raises its doorway `ledge` cells; `gapAbility`
  (`dash`) puts a pit of `gap` cells before it. Other names (keys, flags) are plain gates.
- Every world is checked; a world that is not clean, or opens a lock before its item, is thrown away and the next
  attempt (a seed derived from the first) is tried. After `attempts` it throws `LevelGenerationException`.
- `pickups` maps each lock name to the prefab of its item; the goal is a `goalType` object named `goal`.

The `GeneratedWorld` it returns has the `MapWorld`, the planned rooms, the check's result and a checksum. Give its
maps to the room runner through the `RoomMaps` hook:

```java
GeneratedWorld gen = RoomsWorld.generate(params, seed, profiles);
MapWorld map = gen.world(ppu);                       // rooms "r00".., map IDs "gen.r00"..
TiledMap tiles = assets.get("map.gen_tiles", TiledMap.class);   // any map that carries the tileset
rooms = new RoomRunner(context, world, collision, map, hero, listener)
        .maps(room -> TileMap.of(gen.tiledMap(room.name(), tiles, WALL_GID, PLATFORM_GID), "gen." + room.name(), ppu))
        .manageGroups(false)                          // no asset groups for generated rooms
        .gates(new Gates(flags));
```

- `tiledMap` writes walls on a `walls` layer and platforms on `platforms`. Give the wall tile `solid = true` and the
  platform tile `oneWay = true` in the tileset. Pickups and the goal go on `objects`; the start and the gates on
  `markers`, which is not spawned.
- **Export:** `WorldExport.world(map.rooms())` is the `.world` file (one `<room>.tmx` per room) and
  `WorldExport.tmx(tiledMap)` a room's map, so a generated world opens in Tiled like a hand-made one.

**Saving a run.** `LevelWorld` (kit-procgen, package `state`) holds a run through a world: the source and seed, a
`LevelState` per room generated as its own level, and the game's own data in `progress()`. kit-procgen does not know
kit-common, so write `WorldProgress` and the flags into `progress()` yourself:

```java
LevelWorld run = new LevelWorld("rooms_world", gen.seed());
run.progress().put("world", rooms.progress(), WorldProgress.CODEC);
SaveData f = new SaveData();
flags.save(f);
run.progress().set("flags", f);
save.put("run", run, LevelWorld.CODEC);
```

To continue, read the run, generate the world again from `run.seed()`, load the flags, and `rooms.restore` the
progress. `run.seed(key)` gives a room its own seed; it depends only on the world seed and the key, so adding rooms
does not change the others.

**The demo.** Each seed gives 13 or 14 rooms with the boots (double jump), the red key and the orb (dash), in that
order. Arrows move, Space jumps, X dashes (A and B on phones). **L** lists the check's order of discovery, **F5**
saves the run, **N** generates a new world. The top lines show the seed, the room, rooms visited and the items held. A locked edge shows "Locked: double jump".

**Scripted run.** The demo sweeps seeds 1 to 1,000, then plays the first world by script: it takes each pickup in
the order the check found and ends on the goal.

- Desktop: `-Ddemo.metroidvaniagen.walk=true`.
- Android: `adb shell am start -n dev.ember2d.demo.metroidvaniagen/.android.AndroidLauncher --ez walk true`.
- Headless: `GenSweepTest` (the sweep and stored checksums), `GenRunTest` (the run, locked edges, map collision) and
  `SeparateProcessTest` (a run saved by another JVM).

Measured, 1,000 seeds of the demo world (every attempt and the check included):

| What | Desktop (test run) | API 23 emulator (release) |
| --- | --- | --- |
| A world, generated and checked | 1.2 ms on average | 1.5 ms on average, worst 8.7 ms |
| The first world (14 rooms), generated and checked | - | 1.1 ms |
| Its room maps built | - | 0.5 ms |
| Attempts | up to 11 | up to 11 |
| Finishable, every lock after its item | 1,000 of 1,000 | 1,000 of 1,000 |

The sweep's checksum is the same on desktop and the emulator (`bc635225f4cc0adc`).

## 8f. Large worlds
A big map is easier to make from parts: the overworld graph shapes the land and marks out **regions**, and a
`subgraph` node fills each region with its own graph: a town, a forest, a lake (F-078). The example is
`demos/demo-overworld`, a 256 x 256 world.

```json
{"id": "townZones", "type": "regions", "in": "wet", "tag": "town", "size": [28, 24], "count": 2,
 "on": ["grass", "sand"], "coverage": 0.85, "gap": 16, "margin": 8},
{"id": "towns", "type": "subgraph", "graph": "levelgen/town", "region": "town",
 "params": {"houses": {"$": "houses"}}},
{"id": "roads", "type": "road", "from": "start", "to": ["town#0.square", "town#1.square"], "kind": "road",
 "costs": {"grass": 2, "sand": 2, "road": 1, "forest": 5, "rock": 9, "water": 12, "house": 40}}
```

- `regions` puts `count` (n or [min, max]) rectangles of `size` where at least `coverage` of the cells are of the
  kinds in `on`, `gap` cells apart and `margin` from the edge. Too few fails the attempt.
- `subgraph` runs `graph` once per region with that tag (or once in `rect` [x, y, w, h]). The graph is resized to
  the region, so its `size` is the smallest region it accepts; a smaller one fails the attempt. Its seed comes from
  the node and the region's index, so the same world always has the same towns.
  - `params` passes values or the parent's parameters (`$`).
  - The result replaces the region: kinds by name (the parent must have them all), every tile layer (`"tiles":
    "keep"` leaves the parent's), objects (`"objects"`: `split` default, `a`, `b`, `both`) with IDs
    `towns#0/...`, marks as `town#0.square`, `town#1.square`, and the subgraph's own regions.
  - Subgraphs may hold subgraphs up to 4 deep; a cycle is an error when the graph loads.
- `road` digs the cheapest way from a mark to each mark in `to`. Every step onto a cell costs its kind's `costs`
  (default 1, 0 never), so roads go round forests and cross rivers where they must: bridges. No way fails the
  attempt.

Run it: `gradlew :demos:demo-overworld:desktop:run`. The world is made 8 ms a frame behind a loading bar. Walk with
the arrow keys (or tap where to go) on grass, sand and roads. **Map** shows the world one pixel a cell, with the town
squares and you. **Save** keeps the level's recipe, a snapshot and where you stand (194 KB); **Continue** brings them
back. **New seed** makes another world. The status line shows the generation and build times, F3 > **Level** every
node. `-Ddemo.overworld.script=true` (through `JAVA_TOOL_OPTIONS`) measures frames, saves, continues, times both
sizes and quits.

Tips for big maps:
- Shape the land first, then mark regions and fill them; draw roads last so they lead through what the regions made.
- A save with a snapshot of 256 x 256 stays near 200 KB (format version 1); without one it is a few hundred bytes.
- The job stops between nodes, never inside one: one slow node (noise at 256 x 256 takes about 40 ms on the
  emulator) makes one long frame. Keep a loading screen up while the world is made.
- Do not zoom the camera out over the whole map: drawing every tile is slow on phones. Draw a minimap (8d, or a
  texture of one pixel a cell as the demo does).

## 9. Measured
Generation over consecutive seeds, every attempt counted:

| Pipeline | Desktop (dev run) | API 23 emulator (release) |
| --- | --- | --- |
| Dungeon of rooms (56 x 40) | 0.5 ms | 0.4 ms, worst 1.0 ms |
| Cave, autotiled, placed (64 x 36) | 1.8 ms | 1.4 ms, worst 3.7 ms |
| Room grid (40 x 32) | 0.2 ms | 0.3 ms, worst 0.7 ms |
| Town by wave function collapse (48 x 28) | 82 ms, worst 435 ms | 194 ms, worst 469 ms |

Level graphs (F-072, `demo-level-graphs`): the converted dungeon 0.26 ms on desktop and 0.37 ms on the emulator,
the flooded dungeon 0.52 ms and 1.33 ms, the platformer stage 0.36 ms and 0.67 ms. A linear graph costs the same as
its pipeline on desktop (within 1 %); on the emulator the difference is 0 to 0.04 ms a level, within the spread
between runs.

Restoring a save (F-073, `demo-level-saves`, 56 x 40 dungeon, 11 changes): 0.24 ms on desktop (generating the level
takes 0.26 ms); on the emulator the first restore after starting the app takes 2 to 3 ms, reading the save included.

Building the map takes under 0.4 ms. The town needs about five attempts (contradictions of the context model);
spread over frames it is fine for a loading screen.

Large worlds (F-078, `demo-overworld`, seeds 1 to 5):

| Where | 128 x 128 | 256 x 256 | Map build | Save with snapshot | Continue |
| --- | --- | --- | --- | --- | --- |
| Desktop | 7 ms | 13 ms | 11 ms | 194 KB, 31 ms | 36 ms |
| API 24 emulator | 14 ms | 40 ms | 15 ms | 194 KB, 54 ms | 76 ms |

Drawing the 256 x 256 world close up takes 16.7 ms a frame on the emulator (the renderer culls what is off screen).
200 seeds of the overworld all succeed at the first attempt (desktop, mean 7.3 ms).

## 10. Limits
- No streamed or infinite worlds, and no maps over 256 x 256; orthogonal maps only. Map worlds (8c) reject Tiled's `patterns`. Rooms keep no
  state while you are away; save what matters with `WorldFlags`.
- The dev tools cannot write files: TMX export is text (`toTmx()`, or `LevelExport` with the project's tilesets);
  the level saves demo shows an Export TMX button in desktop dev runs.
- Minimaps (8d) are orthogonal and drawn as shapes; room-cell maps need rooms on the cell grid. The player is a
  dot, not an arrow. Icons of rooms built without maps appear once `addIcons` is called for them.
- Progression (8e): the profiles leave out wall jumps; generated rooms are carved boxes with stairs, not prebuilt
  rooms; a lock is a gate on a doorway, drawn by the game (the demo draws none, the message tells). One-way shortcuts
  are not generated.
- The procgen and level graphs demos are viewers: playability is checked by the reachabilities. The level saves demo
  has a hero to play.
