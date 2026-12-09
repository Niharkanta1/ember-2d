# F-072 — Level graphs: node-based level generation data and its evaluator

- Status: Implemented 2026-12-09 (I-1400, I-1401; expanded and approved by the developer 2026-12-09 with decisions
  1A, 2A, 3A, 4A, 5A and ADR-030 1A–9A)
- Phase: 6 (adopted extras; first slice of the level generation framework, ADR-030)
- Module / package: `kit-procgen`, new package `dev.ember2d.kit.procgen.graph`; small additions in the root package
  (`LevelGenerator`, `GenerationJob`, `GenContext`, `GenParams`) and `build` (`PlacedObject.genId`); new feature demo
  `demos/demo-level-graphs`
- Depends on: F-040 (steps, pipelines, `RandomXS`, `GenerationJob`, `GeneratedLevel`), F-008 (assets, hot reload),
  F-009 (generated maps are ordinary `TileMap`s)
- Used by (planned): F-073 (level files and level state), F-075 (editor Level Graph tab), F-076 to F-078
- Tasks: I-1400 (done 2026-12-09), I-1401 (done 2026-12-09)
- Decision record: ADR-030 (Accepted 2026-12-09, 1A–9A)

## Goal
Let a level be described as a **graph of generation steps** instead of a single list: branches that build parts of
a level separately (a room-stitched dungeon and a cave of lakes), **merges** that combine them, and **exposed
parameters** a game or the editor can set per run. The graph is plain versioned JSON that the game evaluates at run
time with the same code the editor will use for its node canvas (F-075), so a graph previewed in the editor gives
the identical level in the game for the same seed.

Every F-040 step becomes a node type unchanged, existing `*.gen.json` pipelines keep working byte for byte, and a
pipeline converted to a graph gives the **same level for the same seed**. Random numbers are keyed by node ID, so
editing one node never reshuffles the others.

## Scope
1. **Graph files** `levelgen/<id>.graph.json` (manifest type `json`; see Data model): header (size, tile size, kinds,
   tile source, attempts), declared parameters, and nodes with an ID, a type, inputs and the step's own parameters.
2. **Node types:** every name in the `StepRegistry` (all F-040 steps and a game's own steps), plus two built-ins:
   - `merge`: combines input `a` (the base) with input `b` in chosen cells (by `b`'s kinds, by a rectangle, by `a`'s
     tagged regions, limited by `a`'s kinds), see Data model;
   - `output`: the level the graph produces; exactly one.
3. **Evaluation:** only nodes that lead to `output` run, in a topological order (ties broken by file order, so the
   order is part of the data). A node's input is the level state its input node produced; a state used by several
   nodes is copied for all but the last user. Nodes without inputs start from an empty level (every cell the first
   kind, no layers, no objects).
4. **Random numbers per node:** each node gets `new RandomXS(attemptSeed).split(nodeId)`. Converted pipelines name
   their nodes `"<index>:<step>"`, which is the salt pipelines use today, so their levels are identical.
5. **Attempts:** as pipelines: a node that calls `GenContext.fail(reason)` fails the attempt; the next attempt runs
   the whole graph with `GenerationJob.attemptSeed(seed, n)`; after `attempts` a `LevelGenerationException`.
6. **Parameters:** the header declares parameters (`int`, `float`, `bool`, `string`; default, optional min and max).
   Any node parameter may be `{"$": "<name>"}` instead of a value; it is replaced by `GenParams.values` (or `depth`
   and `difficulty`) or the default. No expressions: a reference is replaced by one value.
7. **Bypass:** `"enabled": false` passes the node's first input through unchanged (a source node gives an empty
   level; `merge` gives `a`). Used by the editor to try a graph without a node.
8. **Stable generated IDs:** after each node runs, every object without a `genId` gets `"<nodeId>/<k>"` (k counts
   that node's objects from 0). IDs survive merges and are not part of the level checksum. F-073 uses them to save
   changes to generated objects.
9. **Pipeline conversion:** `PipelineGraphs.convert(pipelineJson)` returns the graph JSON of a pipeline (a chain of
   nodes ending in `output`, positions laid out left to right); the editor uses it for "Open as Graph".
10. **One generator for both:** `LevelGenerator.generate` and `generateAsync` accept a pipeline ID or a graph ID
    (a graph file has `nodes`, a pipeline `steps`); `LevelGenerator.graph(id)` parses and caches graphs and reparses
    them after a hot reload, keeping the previous graph when the new one is invalid (as pipelines do).
11. **Inspection for tools:** a job started with `GraphRun.keepStates()` keeps a copy of every node's result
    (`GenerationJob.nodeState(id)`), its time, and the node that failed the last attempt and why. The editor's
    per-node preview (F-075) and the dev tools' Level panel use this; games do not need it.
12. **Feature demo `demo-level-graphs`** (game-driven; existing demos are not edited): a viewer scene with three
    graphs: the dungeon pipeline converted to a graph (same checksums as the pipeline), a **dungeon with flooded
    caves** (rooms graph and a cave branch merged by kind, painted after the merge, enemies placed), and a
    **platformer stage** of a room chain with a noise-terrain branch merged into the open sky area; New seed, Again,
    parameter sliders from the graph's declared parameters, the Level panel with node times.

## Non-goals
- The editor's node canvas, parameter forms and previews (F-075); level files, Bake to Map and saving level state
  (F-073, F-076); room authoring in the editor (F-074); sub-graphs, regions of other sizes and large worlds (F-077,
  F-078).
- Visual scripting: no events, loops, conditions, variables or game logic in graphs (D-011, ADR-030 decision 9).
- Typed ports (grids, masks or objects as separate values; ADR-030 option 2B).
- Expressions in parameters (`{"$": "rooms"}` is a whole value, never `rooms * 2`).
- Nodes of different sizes: every node works on the graph's size in this slice.
- Changing what any existing step does, or the checksums of existing pipelines.

## User-facing behaviour
- A designer copies `dungeon.gen.json`, opens it as a graph (in F-075; by `PipelineGraphs.convert` until then), adds
  a `cave` branch and a `merge` node that floods the dungeon's floor where the cave is open, and runs the game: seed
  `7F3A-21C9` gives the same rooms as before plus lakes; changing the cave's `fill` changes the lakes but not the
  rooms.
- A game exposes `rooms` and `loops` as graph parameters and passes `params.values.put("rooms", "9")` for deeper
  floors; a value outside the declared min and max is reported once with the graph file and parameter name.
- A wrong graph (a typo in an input, a cycle, two outputs) fails to load with every problem listed, each with the
  file and the node's ID.
- `demo-level-graphs` shows each graph whole, with the seed, attempts and checksum; the Level panel lists the nodes
  in run order with their times.

## API sketch
Package `dev.ember2d.kit.procgen.graph` (`@PublicApi`) unless noted. Existing types keep their API; additions are
marked.

```java
/** A parsed, validated level graph (immutable). */
public final class LevelGraph {
    /** @throws ProcgenDataException listing every problem with file and node ID */
    public static LevelGraph parse(JsonValue json, String id, String file, StepRegistry steps);

    public String id();
    public int width(); public int height(); public int tileSize();
    public CellKinds kinds();
    public String tiles();                    // tile source map asset, as in pipelines
    public int attempts();
    public List<GraphParam> params();         // declared parameters, file order
    public List<GraphNode> nodes();           // every node, file order
    public GraphNode node(String nodeId);     // null when absent
    public List<String> runOrder();           // IDs of the nodes that lead to output, in evaluation order
    public String output();                   // the output node's ID
    public List<String> warnings();           // nodes that do not lead to output (not run)
}

/** One node as written in the file. */
public final class GraphNode {
    public String id(); public String type(); public String label();   // label defaults to the ID
    public List<String> inputs();             // port order: [in] or [a, b]; empty for a source node
    public boolean enabled();
    public JsonValue params();                // the node's own parameters (references unresolved)
    public float editorX(); public float editorY();                    // layout only; games ignore it
}

public final class GraphParam {
    public enum Type { INT, FLOAT, BOOL, STRING }
    public String name(); public Type type(); public String defaultValue();
    public Float min(); public Float max();   // null when not given (numbers only)
}

/** Options for tools; games use the defaults. */
public final class GraphRun {
    public static GraphRun defaults();
    public GraphRun keepStates();             // keep every node's result for inspection
    public GraphRun attempts(int attempts);   // override the graph's attempts (1 = this seed only)
}

/** A read-only copy of a node's result (tools). */
public final class NodeState {
    public IntGrid grid(); public TileLayers layers(); public PlacedObjects objects();
    public long nanos();                      // the node's run time in the attempt that produced the level
    public long checksum();
}

/** Turns pipeline JSON into graph JSON with the same results. */
public final class PipelineGraphs {
    public static JsonValue convert(JsonValue pipeline);
}
```

Additions to existing types:

```java
// LevelGenerator (root package)
public LevelGraph graph(String id);                                   // cached; reparsed after hot reload
public GenerationJob generateAsync(LevelGraph graph, long seed, GenParams params, GraphRun run);
// generate(id, ...) and generateAsync(id, ...) now accept graph IDs as well as pipeline IDs

// GenerationJob (root package)
public NodeState nodeState(String nodeId);   // with GraphRun.keepStates(); null otherwise or when not run
public String failedNode();                  // node that failed the last failed attempt, or null
public String lastReason();                  // its reason, or null

// PlacedObjects.PlacedObject (build)
public String genId;                         // "<nodeId>/<k>"; set by the evaluator; not in the checksum

// GeneratedLevel: unchanged API; for graphs pipeline() returns the graph ID and stepName(i) the node ID
```

Internal (package-private, not API): `GenContext` gets a `LevelState` (grid, layers, objects, shared values) it is
bound to for each node; `graph.internal.GraphEvaluator` runs one attempt node by node for `GenerationJob.work`;
`graph.internal.MergeNode` and `OutputNode` are `Step`s registered by `ProcgenKit.register` under `merge` and
`output` (so `StepRegistry` stays the one place node types come from).

## Data model
**Graph file** `levelgen/<id>.graph.json`:

```json
{
  "version": 1,
  "size": [56, 40], "tileSize": 16,
  "kinds": ["empty", "floor", "wall", "water"],
  "tiles": "map.tiles_dungeon",
  "attempts": 30,
  "params": [
    {"name": "rooms", "type": "int", "default": 7, "min": 3, "max": 12},
    {"name": "lakes", "type": "float", "default": 0.45, "min": 0.3, "max": 0.6}
  ],
  "nodes": [
    {"id": "base", "type": "fill", "kind": "empty", "editor": {"x": 0, "y": 0}},
    {"id": "dungeon", "type": "rooms_graph", "in": "base", "rooms": "rooms/dungeon", "count": {"$": "rooms"},
     "branches": 3, "special": ["treasure"], "corridor": [2, 4], "loops": 0.15,
     "floorTile": 13, "wallTile": 43, "floorLayer": "floor", "wallLayer": "walls", "editor": {"x": 220, "y": 0}},
    {"id": "caves", "type": "cave", "fill": {"$": "lakes"}, "smooth": 4, "floor": "water", "wall": "empty",
     "editor": {"x": 220, "y": 160}},
    {"id": "flood", "type": "merge", "in": {"a": "dungeon", "b": "caves"}, "mode": "kinds", "kinds": ["water"],
     "where": ["floor"], "tiles": "keep", "editor": {"x": 440, "y": 60}},
    {"id": "water", "type": "tiles", "in": "flood", "layer": "floor", "tiles": {"water": 77},
     "editor": {"x": 640, "y": 60}},
    {"id": "enemies", "type": "place", "in": "water", "rules": [
      {"prefab": "enemy/slime", "density": 3, "perDepth": 1, "minFromStart": 8, "minApart": 2, "on": "floor"}],
     "editor": {"x": 840, "y": 60}},
    {"id": "playable", "type": "check", "in": "enemies", "minPath": 15, "rooms": ["treasure"], "objects": true},
    {"id": "out", "type": "output", "in": "playable"}
  ]
}
```

- **Header** fields as in pipelines (`version`, `size`, `tileSize`, `kinds`, `tiles`, `attempts`), plus `params`
  and `nodes`. Unknown header fields are errors (as in pipelines).
- **Node fields reserved by the graph:** `id` (unique; letters, digits, `_`, `-`, `.`, `:`; never `/`), `type`,
  `in` (a node ID, or an object of port names to node IDs for `merge`), `enabled` (default true), `label`,
  `editor` (`x`, `y`; ignored by games). Every other field is the step's parameter, given to the step exactly as a
  pipeline step's object is (without the reserved fields), after `$` references are replaced.
- **`merge`:** inputs `a` and `b` (both required). It picks cells, then in those cells takes from `b`:
  - `mode`: `over` (cells where `b`'s kind is not `skip`, default the first kind), `kinds` (cells where `b`'s kind
    is in `kinds`), `rect` (cells in `rect: [x, y, w, h]`), `region` (cells in `a`'s regions tagged `region`);
  - `where` (optional, any mode): only cells where `a`'s kind is in this list;
  - in picked cells: the kind is `b`'s (or `as`, a kind name); `tiles`: `b` (default; every layer of either input
    takes `b`'s value, 0 where `b` has no such layer) or `keep` (layers stay `a`'s);
  - objects: `a`'s outside picked cells plus `b`'s inside them (`objects`: `split` default, `a`, `b`, `both`);
  - marks: `a`'s, then `b`'s marks that lie in picked cells replace them; regions: `a`'s then `b`'s; shared values:
    `a`'s, plus `b`'s keys that `a` lacks.
- **`output`:** one input; no parameters.
- **Parameter values:** `GenParams.values` holds strings (as today); they are parsed as the declared type; `depth`
  and `difficulty` can be referenced without being declared. References inside lists and nested objects are
  replaced too.
- **Versioning:** `version` 1; a newer version is an error naming the file (no silent reading).
- **Pipelines** (`*.gen.json`) are unchanged. Conversion: each step becomes a node with ID `"<index>:<step>"`,
  `in` the previous node, `editor.x = 220 * index`; an `output` node `"out"` ends the chain.

## Dependencies
- `kit-procgen` only on `ember-core` (rule 6, unchanged); libGDX `JsonValue`, collections; nothing new in the
  dependency register.
- Android: node types come from `StepRegistry` factories (no reflection, nothing looked up by class name); R8 needs no
  new keep rules; no threads (cooperative `GenerationJob.work` as today).

## Lifecycle/resource ownership
- Graph files are `json` assets: loaded, grouped and hot-reloaded like pipelines; `LevelGenerator` caches parsed
  graphs per ID and drops them when the asset generation changes (as `pipeline(id)` does).
- Step instances are created once per node when a graph is parsed (as for pipelines) and kept with the graph;
  steps that cache learned data (`wfc`) keep doing so per node.
- A job owns its level states. States are reused across attempts of the same job (no new arrays per attempt);
  copies made for branches are released when their last user has run. With `keepStates()`, the job holds one
  `NodeState` per node until the job is dropped.
- The finished level is a `GeneratedLevel` exactly as today (`finish(pixelsPerUnit)` on the render thread, then
  `map()`; it disposes its map).

## Error handling
`LevelGraph.parse` throws one `ProcgenDataException` with every problem, each as
`<file>: nodes[<i>] "<id>": <problem>` (header problems without the node part):
- unknown node type (the known types are listed), duplicate or invalid ID, missing `in` for a node type that needs
  one, `in` naming an unknown node, a cycle (its node IDs in order), no `output` or more than one;
- `merge` without `a` or `b`, an unknown `mode`, unknown kind names in `kinds`, `where` or `as`;
- a `$` reference to an undeclared parameter; a parameter declared twice, with an unknown type, or a default that is
  not of its type or outside its min and max;
- each step's own `validate` problems (with references replaced by the defaults);
- nodes that do not lead to `output` are a warning (`LevelGraph.warnings()`, logged once), not an error.

At generation: a `GenParams` value that does not parse as its type, or lies outside min and max, throws
`ProcgenDataException` naming the graph file and parameter before any node runs. Failed attempts behave as in F-040
(`LevelGenerationException` with every seed tried, the last reason and now the failing node).

## Performance considerations
- Evaluation overhead for a linear graph compared with the same pipeline: under 5 % (no copies on a chain).
- A branch copy of a 128 x 128 level with three tile layers and 200 objects: under 1 ms on desktop, under 5 ms on the
  API 23 emulator (release); only states with more than one remaining user are copied.
- No allocation per cell in the evaluator; `merge` is one pass over the cells plus the objects.
- Measured in `demo-level-graphs` (the demo's Time button, 20 seeds per graph, as F-040 did) on desktop and the
  emulator; misses are reported with their cause.

## Worked example
```java
// once per scene (or game)
StepRegistry steps = new StepRegistry();
ProcgenKit.register(steps);                        // F-040 steps plus merge and output
LevelGenerator generator = new LevelGenerator(context.assets(), steps);

// a run
GenParams params = new GenParams();
params.depth = run.depth();
params.values.put("rooms", Integer.toString(6 + run.depth()));
GenerationJob job = generator.generateAsync("levelgen.flooded_dungeon", run.seed(), params);

// loading screen, each frame
if (job.work(6f)) {
    GeneratedLevel level = job.result().finish(PIXELS_PER_UNIT);
    context.scenes().replace(new DungeonScene(level));   // as in F-040: renderer, MapSpawner, collision
}
```

A tool previewing an unsaved graph:
```java
LevelGraph graph = LevelGraph.parse(json, "levelgen.flooded_dungeon", "levelgen/flooded_dungeon.graph.json", steps);
GenerationJob job = generator.generateAsync(graph, seed, params, GraphRun.defaults().keepStates().attempts(1));
job.finishNow();
NodeState caves = job.nodeState("caves");          // the cave branch before the merge
```

## Acceptance criteria
1. Each of the four `demo-procgen` pipelines (copied into `demo-level-graphs`), converted with
   `PipelineGraphs.convert`, gives the same level checksum as the pipeline for seeds 0 to 999, and the stored
   checksums of `demo-procgen` for its five stored seeds.
2. Changing one node's parameters leaves the result of every node that is not downstream of it unchanged (node
   checksums compared for 100 seeds).
3. `merge` gives the documented result for each mode, `where`, `as`, `tiles` and `objects` option on hand-built
   10 x 10 levels (exact kinds, tiles, objects, marks).
4. The two new demo graphs give a level for 1,000 consecutive seeds each in a headless test, with the exit and every
   placed object reachable (walk or jump) and nothing in a wall.
5. The same seed and parameters give the same checksum on desktop and on the API 23 emulator's release build for
   both new graphs (the F-040 method).
6. Every data error in the list above is reported with file and node ID, all at once; an invalid graph saved while
   the game runs keeps the previous graph and logs the problems.
7. Every generated object has a unique `genId`; IDs are the same for the same seed; `genId` does not change the
   checksum.
8. Performance targets above are met or measured and explained.
9. `kit-procgen` still depends only on `ember-core`; the Android release build of the demo runs; no reflection.

## Tests
- Unit (`kit-procgen`): parsing and every error; run order (topological, ties by file order); unconnected-node
  warnings; branch copies (a state used twice is copied once, never shared); `merge` modes on hand-built levels;
  bypass; parameter references (types, defaults, min and max, nested lists); node-keyed random streams (criterion 2);
  `genId` assignment; attempts and `failedNode`; `keepStates`; pipeline conversion round trip on small pipelines.
- Equivalence: converted pipelines equal the pipelines' checksums (criterion 1) in `demo-level-graphs` tests.
- Seed sweeps: 1,000 seeds per new graph (criterion 4), also as `gradlew :demos:demo-level-graphs:core:seedSweep`.
- Determinism: stored checksums of the new graphs in the demo's test resources, compared in the emulator run.
- Allocation: no allocation per cell in `merge` and the evaluator (measured per generation, as F-040).
- Architecture: `kit-procgen` depends only on `ember-core`; `graph.internal` is not used outside the kit.
- Manual (developer; not run by the agent): look at the three demo graphs on desktop and the emulator.

## Risks/open questions
1. **Node IDs are random-number salts.** Renaming a node changes its numbers (and so the level for a seed). The
   editor (F-075) will show the ID separately from the label and warn on rename. Recommendation: accept.
2. **Steps that read shared values written upstream** (`rooms` from `rooms_graph`) get the value of their own branch;
   shared values are copied by reference at branches, so steps must not change values another node wrote (true of
   every F-040 step; documented for game steps).
3. **Sizes:** every node uses the graph's size; regions of other sizes and sub-graphs come with F-077/F-078.
4. **Editor forms** need a parameter description per node type (names, types, ranges, help text); this slice does
   not add it. F-075 will add an optional `StepInfo` to `StepRegistry` (additive).

## Decisions (approved by the developer 2026-12-09: 1A, 2A, 3A, 4A, 5A)
1. **Graph model** (ADR-030 decision 2): **1A** whole-level edges with `merge` (recommended) / 1B typed ports / 1C
   linear only.
2. **Random numbers per node** keyed by node ID, with converted pipelines named `"<index>:<step>"` for identical
   levels: **2A** yes (recommended) / 2B keep index-based salts (inserting a node reshuffles every later node).
3. **Exposed parameters** with `{"$": "name"}` references (no expressions): **3A** in this slice (recommended) /
   3B later with the editor forms (F-075).
4. **Node positions** in the graph file under `editor` (ADR-030 decision 3): **4A** in the file (recommended) /
   4B in the editor's workspace file.
5. **Feature demo:** **5A** a new `demo-level-graphs` with the three graphs above (recommended) / 5B tests only, no
   demo until the editor slice.

## Implementation notes (I-1400, done 2026-12-09)
- **Files:**
  - `kits/kit-procgen/src/main/java/dev/ember2d/kit/procgen/graph/`: `LevelGraph`, `GraphNode`, `GraphParam`,
    `GraphRun`, `NodeState`, `PipelineGraphs`, `package-info`.
  - `graph/internal/`: `MergeNode`, `OutputNode`, `ParamRefs` (references and deep JSON copies), `GraphAccess`.
  - Root package: `LevelState` (grid, layers, objects and shared values of one result) and `GraphEvaluator` (both
    package-private).
  - Changed: `GenContext` (bound to a `LevelState`), `GenerationJob` (graph jobs, `nodeState`, `failedNode`,
    `lastReason`), `LevelGenerator` (`graph(id)`, graph IDs in `generate`/`generateAsync`, the `LevelGraph` overload,
    hot reload of graphs), `GeneratedLevel` (pipeline or graph source; `checksum` shared with node states),
    `Pipeline` (refuses `merge`/`output` steps), `ProcgenKit` (registers `merge` and `output`),
    `build.PlacedObjects` (`genId`, `addCopy`, `assignGenIds`).
- **Evaluation:** a node works in place on its input's state when it is that state's last user and on a pooled copy
  otherwise, so a chain copies nothing. States are reused across attempts. `merge` reads `b` and releases it after its
  last user.
- **Step parameters:** a node's step sees the same object a pipeline step does: `"step": <type>` first, then the
  node's fields in file order, without the reserved ones. Steps that read every field (`marks`) skip `step` already.
- **Tests:** `LevelGraphTest` (16) and `PipelineGraphsTest` (3) in `kit-procgen`; the kit's 35 earlier tests, its
  architecture rules and `demo-procgen`'s stored checksums are unchanged.
- **Deviations:**
  - The evaluator is the package-private `GraphEvaluator` in the root package, not `graph.internal`, because it
    binds `GenContext`'s package-private state. Graph data that is not public API reaches it through the kit-internal
    `graph.internal.GraphAccess` bridge, which `LevelGraph` sets when its class loads (no reflection).
  - Small public additions beyond the sketch: `LevelGraph.file()` and `param(name)`, `GraphParam.problem(value)`
    (for editor forms), `PipelineGraphs.SPACING`, `PlacedObjects.addCopy` and `assignGenIds`.
  - **Pipelines get `genId`s too:** `"<index>:<step>/<k>"`, the same IDs as the converted graph, so F-073 can save
    changes to objects of pipeline levels.
  - **Pipelines refuse `merge` and `output`** with "a level graph node, not a pipeline step".
  - **`merge` options:** `objects`: `a` keeps all of a's objects, `b` takes all of b's, `both` takes all of both
    (a's first). Layers only `b` has are added after a's, with b's layer properties. `merge` rejects unknown fields.
  - **`merge` and `output` are always known,** even with a registry that did not call `ProcgenKit.register`.
  - **Messages:** the file is named once in the `ProcgenDataException` header; each problem reads
    `nodes[<i>] "<id>": ...`. A cycle is listed from the node that comes first in the file. A failed graph still
    raises `LevelGenerationException` ("Pipeline <id> ..."); its reason starts with the failing node's ID, which
    `GenerationJob.failedNode()` also gives.
  - **Performance and allocation figures** (criterion 8: overhead, branch copy times on desktop and the emulator) are
    measured with the demo's Time button in I-1401, as planned. By construction the evaluator and `merge` allocate
    nothing per cell. Branch copies reuse pooled states, but `TileLayers.copyFrom` still allocates its layer arrays,
    as pipelines' `reset` always did.

## Implementation notes (I-1401, done 2026-12-09)
- **Demo:** `demos/demo-level-graphs` (core, desktop, android), started as a copy of `demo-procgen`'s module with
  every name changed (`demo-procgen` itself is not edited). Its assets are `demo-procgen`'s, unchanged (so its four
  pipelines can be compared), plus what `assets-src/demo-level-graphs/make_assets.py` writes: four water tiles
  (`maps/water.png`, `water.tsx`, original), `maps/tiles_flooded.tmx`, two chain segments and `rooms/chain`, and the
  three graphs:
  - `levelgen/dungeon_graph.graph.json`: `PipelineGraphs.convert` of the dungeon pipeline, written by the script
    and checked against the Java conversion by a test;
  - `levelgen/flooded_dungeon.graph.json` (parameters `rooms`, `loops`, `lakes`): `fill` → `rooms_graph`, a `cave`
    branch of water and empty cells, `merge` (`mode: kinds`, `kinds: [water]`, `where: [floor]`, `tiles: keep`),
    `tiles` paints the water after the merge, `place` on dry floor, `check`;
  - `levelgen/platformer.graph.json` (parameters `segments`, `hills`, `roughness`): `rooms_chain` from the left, a
    `noise` hills branch merged into every cell outside the segments (`where: [empty]`), `border`, the exit `marks`
    at the farthest spot a jump reaches, `check`, `autotile`, `place`.
- **Scene** (`GraphScene`): the three graphs, New seed, Again, Time, a slider per declared number parameter (releasing
  it makes the level again; values are kept per graph), the Level panel with node times. Scripted runs:
  `-Ddemo.levelgraphs.level=0..2` and `-Ddemo.levelgraphs.time=true` on desktop, intent extras `graph` and `time`
  on Android (`adb shell am start -n dev.ember2d.demo.levelgraphs/.android.AndroidLauncher --ei graph 1 --ez time
  true`), so the emulator figures below come from `adb` and logcat, without taps.
- **Tests (demo core, 19):** `ConversionTest` (criterion 1: the four pipelines and their conversions give the same
  checksum, attempts and object IDs for seeds 0 to 999 and 7F3A21C9; the stored dungeon graph equals the Java
  conversion), `ChecksumTest` (stored checksums of the three graphs and four pipelines; the pipeline lines equal
  `demo-procgen`'s file, the converted dungeon's equal the dungeon's), `SeedSweepTest` (criterion 4: 1,000 seeds of
  each graph, exit and every object reachable, nothing in wall, rock or water; parameters change the level and the
  same values give the same checksum; water appears), `ArchitectureTest`. `gradlew :demos:demo-level-graphs:core:
  seedSweep -Pseeds=N` prints per-graph and per-node times and the linear-graph overhead. In `kit-procgen`:
  `BranchCopyTimingTest`.
- **Evaluator changes found by the measurements** (no API change): the parts of an evaluation that do not change
  between runs (order, inputs, steps, unresolved parameters) are built once per parsed graph and cached on it through
  the internal bridge; a job uses the context's state as its first pooled state; the merge scratch, the node-state
  map and the parameter values are made only when a graph needs them; `output` hands its input over without timing
  it (two clock reads cost about 8 µs an attempt on the API 23 emulator, a pipeline has no such node).
- **Deviations:**
  - The platformer stage merges the hills into **every cell outside the segments**, not "into the open sky area":
    a sky fill under the hills left them under the chain, invisible. The last segment opens onto the hills and the
    exit is placed after the merge.
  - The flooded dungeon's water is **shallow**: walkable, but nothing is placed on it.
  - The Time button also measures the linear-graph overhead (10 rounds of 50 seeds of three pipelines and their
    conversions); the town is left out of that comparison (one wave function collapse step, 80 ms a level).
  - `ConversionTest` takes about 165 s, nearly all of it the town over 1,000 seeds, twice.

## Measured results (I-1401, 2026-12-09)
Generation (data work, every attempt), mean and worst over consecutive seeds:

| Graph (size) | Desktop, 1,000 seeds | API 23 emulator, release, 20 seeds | Attempts |
| --- | --- | --- | --- |
| Dungeon, converted (56 x 40) | 0.26 ms, worst 43 ms (first, JIT) | 0.37 ms, worst 1.2 ms | 2.7 to 3.5 |
| Flooded dungeon (56 x 40) | 0.52 ms, worst 10 ms | 1.33 ms, worst 3.2 ms | 3.5 to 4.0 |
| Platformer (64 x 36) | 0.36 ms, worst 10 ms | 0.67 ms, worst 1.1 ms | 1.0 |

- **Node times** on the emulator: the cave branch is most of the flooded dungeon (0.62 ms); `merge` 0.08 ms
  (56 x 40) and 0.21 ms (64 x 36); building the map 0.14 to 0.21 ms.
- **Determinism (criterion 5):** the emulator's release build showed the same checksums as desktop for seed 7F3A21C9:
  converted dungeon 533c40f44b79233d (also `demo-procgen`'s dungeon), flooded dungeon 095b3596a7b221ec, platformer
  699df0faa8cc78ac.
- **Overhead of a linear graph (criterion 8, target under 5 %):** desktop, 10 alternating rounds of 500 seeds:
  dungeon +0.0 %, cave −0.5 %, rooms −0.4 %. The first measurement showed +6 to +9 % for the dungeon; it was the order of the runs (the second
  paid for the first's garbage), not the evaluator. Emulator, 10 rounds of 50 seeds, two runs after the changes above:
  dungeon +3.2 % and +9.7 %, cave +0.1 % and +4.3 %, rooms +8.7 % and +6.2 %: 0.00 to 0.04 ms a level, as large as
  the spread between runs of the same build. **Met on desktop; on the emulator within noise but not shown under 5 %.**
- **Branch copy (128 x 128, three layers, 200 objects; target 1 ms desktop, 5 ms emulator):** desktop
  0.04 to 0.06 ms mean, 0.02 ms best (`BranchCopyTimingTest`, two runs): met. Not measured on the emulator: none of
  the demo graphs uses a state twice, so they copy nothing; a copy is one `System.arraycopy` for the grid and one per
  layer plus the objects, 15 to 25 times under the desktop target.
- **Allocation:** nothing per cell in the evaluator or `merge` (by construction, see I-1400).

## Tasks (approved 2026-12-09)
- **I-1400** `kit-procgen` graph package: format and parsing, evaluator with branch copies, `merge` and `output`,
  parameters, bypass, node-keyed random streams, `genId`, `GraphRun`/`NodeState`, `PipelineGraphs.convert`,
  `LevelGenerator` and `GenerationJob` additions; unit tests.
- **I-1401** Feature demo `demo-level-graphs` (three graphs, parameter sliders, Level panel), equivalence tests,
  1,000-seed sweeps, stored checksums, desktop and emulator timings and checksums; guide chapter `06-procgen.md`
  section "Level graphs" and the wiki page Procedural-Levels.
