# Test Plan

## Test layers
1. **Unit tests:** pure logic — timing, ECS, collision, input state, serialization, migrations, kit mechanics.
2. **Architecture tests:** ArchUnit rules from `ARCHITECTURE.md` (package dependencies, no hidden types in public API, no genre words in the engine).
3. **Integration tests:** libGDX headless backend for asset loading and Tiled parsing; adapter tests for Box2D, ImGui and blade-ink.
4. **Demo checks:** each demo has a scripted smoke run (launch, load first scene, run N frames, exit cleanly) on desktop and on an Android emulator (minimum API level), plus the manual checklist below.
5. **Performance checks:** baseline scenes with recorded metrics per phase on the reference desktop and a mid-range Android phone; no unsupported claims.

## Baseline quality gate (every task)
- Gradle build succeeds, including the Android debug build (from Phase 1).
- Unit and architecture tests pass.
- No dependency cycles; no unregistered third-party dependency.
- Public API does not expose Box2D, Spine, backend or file-path types.
- No Android-unsafe Java APIs in `ember-core` or kits (architecture test).
- Resource disposal tests where applicable.
- Demo smoke run passes.
- No unrelated diffs.

## Automate first; manual checks are the developer's
- Verify behaviour with code: unit tests, headless integration tests (libGDX headless backend, real sockets,
  real files), separate-process tests (a test game started in its own JVM, as `GameLinkEndToEndTest` does)
  and scripted smoke runs or game screenshots (`ember.screenshotDir` / `ember.screenshotAt`).
- Before writing "Manual:" for a check, turn as much of it as possible into an automated test. Only what needs
  a human eye stays manual: the look and feel of a window or panel, real touch or gamepad hardware, audio.
- The AI assistant does not drive the developer's desktop (screenshots, clicks) to run manual checks unless the
  developer asks for it in that session. It lists the remaining manual checks as a short checklist in the
  completion report, marked as not run.

## Acceptance checklist by subsystem

### Core and time (F-001, F-002)
- App lifecycle order defined and tested; app suspend is distinct from game pause.
- Repeated disposal is safe; invalid transitions are rejected.
- Fixed-step tick counts correct for given frame deltas; catch-up bounded; large deltas clamped.
- Interpolation alpha in [0, 1) and correct for given accumulator values.
- Time scale and pause affect the documented phases only.
- Timers and tweens fire at the right tick, respect pause, and can be cancelled.

### Events (F-019)
- Immediate events delivered synchronously; queued events delivered at the defined flush point.
- Subscriptions removed on scene exit.
- Events published during delivery are handled per the documented rule.

### ECS (F-003)
- Entity and component lifecycle; generation counters invalidate stale refs.
- Structural changes during iteration are queued and applied between systems.
- System order follows phases and registration order.
- Family queries return correct entities.
- No entity leaks between scene worlds.
- Benchmark sample exists before optimisation work.

### Rendering and camera (F-004)
- Layer and sort order (`z`, `ySort`) verified with a reference scene.
- Pixel-perfect: integer scale and letterbox correct for sample window sizes; camera snapped.
- Resize behaviour; resources disposed.
- Camera follow, dead-zone, bounds and shake behave as specified.

### Input (F-005)
- Pressed, just-pressed, just-released and held semantics across frames and fixed ticks.
- Binding validation; context precedence (UI over gameplay).
- Touch actions (tap, long press, swipe, drag) map to actions; multi-touch pointers tracked independently.
- Gamepad connect/disconnect (Phase 6 only).

### Android platform (F-022)
- Suspend/resume keeps game pause state; accumulator reset; audio paused and resumed.
- Graphics context loss: frame buffer and non-managed GL objects recreated; scene renders correctly after resume.
- Back button triggers the `back` action.
- Safe-area insets respected on a notched emulator profile; letterbox and fill modes correct on 4:3 to 21:9.
- On-screen joystick and buttons drive actions; layout saved in settings; hidden when a keyboard or gamepad is used.
- R8-minified release build loads prefabs, saves and Ink stories correctly.
- No `ember-devtools` classes in Android builds.

### Collision (F-006)
- `moveAndCollide` stops exactly at contact; `moveAndSlide` slides along walls.
- No snagging on tile seams.
- One-way solids: pass from below, land from above, drop-through when requested.
- Moving solids carry riders and push actors.
- Trigger enter/stay/exit events.
- Layer/mask filtering; overlap, point and ray queries.
- Unit conversion uses the project `pixelsPerUnit`.

### Animation (F-007)
- Loop, one-shot, ping-pong; frame timing; events on the right frame.
- Aseprite JSON import maps tags to animations.
- State machine: priorities, `*` transitions, triggers reset after use, `minTime`, `exitTime`, `exitOnFinish`.
- Invalid state machine definitions fail with file and transition index; hot reload applies.

### Assets (F-008)
- Load by ID; unknown ID fails with a clear message.
- Missing optional asset uses fallback and logs a warning.
- Group load/unload per scene; reference counts released.
- Hot reload replaces a changed asset without restarting (dev builds).

### Tilemap (F-009)
- Tiled TMX and JSON samples load; layer order correct.
- Tile-to-world coordinate mapping.
- Collision tiles become solids; one-way property honoured.
- Object class resolves to a prefab; `Component.field` overrides applied; wrong type reported.
- Object templates resolved; object-reference properties become valid `EntityRef`s; polylines become paths.
- Empty and malformed map handling.
- Generated Tiled custom types load in Tiled.

### Scenes and prefabs (F-010)
- Scene enter/exit, stack push/pop, transitions.
- Per-scene assets loaded before enter and released after exit.
- Prefab defaults plus Tiled property overrides; unknown property reported.
- Version migration of an older prefab file.

### Audio, UI (F-011, F-012)
- Volume settings applied per category; music crossfade.
- UI receives input before gameplay; HUD and menus render on the UI layer.

### Save and settings (F-013)
- Save round trip; corrupt file handling; version validation and migration.
- Atomic write: an interrupted save leaves the previous save intact.
- Settings persist separately from save slots.
- World flags and global data (unlocks, read-text tracking) round trip.
- Android suspend auto-save hook writes a valid save.

### Dev tools (F-018)
- Dev tools absent from release builds (dependency check).
- Inspector edits a component field live.

### Standalone editor (F-041)
- The standalone editor is desktop-only and absent from Android and game release classpaths.
- Opening an invalid project, corrupt workspace state or missing toolchain reports a specific
  problem without silently overwriting project/workspace data.
- Gradle process arguments, output, exit code, cancellation and cleanup are verified.
- The editor can launch a dev game; the game's existing F1 devtools remain available and their
  behavior and release exclusions are unchanged.
- I-1330's offline ECS World displays authored flat entities/components and saves/reopens validated
  documents without loading game classes; it does not imply parent-child semantics.
- I-1331's close/discard and scene-delete confirmations preserve files when canceled; generated
  project deletion excludes built-in `demo-*` games, updates only the marked `settings.gradle`
  block and uses the Recycle Bin, with safe rollback when the move fails.
- I-1332 (F-044): `ExitGuardTest` covers clean exit, dirty-exit confirmation, cancel, discard,
  save success/failure and repeated close requests; `EntityFilterTest` covers name/ID/tag and
  `tag:` filtering; `ProblemSummaryTest` covers problem counting. Manual smoke: default layout and
  View › Reset Layout, World filter, `Ctrl+S` and `Delete`, every exit path (File › Exit, window
  close button, `Alt+F4`) with clean and dirty scenes, and Save and Exit with a read-only scene file.
- I-1340 (F-045): `SceneSpawnerTest` (inline and prefab entities, overrides and added components,
  position forms, names, tags, file order, `EntitySpawned`, all problems reported together with
  nothing spawned, asset JSON unmodified); asset-tools rule `scenes/**.scene.json` → `scene`;
  editor store round-trip in the runtime format, old `schemaVersion` files rejected, read-only
  `demo-*` games, `assetManifest` arguments; `demo-scene-data`'s `SceneDataSmokeTest` loads the real
  scene file. Manual: the demo on desktop and the Android emulator (minified release); in the editor,
  a built-in demo is read-only, and a generated game's first save writes
  `core/assets/scenes/main.scene.json` and adds `scene.main` to its manifest.
- I-1341 (F-046): `SceneSpawnerTest` settings cases (every form and default, settings and entity
  problems reported together, `settings()` spawns nothing); `SceneLoaderTest` headless with the real
  test map (map + map objects + entities, camera position/zoom, bounds `"map"` and custom applied
  only to `CameraFollow`s without bounds, music id/fade/loop, no settings, unloaded map group, invalid
  file applies nothing); `SceneSettingsEditorTest` (store round-trip in the runtime shape, defaults
  and empty block omitted, invalid settings, manifest reader, TMX/TMJ layer reader with group
  parallax); `demo-scene-settings`'s `SceneSettingsSmokeTest`. Manual: the demo on desktop (camera
  follows and stops at the map edge, parallax, music, Esc) and the Android emulator (minified
  release, joystick, Back); the editor shows the demo's Scene Settings read-only.
- I-1342 (F-047): `HotReloadTest` (a changed scene file restarts a scene that does not handle it);
  `NewGameTest` (the blank `MainScene` loads `scene.main` with `SceneLoader`); `PlayFlowTest` (save
  before play only when dirty and writable, wait for the first-save manifest task, failed save or
  manifest task does not start the game, Stop ends only the play task, exit code shown, start
  failure reported). Manual: on a generated game, F5 saves and runs; saving while running restarts
  the scene; Shift+F5 and closing the game window stop it; File › Exit while playing leaves no
  process; Play on a built-in demo does not save.
- I-1343 (F-048): `SceneHistoryTest` (undo/redo with labels and selection, merged typing until the
  step closes, new edits clear redo, unchanged documents record nothing, 100-step limit, saved
  marker through undo/redo); `EcsSceneDocumentStoreTest` round trip (every supported key and every
  component value survives load/save; a file with an unknown key is rejected and left byte-for-byte
  unchanged). Manual: undo/redo of entity, Name and Position edits; Ctrl+Z inside a text field
  stays with the field; undo to the saved state shows Saved and exit does not ask; Edit menu
  disabled on a built-in demo.
- I-1344 (F-049): `ComponentSchemaTest` (every kind and its default in data form, enum order,
  unsupported fields, engine components, prefabs sorted, `main` with and without a manifest);
  `ComponentSchemaDocumentTest` (read, wrong version, malformed file, stale when code or prefabs are
  newer); `TypedFieldsTest` (set/default/unknown rows, prefab values as defaults, set and reset keep
  other fields, checks match `FieldSetter`, widget value forms, scene problems name entity, component
  and field); `GradleTaskRunnerTest` schema task path. Manual: on a generated game the schema builds
  on open, typed edits undo per field, unknown fields are listed and removable, saved values show in
  the running game; a built-in demo shows prefab values greyed and refuses edits.
- I-1345 (F-050): `FolderAssetsTest` (open a folder, groups and types by ID, load and dispose, missing
  folder or manifest); `SceneViewCameraTest` (screen/world round trip, pan, zoom around the cursor,
  frame, snap, libGDX camera); `ScenePickerTest` (top-most wins, markers by screen size, empty space);
  `PreviewSceneBuilderTest` (inline and prefab entities with overrides, markers, unlisted assets
  reported); `ParallaxMatchTest` (a wider view draws parallax tile layers where the game does);
  `PreviewResolutionTest` (literal values from sources, defaults, remembered per game). Manual: a map
  demo matches the running game; click selects; drag moves, undoes in one step and the game shows the
  saved position; an atlas region and a missing texture; switching games, resizing the panel.
- I-1346 (F-051): `LinkProtocolTest` in ember-devtools and in the editor (the same sample lines encode and
  decode; unknown types, bad ids, non-objects and over-long lines rejected); `LinkServerTest` (headless world:
  hello with the token, commands wait for the frame, pause/step/time scale reach `Time`, entities and inspect
  answers, gone entities, 10 Hz subscriptions, malformed lines dropped, a closed editor ends the link);
  `GameLinkTest` (loopback port and random token, wrong token or protocol refused, requests and
  messages, a lost game); `LiveSessionTest` (state, list and values from messages, name matching, Apply for
  Transform and for schema components writes only differing values); `GameLinkEndToEndTest` (the dev
  tools' headless `LinkTestGame` in its own JVM with `EMBER_EDITOR_LINK` set: hello, entity list, 10 Hz
  values, pause holds the player still, step moves it by exactly one fixed step, time scale ×2 and resume,
  Apply to a scene document, a killed game loses the link; without the variable the game runs unlinked).
  Manual (look and feel only): on a generated game F5 links; the toolbar, Live tab, Inspector banner and
  status bar read correctly; Apply is one undo step; closing the editor leaves no game process.
- The System Pipeline view for registered system phases/order/families is deferred to I-1335 and
  requires its own explicit metadata contract.
- Manual desktop smoke test: open/create project, launch game, exercise F1 tools, stop task and
  close the editor cleanly; also edit, save and reopen an ECS World.

### Kits (F-015, F-016, F-017, F-021, F-023, F-024)
- Platformer: grounded detection, jump, variable height, buffer, coyote, optional mechanics toggled by flags; animation parameters written to the state machine.
- Shooter: fire modes, fire rate, reload/ammo, hits through `kit-bullets`; twin-stick touch aiming.
- Bullets: each emitter type produces expected positions at fixed step; hitbox and graze edges; bullet clear; nested emitters; 3,000 bullets at 60 fps on a mid-range Android phone with no per-bullet allocation.
- RPG: interaction range and selection, inventory add/remove/stack, dialogue flow and state save.
- Visual novel: every staging tag; save mid-scene and load restores background, characters, music and story position; skip stops at unread text; backlog.
- Common: damage, invulnerability window, death event, trigger zones, pool reuse, `DialogueRunner` state round trip.
- Level graphs (F-072, I-1400): `LevelGraphTest` (every parse error reported at once with node index and ID; header
  and parameter declarations; cycles and a missing output; run order topological with ties by file order, unconnected
  nodes warned; a state used twice is copied, never shared; `merge` modes `over`/`kinds`/`rect`/`region` with `skip`,
  `where`, `as`, `tiles`, `objects`, marks, regions and shared values on 10 x 10 levels; a merge of a node with itself;
  bypass of chain, source and merge nodes; `$` references with defaults, game values, `depth` and nested lists; bad game
  values rejected before any node runs; node-keyed random streams (an unchanged branch keeps its checksum over 100
  seeds when another node changes); stable unique `genId`s outside the checksum; attempts and `failedNode`;
  `keepStates`; graph IDs through `LevelGenerator` and hot reload keeping the last good graph; pipelines reject graph
  nodes and give objects `genId`s); `PipelineGraphsTest` (converted dungeon, cave and terrain pipelines equal the
  pipelines' checksums, attempts and `genId`s for 100 to 200 seeds; chain layout; reserved fields refused).
  `demo-procgen`'s stored checksums still pass.
- Level graphs demo (F-072, I-1401), `demos/demo-level-graphs`: `ConversionTest` (the four `demo-procgen` pipelines,
  copied, and their `PipelineGraphs.convert` graphs give the same checksums, attempts and `genId`s for seeds 0 to 999
  and 7F3A21C9; the stored converted dungeon equals the Java conversion), `ChecksumTest` (stored checksums of the three
  graphs and the four pipelines; the converted dungeon has the dungeon's), `SeedSweepTest` (1,000 seeds of each graph:
  a level every seed, exit and every object reachable by walk or jump, nothing in wall, rock or water; parameters
  change the level, the same values the same checksum), `gradlew :demos:demo-level-graphs:core:seedSweep -Pseeds=N`
  (per-graph and per-node times, linear-graph overhead in alternating rounds); `kit-procgen` `BranchCopyTimingTest`
  (128 x 128, three layers, 200 objects). Emulator (API 23, release): `adb shell am start ... --ei graph 0..2 --ez
  time true` logs each graph's checksum for seed 7F3A21C9 and the Time figures, compared with desktop.
- Level files and state (F-073, I-1410): `kit-procgen` `LevelStateTest` (changes replace earlier ones of the same
  cell or object, added objects removed again are forgotten; the `LevelState.CODEC` writes, reads and writes again the
  same text with parameters, typed properties, escaped names and a snapshot; negative seeds; bad saves name their key;
  run-length text; restore runs only the saved attempt of a retried seed and equals generate-then-apply; after a
  changed graph and step the snapshot gives the saved level with changes, and without one a fresh level with the
  changes not applied; an unknown source is a data error; TMX and TMJ exports with tileset paths, map properties,
  bottom-up rows, typed object properties and `genId`; `LevelEntities` in spawn order); `ember-core`
  `MapSpawnerTest.aGenIdPropertyIsNotAComponentField`; editor `GeneratedLevelExportTest` (a TMX export with a TSX
  tileset and a TMJ export with a TSJ tileset pass `MapDocument.check()`).
- Level saves demo (F-073, I-1411), `demos/demo-level-saves`: `RestoreTest` (200 seeds with 20 random changes each
  restore `EXACT` in one attempt, equal to generate-then-apply by checksum and every object's ID, layer, position and
  properties; the played level returns with hero and gold; with the changed room set 50 seeds give `SNAPSHOT` with the
  saved level or, without a snapshot, `DATA_CHANGED` with a fresh level and no changes; save sizes and restore time),
  `SeparateProcessTest` (a save written by another JVM restores the same level), `ChecksumTest` (generated and
  restored checksums of five seeds, `gradlew :demos:demo-level-saves:core:checksums`), `ExportAndSpawnTest` (the
  stored export `assets/levels/dungeon_7F3A21C9.tmx` equals the current one and reads back with the built map's tiles
  and objects; a restored level spawns without the taken coins and with `Chest.open` in the components);
  the editor's `MapDocumentRoundTripTest` checks the stored export. Emulator (API 23, release): `adb shell am start
  ... --es script save`, then `--es script restore` (and `--ez changed true`) log the outcome and checksum, compared
  with the stored desktop values.
- Editor map objects and rooms (F-074, I-1420, I-1421): `ObjectLayerOpsTest` (each object edit, undo, ids,
  `nextobjectid`, refused shapes), `ObjectRoundTripTest` (every repository map unchanged after object edits elsewhere,
  and read by the runtime), `ObjectInspectorTest` (rows typed by the component schema), `ObjectSpawnTest` (typed
  properties written by the inspector spawn into the components through `MapSpawner`), `ObjectLayerViewDrawTest`;
  `RoomViewTest` (connectors from drags; `Room.fromMap` problems appear and clear; room properties, layers and New
  Room templates read by the runtime), `RoomDrawTest` (the Connector tool and the New Room dialog in headless ImGui),
  `RoomSetDocumentTest` (lossless, overrides in key order, checks, undo), `RoomSetPreviewTest` (the preview's checksum
  and cells equal the game's `GdxAssets` + `LevelGenerator` for demo-level-graphs' three sets, three seeds each;
  unsaved edits; unpicked rooms; the tab draws). Manual (developer): the Connector tool's feel, the Room Set tab's
  layout.
- Editor Level Graph tab (F-075, I-1430): `kit-procgen` `StepInfoTest` (every built-in step described, defaults
  valid, every parameter a step's source reads and every field the demos' pipelines and graphs use described);
  `GraphDocumentTest` (demo graphs byte for byte; edits, undo; saved files parse; key order and unknown fields kept;
  header, view, game steps, templates), `GraphCanvasMathTest` (zoom, pan, hit tests, box select, frame all, link
  drags), `NodeFormTest` (values per type; demo fields written back through the form unchanged and parsed),
  `OpenAsGraphTest` (demo-procgen's four pipelines as graphs give the pipelines' checksums, three seeds each),
  `LevelGraphPanelTest` (the tab draws; demos never saved). Manual (developer): the canvas's feel, the form's
  layout.
- Editor graph preview (F-075, I-1431):
  - `kit-procgen` `DevLevelTest` (properties parsed; the first generation of the requested ID uses them, once).
  - Editor `GraphPreviewTest`: preview checksums equal demo-level-graphs' stored ones and the game's generator,
    with demo-graph-preview's own steps loaded from its classpath. Also debounce and cancel, node results, the
    greyed last good level and the failing node.
  - Editor `GameStepsTest`: `StepSetup` found on a classpath, the init scripts.
  - `demo-graph-preview` `DemoStepsTest`.
  - Scripted Play this seed: run `:demos:demo-graph-preview:desktop:run` with the editor's `play-seed.init.gradle`
    and `JAVA_TOOL_OPTIONS=-Ddemo.graphpreview.exit=true`. The log line's checksum equals the one the preview gives
    for that seed and those values (`GraphPreviewTest` prints it).
  - Manual (developer): the preview's layout and feel, Build from the editor.
- Editor bake and pinned levels (F-076):
  - `kit-procgen` `ConnectorsStepTest`: openings on the edges and `door_<side>` marks become connectors that
    `Room.fromMap` reads; the room header becomes map properties; no opening fails; bad parameters are problems.
  - `kit-procgen` `PinnedLevelTest`: the file reads back the same; the loaded level equals a restored save with the
    same changes; orphans after a graph change; removing changes; bad files list their problems.
  - Editor `BakeTest`: a baked map passes the round-trip gate, refers to the TSX files, has the source properties,
    loads with the same tiles and objects, gets a manifest entry, asks before replacing an edited map; Bake to Room
    variants read by `Room.fromMap`, added to a room set, stitched the same way twice; no `connectors` node, no bake;
    demos cannot bake.
  - Editor `PinnedLevelPanelTest`: Pin Level, the working map's edits saved as changes and reopened equal, the
    game's `PinnedLevel.load` gives the editor's level (checksum), undo removes changes, orphans kept until removed,
    Bake from a pinned level.
  - `demo-bake` `BakeDemoTest`: the editor-written pinned level and baked rooms load in the game.
  - Scripted run: `:demos:demo-bake:desktop:run` with `JAVA_TOOL_OPTIONS=-Ddemo.bake.exit=true` logs the pinned
    level's checksum.
  - Manual (developer): the Bake and Pin popups, editing a pinned level in its Map tab, opening a baked map in Tiled.
- Editor World view (F-082):
  - Editor `WorldDocumentTest`:
    - an unedited `.world` writes back the same text;
    - moves, a multi-room move and a new room save as Tiled writes them (golden text, unknown fields kept), and
      the runtime's `MapWorld.parse` reads the result;
    - undo and redo;
    - overlapping rooms are shown and refused on save;
    - a room the manifest does not list is a problem, but is still drawn.
  - Editor `WorldPanelGeometryTest`:
    - the exits and doors drawn are `MapWorld.exits` and `MapWorld.doors`;
    - openings lie inside their exits;
    - the gate and the pickup are found;
    - moving the tower a cell right cuts it off from the gallery, and the check lists the problem;
    - drags snap to cells (Alt: to tiles).
  - Editor `WorldChecksTest`:
    - for `demo-map-world` and `demo-world-view`, the tab's problems, order and unreachable rooms equal
      `ProgressionCheck` run as a game runs it, through the game's asset loader;
    - a broken world (a missing map, a door to an unknown room) lists its problems with their rooms;
    - the start cell.
  - Editor `WorldPanelTest`:
    - New Room in empty cells: the map file, the world entry and the manifest ID;
    - per-world settings in `editor-settings.json`;
    - built-in demos are edited but never saved;
    - the minimap preview's cells and its step-through.
  - `demo-world-view` `WorldViewDemoTest`:
    - the game's `StepSetup` registers `hero`;
    - the castle is finishable with the key before the gate;
    - the room groups it loads are the manifest's groups.
  - Scripted runs:
    - `:demos:demo-world-view:desktop:run` with `JAVA_TOOL_OPTIONS=-Ddemo.worldview.exit=true` logs
      `castle: 6 rooms, finishable, ...`.
    - The editor screenshot run
      `--screenshot <folder> --project <repo> --game demo-world-view --world maps/castle.world` writes `world.png`.
  - Manual (developer): drag and zoom feel, the look of thumbnails, gates and doors, New Room popup, Open in Tiled.
- Seamless rooms (F-077, I-1450, I-1451):
  - `kit-procgen`:
    - `TerrainStitchTest`: a stitched level's terrain equals painting the whole level's kinds, over 20 seeds; a room
      pasted without the parameter; an unknown tile is an error naming room, cell and GID; Wang tiles read back.
    - `MarkersTest`: markers keep names, properties and their room; `marker:` placement uses only marker cells.
    - `GeneratedRoomTest`: generated rooms have stable IDs, the same rooms for the same seed, connectors; set
      parsing and errors; a graph without connectors is named.
    - `TilesetMatchTest`: rooms may use any of the source's tilesets; a mismatch names both; the export writes both.
  - `demos/demo-room-terrain`:
    - `ChecksumTest`: stored checksums of both pipelines.
    - `SeedSweepTest`: 1,000 seeds of each are playable; both pipelines give the same cells; slimes stand only on
      enemy spots; generated rooms are stitched in.
    - `RoomTerrainDemoTest`: the rooms' tilesets, repainted against pasted terrain, the pool's water.
    - Architecture rules.
  - Editor:
    - `RoomTerrainBakeTest`: the game's loader gives the stored checksum; the bake has both tilesets, passes the
      round-trip gate and equals the stored `seamless_7.tmx`.
    - `RoomSetDocumentTest`: graph entries are kept and listed.
  - Scripted runs:
    - `:demos:demo-room-terrain:desktop:run` with `JAVA_TOOL_OPTIONS=-Ddemo.roomterrain.time=true` logs the checksum
      and timings, then quits.
    - On the emulator: `am start -n dev.ember2d.demo.roomterrain/.android.AndroidLauncher --ez time true`; the
      checksum must equal the desktop's.
  - Manual (developer): the seams of Seamless against Pasted.
- Large worlds (F-078, I-1460, I-1461):
  - `kit-procgen`:
    - `SubgraphTest`: a subgraph equals its graph generated alone at the region's size and merged (20 seeds); params
      reach it; regions and `town#k.square` marks; cycles and nesting over 4 rejected at load; a region too small
      fails the attempt; a kind the parent lacks is an error.
    - `RoadAndRegionsTest`: regions keep their gap on the wanted kinds; a road goes round a wall and bridges once; no
      way is an attempt failure; bad `road` data is named.
    - `LargeLevelTest`: 128 x 128 and 256 x 256 worlds over frames, towns reached, saves under 256 KB (timings
      printed).
    - `SnapshotFormatTest`: a 256 x 256 snapshot stays format version 1 and reads back equal (sizes printed).
  - `demos/demo-overworld`:
    - `ChecksumTest`: stored checksums of seeds 0 to 3 and 11.
    - `SeedSweepTest`: 200 seeds: both towns, the forest glade, both squares reachable, nothing on solid kinds, saves
      under 256 KB, every 20th save restored exactly (timings printed).
    - Architecture rules.
  - Scripted runs: `:demos:demo-overworld:desktop:run` with `JAVA_TOOL_OPTIONS=-Ddemo.overworld.script=true`, Android
    `am start ... --ez script true`: checksum, frame times, save size, Continue, timings at both sizes.
  - Manual (developer): walking and scrolling the overworld, the look of towns, forest and lake, the minimap.
- Map worlds (F-079, I-1470, I-1471): `ember-core` `MapWorldTest` (parsing, y-up positions, neighbours and edge
  exits with partial overlaps and corner-only contacts, errors naming the file and entry, the builder, doors from a
  map) and `CollisionTest.aRemovedGridNoLongerBlocks`; `kit-common` `RoomRunnerTest` (entry builds map, collision and
  entities; edge scrolls keep the world position, pause game time, slide the camera and shift the old map's layers;
  closed edges; doors fade to their arrival object; unknown door targets fail; neighbours load and farther rooms
  unload; a loading room is entered when ready; progress and restore) and `WorldProgressTest`.
- Map world demo (F-079, I-1472), `demos/demo-map-world`: `WorldDataTest` (six rooms, exits as drawn, door pair with
  arrival objects, wall gaps only at exits), `WalkTest` (the scripted walk through all rooms headless with the real
  runner and stored maps, groups at the end, save and continue). Emulator (API 23, release): `adb shell am start ...
  --ez walk true` logs each entry, the change time and the longest frame after each change.
- Minimaps (F-081, I-1485): `kit-common` `MinimapDataTest` (room cells over a code-built world: rooms per cell, walls
  and open exits per side, icons from map properties, objects and doors; tile maps: `mapColor` on top, solid and
  floor fallback, bad colours, empty blocks, block sizes; colour grids), `ExplorationTest` (visit marks rooms and
  shows rooms behind exits, tile radius, reveal, codec round trip, a 64 x 64 save under 1 KB, another map's save
  refused naming both sizes, markers, run-length text), `DrawingTest` (painter into a recording batch: only shown
  cells, state colours, walls, icons and player; the corner box bounds the cells drawn; the full map's fit, pan and
  zoom limits, markers, input); `kit-procgen` `MinimapGridsTest`.
- Minimap demo (F-081, I-1486), `demos/demo-minimap`: `MapDataTest` (the stored castle as room cells with icons; the
  generated 128 x 128 cave's colours per kind from `mapColor`; the kit-procgen grid of the same shape; the cave walk
  reveals and saves small), `CastleWalkTest` (the castle walk visits every cell, the exploration saved and read
  back). Emulator (API 23, release): `--ez walk true` walks the castle and the cave and logs explored counts, build
  times and draw times.
- Progression (F-080, I-1480, I-1481): `kit-procgen` `ProgressionCheckTest` (hand-made fixture worlds: finishable, a
  key behind its own lock, an ability never granted, two locks for one key, gated edges, doors, the order of
  discovery), `RoomGridsTest`, `RoomsWorldTest` (layout invariants, locks in order with their items in earlier
  rooms, same seed same world, objects, `.world` export read back, bad parameters), `LevelWorldTest` (round trip,
  room seeds stable when rooms are added); `kit-platformer` `AbilityProfilesTest` (profiles against `PlatformerSystem`
  simulations with and without double jump and dash), `RoomsWorldSweepTest` (200 seeds with the body's profiles; the
  raised doorway stops the hero without the double jump); `kit-common` `RoomRunnerGatingTest` (locked edges and doors
  refuse, pickups grant, keys used up, taken pickups not spawned again).
- Generated Metroidvania demo (F-080, I-1482), `demos/demo-metroidvania-gen`: `GenSweepTest` (1,000 seeds finishable,
  every lock after its item, room counts, stored checksums), `GenRunTest` (room maps collide as the grids say, the
  scripted run takes every pickup in order and ends on the goal, every locked edge holds the hero),
  `SeparateProcessTest` (a run saved by another JVM continues in the same world), `AssetsTest`. Emulator (API 23):
  `--ez walk true` sweeps 1,000 seeds and logs the combined checksum (equal to the stored one), then plays the first
  world by script to the goal.

## Manual smoke test (per demo, on desktop and on an Android phone)
1. Launch the packaged build (Construo zip / installed APK or AAB).
2. Resize and toggle fullscreen (desktop) or rotate and check notch/safe area (Android); check pixel-perfect scaling.
3. Move the player using action bindings (keyboard on desktop; on-screen controls on Android; gamepad from Phase 6).
4. Verify animations.
5. Collide with walls, one-way platforms and triggers.
6. Pause/resume via menu; alt-tab or Android home button (app suspend) does not unpause the game; returning after several minutes in the background still renders correctly.
7. Switch scenes.
8. Edit the level in Tiled while running (dev build) and see it reload.
9. Play sound and music; change volumes in settings.
10. Save, quit, relaunch, load.
11. Exit and verify clean disposal (no errors in log).
