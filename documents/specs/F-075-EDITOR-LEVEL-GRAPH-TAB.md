# F-075 — Editor: Level Graph tab and live preview

- Status: Implemented 2026-12-12 (I-1430 Level Graph tab, I-1431 preview, node results, Play this seed; spec
  written 2026-12-09 under the developer's standing approval for Phase I: "go with best recommended options";
  decisions 1A–6A below); spec, guide 08 "Level graphs" and guide 06-procgen section 7 await review
- Phase: 7 / editor Phase I (ADR-030 decisions 2A, 3A, 8A)
- Module / package: `tools/editor` package `levelgen`; `kit-procgen` gains `StepInfo` (parameter descriptions per
  step, for forms) registered with each step
- Depends on: F-072 (graphs, `GraphRun`, `NodeState`, `PipelineGraphs`), F-073 (export for Play), F-058 (the
  state-machine canvas code to follow: pan, zoom, theme), F-068 (theme colours), F-056 (the runtime map renderer in
  the editor), F-047/F-071 (Play)
- Used by (planned): F-076 (Bake from the preview)
- Tasks: I-1430, I-1431
- Decision record: ADR-030 (2A, 3A, 8A)

## Goal
Edit level graphs as node graphs: add nodes from the game's steps, connect them, set their parameters in forms,
declare graph parameters, and see the generated level for a seed as you edit, with each node's own result, times and
the reason an attempt failed. Play the game with the previewed seed.

## Scope
1. **`StepInfo` in `kit-procgen`:** each built-in step registers a description: parameters (name, type: int, float,
   bool, string, kind, kind list, room set ID, graph ID, table ID, list, object), default, min, max, help line;
   categories (Shape, Rooms, Paint, Place, Check, Flow). `StepRegistry.info(name)`; steps without info get raw JSON
   fields in the form. Games register info for their own steps the same way (optional).
2. **Level Graph tab (I-1430):** opens `*.graph.json`:
   - Canvas drawn by the editor (ADR-030 8A): nodes as boxes with title, category colour, input and output pins
     (`merge` has a and b), bypass shown dimmed; pan (middle drag, space drag), zoom (wheel, 25 to 200 %), box select,
     drag to move (positions written under `editor`), drag from a pin to connect, Delete, Duplicate, copy and paste,
     frame all (F); minimap of the canvas.
   - Palette of node types from the game's `StepRegistry` (by category, search), `merge`, `output`.
   - Node form: `StepInfo` widgets with the declared graph parameters offered as `$` references (a link button per
     field), raw JSON fallback for unknown fields (kept).
   - Graph header: size, tile size, kinds (list editor), tile source map, attempts, declared parameters (name, type,
     default, min, max).
   - Problems from `LevelGraph.parse` (every error with node index and ID) live; undo and redo; atomic save keeping
     unknown fields and key order; New Level Graph from templates (dungeon, cave, platformer rooms, overworld) and
     Open as Graph for `*.gen.json` (`PipelineGraphs.convert`, saved as a new graph file).
3. **Preview (I-1431):** a dockable preview panel:
   - Generates with the game's own generator in the editor process (the game's `StepRegistry` from its setup class,
     as the Play integration finds it) for a typed seed; New seed, Again; parameter sliders for declared parameters;
     regenerates after each edit (debounced 300 ms, cooperative job, cancelled by the next edit).
   - The level drawn with the runtime map renderer (tiles, objects as sprites, marks), checksum, attempts, total and
     per-node time; on failure the failing node highlighted with the reason.
   - Click a node: its own result (`NodeState`) drawn (grid kinds as colours, its layers, objects).
   - Play this seed: starts the game (F-071 targets) with dev properties `ember.levelgen.graph`, `.seed`,
     `.params` read by `LevelGenerator` helpers in dev builds so the game opens that level (documented convention;
     demos honour it).
4. Built-in demos: editable, never saved.

## Non-goals
- Visual scripting (D-011): no events, loops or game logic nodes.
- Editing step code; custom node drawing per step.
- Collaborative editing.

## User-facing behaviour
- Open `levelgen/flooded_dungeon.graph.json`: the nodes appear as they were laid out; change the cave node's `fill`
  from 0.56 to 0.6 with the slider: the preview redraws within half a second with more water; click the cave node:
  its own cave is shown.
- Disconnect the output: Problems shows "no output reached"; the preview keeps the last good level greyed.

## API sketch
```java
// kit-procgen
public record StepInfo(String category, String help, List<ParamInfo> params) { }
public record ParamInfo(String name, Type type, String defaultValue, Float min, Float max, String help) { }
StepRegistry.step(String name, Supplier<Step> factory, StepInfo info);   // existing step(name, factory) kept
StepRegistry.info(String name);                                           // null without
// tools/editor, dev.ember2d.editor.levelgen
final class GraphDocument { static GraphDocument load(Path p); void apply(GraphEdit e); void save(); }
final class GraphCanvas { void draw(GraphDocument d, GraphSelection s, Theme t); }
final class NodeForm { void draw(GraphDocument d, String nodeId, StepInfo info); }
final class GraphPreview { void request(GraphDocument d, long seed, GenParams p); void draw(); }
final class LevelGraphPanel { /* tab: canvas, palette, form, header, preview, problems */ }
```

## Data model
`*.graph.json` as F-072; editor-only data under each node's `editor` (`x`, `y`, `collapsed`) and the graph's
`editor` (`zoom`, `scroll`), ignored by games.

## Dependencies
`tools/editor` → `kit-procgen`, `ember-core`, the game's classes loaded as for Play (existing mechanism). No new
libraries (canvas drawn with the registered imgui binding's draw lists).

## Lifecycle/resource ownership
The preview owns its generated level and map (disposed on the next result); the game's classes are loaded in the
editor's play class loader (as F-047), released when the project closes.

## Error handling
- Parse errors: Problems, no exception dialogs; the file saves anyway (the editor never refuses to save invalid work
  in progress; the game's load reports it).
- A step throwing during preview: the node marked with the message and stack in the log; the editor keeps running.
- Missing game classes (project not built): the preview says "Build the game to preview" with a Build button.

## Performance considerations
Canvas: 200 nodes at 60 fps. Preview: generation inside the job budget per frame (4 ms), so the editor stays
responsive; node states kept only for the clicked node's run (`keepStates` on demand).

## Worked example
See User-facing behaviour.

## Acceptance criteria
1. Every built-in step has `StepInfo`; forms write values `LevelGraph.parse` accepts; unknown fields kept.
2. Edits (add, connect, move, form values, bypass, delete) undoable; saved files parse; key order and unknown fields
   kept (golden files).
3. The preview's checksum for a seed equals the game's for the same graph, seed and parameters (all three graphs of
   `demo-level-graphs`).
4. Open as Graph of the four `demo-procgen` pipelines gives graphs with the pipelines' checksums.
5. Play this seed opens the same level in the game (checksum logged by the demo).
6. Demos editable, never saved.

## Tests
- `kit-procgen`: `StepInfoTest` (every built-in step described; defaults valid).
- Editor: `GraphDocumentTest` (edits, undo, save), `GraphCanvasMathTest` (pan, zoom, hit tests), `NodeFormTest`,
  `GraphPreviewTest` (checksums against `demo-level-graphs`' stored values), `OpenAsGraphTest`.
- Play: a scripted Play-this-seed run reading the demo's log (desktop).
- Manual (developer; not run): canvas feel, form layout.

## Risks/open questions
- Running the game's steps in the editor process: steps must not need a window (rule: kit steps are headless).
- `StepInfo` maintenance: a test fails when a step reads a field its info does not describe (checked by reading the
  step's parameter keys in a run with a recording `JsonValue`).

## Decisions (standing approval 2026-12-09: the recommended option of each)
1. **Canvas:** **1A** drawn by the editor like the state-machine graph (ADR-030 8A) / 1B imnodes.
2. **Forms:** **2A** `StepInfo` in `kit-procgen` registered with steps / 2B editor-side descriptions.
3. **Preview engine:** **3A** the game's own generator in the editor process / 3B a running game instance.
4. **Preview timing:** **4A** debounced live regeneration / 4B a Generate button.
5. **Node results:** **5A** on click, through `keepStates` / 5B always for every node.
6. **Play this seed:** **6A** dev properties read by the game / 6B write a temporary save.

## Tasks
- **I-1430** `StepInfo` for every built-in step; Level Graph tab (canvas, palette, forms, header, problems, undo,
  save, templates, Open as Graph); tests; guide `08-editor.md` section "Level graphs".
- **I-1431** Preview panel, node results, sliders, Play this seed; tests; guide section continued.

## Implementation notes (I-1430 2026-12-12)
- `kit-procgen`: `ParamInfo` (name, type, default, min, max, help; types as Scope 1) and `StepInfo` (category, help,
  params, `freeFields` for `marks`, whose other fields are mark names); `StepRegistry.step(name, factory, info)`,
  `describe(name, info)` and `info(name)` (replacing a step drops its info); `BuiltInStepInfo` describes all 22
  built-in types and `ProcgenKit.register` attaches them. `LevelGraph` accepts a top-level `editor` field (the
  editor's zoom and scroll), which games ignore.
- `tools/editor` package `levelgen`: `GraphDocument` (lossless `JsonTree` + `JsonLayout`; nodes, header, declared
  parameters; edits: add, remove (disconnecting readers), move, connect (loops and unknown ports refused),
  disconnect, bypass, label, rename (links follow), parameters, copy, paste, duplicate, header and parameter fields;
  undo and redo; atomic save with the view; problems from `LevelGraph.parse` with the node each names; templates and
  `fromPipeline` / `graphFileFor` for Open as Graph); `GraphCanvasMath` (view, boxes, pins, hit tests, box select,
  frame all, link curves); `GraphCanvas` (drawing and input, minimap, keys); `NodeForm` (widgets per `ParamInfo`,
  `$` links, raw JSON for undescribed fields); `GraphTemplates`; `LevelGraphPanel` (palette, canvas, Node, Graph and
  Problems tabs). `EditorApplication`: File › Open Level Graph, New Level Graph (templates), Open Pipeline as Graph,
  Save and Close Level Graph; Ctrl+S/Z/Y, dirty, exit, save-all, Problems, dock and rename hooks. The Assets panel
  opens `*.graph.json` in a Level Graph tab and `*.rooms.json` in a Room Set tab.
- Tests: `StepInfoTest` (5: every built-in step described; defaults valid; every field a step's source reads is
  described; every field the demos' 14 pipelines and graphs use is described; registry keeps and drops info),
  `GraphDocumentTest` (11: the three demo graphs byte for byte; edits, undo, saved files parse; key order and unknown
  fields kept; header; view; game steps; templates parse), `GraphCanvasMathTest` (6), `NodeFormTest` (4: values per
  type; every default writable; every demo field written back through the form gives the same text, which parses),
  `OpenAsGraphTest` (1: the four demo-procgen pipelines, three seeds each, give graphs with the pipelines'
  checksums through `GdxAssets` + `LevelGenerator`), `LevelGraphPanelTest` (3: the tab draws in headless ImGui; demos
  are editable and never saved; a game graph saves with its view; a new graph is dirty until saved).
- Deviations:
  - The palette and the checks use the built-in steps; a game's own step that the file uses is listed under "Game
    steps", accepted without checking its fields (shown as JSON), and checked by the game's load. The game's own
    `StepRegistry` (from its setup class) comes with the preview (I-1431), which loads the game's classes.
  - The read-keys check of Risks is a scan of each built-in step's source for the parameter reads
    (`p.getX("..")`, `c.kind("..")`), plus a check of every field the demos' files use, instead of a recording
    `JsonValue` (steps read through `GenContext.params()`, which a test cannot swap).
  - Open as Graph writes the graph file beside the pipeline at once (`<name>.graph.json`, then 2, 3, ...) and updates
    the manifest, as New Room Set does; New Level Graph writes `levelgen/<template>.graph.json` the same way.
  - The view (zoom, scroll) is written only when the graph is saved; it is not an undo step and does not make a graph
    dirty. Nodes have no `collapsed` state yet.
- Not verified: the canvas's feel and the form's layout (manual; developer).

## Implementation notes (I-1431 2026-12-12)
- `kit-procgen`:
  - `StepSetup` (one method, `register(StepRegistry)`): a game's own steps and reachabilities, found by the editor
    with `ServiceLoader` (`META-INF/services/dev.ember2d.kit.procgen.StepSetup`); games call it themselves too.
  - `DevLevel`: the level Play this seed asks for (`ember.levelgen.graph`, `.seed` decimal or `0x` hex, `.params`
    `name=value;...`), `requested()`, `parse`, `format`, `params(base)`. `LevelGenerator.generateAsync(id, ...)`
    applies it once, to the first generation of that ID.
  - `GenerationJob.currentNode()`: the node that threw, for the editor.
- `tools/editor` package `levelgen`:
  - `GameSteps`: the game's `StepSetup` classes, loaded in their own `URLClassLoader` (parent: the editor's) from a
    classpath list. A Gradle init script adds `emberLevelgenClasspath` to the game's core project, which compiles
    the game and writes the list. `registry()` gives a new registry each time; `close()` releases the loader.
  - `EditorAssets`: the game's JSON, text and map files by manifest ID, reloaded when a file changes.
  - `GraphPreview`: `request(doc, seed, values, now)` (debounced 300 ms), `update(now)` (4 ms per frame), `again`,
    `finishNow`; `GraphRun.keepStates()` for node results; the last good level is kept and greyed; the failing node
    and reason. It draws with ImGui draw lists.
  - `PlaySeed`: the init script for the desktop `run` task.
  - `GraphDocument.registry(GameSteps)` and `unknownTypes(GameSteps)`.
  - `LevelGraphPanel`: the preview under the canvas (seed, New seed, Again, Live, Generate, Tiles, Play this seed,
    the game-steps line with Build, the level or the selected node's result, sliders, node times).
- `EditorApplication`:
  - The Level Graph host: the game's steps from the last build's list (in the temp folder `ember2d-levelgen/<game>`),
    Build (`GradleTaskRunner.levelgenClasspath`), then loading after the task succeeds.
  - Play this seed through the Play flow with the `PlaySeed` script. Loaders are closed on exit.
- New feature demo `demos/demo-graph-preview` (`DemoSteps`: `jump` and a `lanterns` step, as a `StepSetup`;
  `lantern_dungeon` and the platformer graph):
  - It opens the requested level in dev runs; `-Ddemo.graphpreview.exit=true` quits after the first level, for
    scripted runs.
  - Its `previewClasspath` task feeds the editor tests.
- Fixed in passing: the canvas outlined no game step in yellow (placeholder steps counted as known). It now outlines
  steps without a description.
- Tests:
  - `kit-procgen` `DevLevelTest` (2).
  - Editor:
    - `GraphPreviewTest` (4): demo-level-graphs' dungeon_graph and flooded_dungeon give the stored checksums, five
      seeds each. With demo-graph-preview's steps loaded from its classpath, the platformer gives demo-level-graphs'
      stored checksums, and the lantern dungeon matches the game's generator over `GdxAssets`, with and without
      values. Missing steps are named; debounce, cancel, no rerun without change; node results kept; the last good
      level kept greyed; the failing node named.
    - `GameStepsTest` (3).
  - `demo-graph-preview` `DemoStepsTest` (2).
  - `StepInfoTest` skips game steps.
  - Scripted Play-this-seed run: the demo opened `levelgen/lantern_dungeon` at seed 12345 with
    `lanterns=3;lakes=0.600` and logged checksum `abf98cb862b20159`, the same as the preview.
- Deviations:
  - The preview is a section of the Level Graph tab, under the canvas, not a separate dockable window.
  - The preview draws the level with ImGui draw lists, not the runtime map renderer: cell kinds as colours, the
    layers' tiles from the graph's tile map, objects as dots and marks as rings. Prefab sprites are not drawn.
  - The game's classes come from Build (a Gradle task that writes the classpath), not from a play class loader,
    since Play runs the game in its own process. The list is kept in the temp folder, so the next session loads it
    without building again.
  - Acceptance 3 for demo-level-graphs' platformer: that demo registers its `jump` check in code, not as a
    `StepSetup`, and the demo policy forbids editing existing demos. So the check uses demo-graph-preview, whose
    platformer graph and assets are byte copies and whose `jump` is the same.
  - Play this seed needs the game selected and the graph saved; an edited demo graph plays as saved. The game must
    open levels with `generateAsync(id, ...)` or `DevLevel`; demo-level-graphs does not read `DevLevel`, so it
    opens its first graph unless it is the requested one.
- Not verified (manual; developer): the preview's layout and feel, slider responsiveness on large graphs, Build from
  the editor on a project game.
