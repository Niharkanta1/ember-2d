# Incremental Implementation Plan

## Rules
- Implement one task or a tightly coupled small set at a time.
- Before coding: read the relevant spec, inspect current code, summarize the plan, the proposed API and affected packages.
- If the spec is still a draft, expand it to template depth as the first step of the task (see `SPEC_DRIVEN_WORKFLOW.md`).
- Do not modify unrelated files. Do not refactor existing behaviour without a separate approved task.
- Write/adjust tests before or alongside implementation.
- After coding: run the prescribed tests, report results, list files changed and deviations.
- Stop if the spec is ambiguous, an architecture rule is violated, or tests fail unexpectedly.
- Update docs only when behaviour/contracts changed.
- No speculative feature additions. Extraction of demo code into a kit is planned work, not refactoring.
- From Phase 1 on, every task that touches `ember-core` or a kit must keep the Android debug build green.

## Spikes
Time-boxed throwaway prototypes (`templates/SPIKE_TEMPLATE.md`). Code is deleted; the result is a short written finding.

| ID | Question | Time box | When |
| --- | --- | --- | --- |
| S-01 | Can imgui-java render panels in the Ember2D LWJGL3 window and share input correctly with the game? | 1 day | Phase 1 — done: yes (`spikes/S-01-imgui-java.md`) |
| S-04 | Does an Android build with Java 17 features (records, switch expressions), reflection-loaded components and R8 minification run correctly on the minimum API level? | 1 day | Phase 1 — done: yes, with rules (`spikes/S-04-android-java17-r8.md`) |
| S-02 | Does the kinematic mover handle a Tiled platformer map (tile seams, one-way, moving platform) without snagging? Does the libGDX loader resolve object templates and class-typed properties, or must Ember2D resolve them? | 2 days | Phase 2 — done: yes, with conditions (`spikes/S-02-collision-tiled.md`) |
| S-03 | Does blade-ink load an Inky-compiled story and save/restore its state on desktop and Android? | 0.5 day | Start of Phase 5 |
| S-05 | Lighting (F-031): are CPU-extruded alpha-mask shadows with penumbra fins fast enough at 1080p and 320×180 (32 shadowed lights, 5,000 segments) on desktop and the API 23 emulator, or are GPU polar shadow maps needed? What does a normal-buffer pass cost, and can `SpriteRenderSystem` redraw a layer range with normal regions? | 2 days | Phase 6 — done 2026-11-29: yes, with a per-light scissor (`spikes/S-05-lighting.md`) |
| S-06 | Physics platformer (F-032, F-034): does a velocity-driven Box2D hero with zero friction, a chamfered bottom and ground snapping match the kinematic motor's feel (jump height, run speed, slopes) without catching on tile seams and crate corners? Is the one-tick contact latency felt? What do 200 bodies plus lighting and a low post-processing chain cost on the API 23 emulator? | 2 days | Phase 6 — done 2026-11-29: yes; emulator costs measured with the demo in I-870 (`spikes/S-06-physics-platformer.md`) |
| S-07 | Can a standalone libGDX/ImGui editor host manage a repository project and launch a separate desktop game while the game's existing F1 devtools remain fully usable? | 1 day | Phase 7 — host spike done: editor and game ran separately, F1 toggled devtools, both shut down cleanly; project workflows continue in I-1320 |

## Sequence

### Phase 0 — Foundation
- **I-000 Repository bootstrap** — gdx-liftoff skeleton (desktop + Android), module layout, Gradle conventions, version pins, CI. No engine systems. (`PROJECT_STRUCTURE.md`)
- **I-005 Architecture tests** — ArchUnit rules from `ARCHITECTURE.md`, running in CI.
- **I-008 Logging** — logger setup, levels, categories, dev file output.
- **I-009 Desktop packaging** — Construo configuration and a release task. (F-020)

- **G-0 Guide chapter** — write `documents/guide/00-getting-started.md` from the delivered code and demos; developer review and approval required for the phase gate (`ROADMAP.md`)

### Phase 1 — Runtime core
- **I-010 App lifecycle and EngineContext** (F-001, F-019)
- **I-015 Android launcher and smoke build** — `ember-android`, minimum API level decision, debug APK in CI, suspend/resume wiring (F-022, F-020)
- **I-016 Android API guard** — `tools/android-api-check` lints shared sources against minSdk in every build (follow-up of S-04; ADR-015)
- **I-017 Developer launch scripts** — root batch files to run any demo on desktop, an Android emulator or a connected Android phone (F-020, F-022)
- **I-020 Time and loop** — fixed step, catch-up limit, interpolation alpha, pause, time scale (F-002)
- **I-025 Timers, tweens, state-machine helper** (F-002)
- **I-030 Event bus** — immediate and queued delivery, scoped subscriptions (F-019)
- **I-040 ECS foundation** — handles, `EntityRef`, stores, families, phases, queued changes, transform with previous/current state (F-003)
- **I-050 Assets, part 1** — IDs, manifest, `AssetManager` wrapper, fallbacks (F-008)
- **I-060 Rendering and camera, part 1** — sprite system, layers, sorting, camera follow/bounds, pixel-perfect pipeline, context-loss recreation (F-004)
- **I-070 Scene lifecycle** — scene stack, enter/exit, per-scene `World`, cleanup (F-010)
- **I-080 Debug overlay** — FPS, frame time, entity count (F-014)
- **S-01 and S-04 spikes**

- **G-1 Guide chapter** — write `documents/guide/01-core-loop-ecs-scenes.md` from the delivered code and demos; developer review and approval required for the phase gate (`ROADMAP.md`)

### Phase 2 — Platformer slice
- **S-02 spike**
- **I-100 Input actions** — actions, axes, edge/hold state, two contexts (F-005)
- **I-105 Touch actions** — tap, long press, swipe, drag, multi-touch pointers as actions (F-022)
- **I-110 Tiled maps** — loading, rendering, parallax, animated tiles, tile collision mapping (F-009)
- **I-112 Prefabs and Tiled entity placement** — component registry, JSON prefabs, class/override/template/object-reference handling, two-pass spawn, generated R8 keep rules (F-009, F-010)
- **I-120 Kinematic collision** — actors, solids, one-way, riders, triggers, spatial hash queries (F-006)
- **I-122 Basic on-screen controls** — transparent joystick on the left driving a move axis, configurable action buttons on the right, engine-drawn, shown on touch screens; pulled forward from I-225 so Phase 2 features can be tested on Android (F-022, developer decision 2026-11-26)
- **I-130 Animation clips** — atlas and Aseprite import, playback, frame events (F-007)
- **I-135 Animation state machine** — parameters, states, transitions, priorities, validation, hot reload (F-007)
- **I-140 Text rendering** — bitmap and FreeType fonts (F-004)
- **I-150 Hot reload** — file watcher for maps, JSON, atlases, state machines (F-008)
- **I-160 Dev tools** — ImGui panels, inspector, ASM view, collider view (F-018)
- **I-170 demo-platformer level 1**

- **G-2 Guide chapter** — write `documents/guide/02-levels-prefabs-collision-animation.md` from the delivered code and demos; developer review and approval required for the phase gate (`ROADMAP.md`)

### Phase 3 — Platformer kit + services (MVP)
- **I-200 Extract kit-platformer** — move demo player code into the kit; add optional mechanics behind flags (F-015)
- **I-210 Audio** (F-011)
- **I-220 UI** — Scene2D skin, HUD, main/pause menu (F-012)
- **I-225 On-screen controls and safe areas** — builds on I-122: Scene2D-styled widgets, D-pad, layout editing and saving in settings, auto-hide with keyboard/gamepad, safe areas (F-022, F-012)
- **I-230 Settings, save and global data** — settings store, save slots, atomic write, suspend auto-save hook (F-013)
- **I-240 Scene transitions and preloading** (F-010)
- **I-245 Tiled type generator** — Gradle task writing prefab types into the Tiled project (F-009)
- **I-250 demo-platformer complete; desktop release** (F-020)
- **I-255 Android release build** — signed AAB, R8, device test (F-020, F-022)

- **G-3 Guide chapter** — write `documents/guide/03-platformer-ui-audio-saves-android.md` from the delivered code and demos; developer review and approval required for the phase gate (`ROADMAP.md`)

### Phase 4 — Shooter + bullet hell
- **I-300 kit-common** — health, damage, hitboxes, triggers, pools, spawners (F-021)
- **I-310 kit-topdown movement, Y-sort, scrolling camera** (F-016, F-004)
- **I-320 Shooter package** — weapons, reload/ammo, twin-stick aiming (F-016)
- **I-325 kit-bullets** — bullet world, circle collision, graze, emitters, patterns, bullet clear (F-024)
- **I-330 Enemy AI hooks with gdx-ai** (F-016)
- **I-340 demo-shooter with bullet-hell boss stage**

- **G-4 Guide chapter** — write `documents/guide/04-shooter-and-bullet-hell.md` from the delivered code and demos; developer review and approval required for the phase gate (`ROADMAP.md`)

### Phase 5 — RPG + visual novel
- **S-03 spike**
- **I-400 Interaction** (F-017, F-021)
- **I-410 Items and inventory** (F-017)
- **I-420 DialogueRunner in kit-common** (F-021)
- **I-430 World flags** (F-013)
- **I-440 Localisation** — string tables and Ink translation approach (spec to be written first)
- **I-450 demo-rpg**
- **I-460 kit-novel** — tag commands, characters, dialogue box, choices, backlog, auto/skip, save anywhere, gallery (F-023)
- **I-470 demo-novel**

- **G-5 Guide chapter** — write `documents/guide/05-rpg-and-visual-novel.md` from the delivered code and demos; developer review and approval required for the phase gate (`ROADMAP.md`)

### Phase 6 — Optional extras
- **I-500 ember-box2d** (F-006B) — done 2026-11-28: `RigidBody`, `Box2dSystem`, debug drawing, tile bodies; the platformer demo's Crates scene
- **I-510 Particles** (F-014)
- **I-520 Shaders and materials** — hit flash, outline, palette swap (F-026)
- **I-530 Gamepad** (F-005) — done 2026-11-28: `PAD_*` binding names with analog sticks, connect/disconnect events, desktop (jamepad) and Android backends; the platformer is playable with a pad. The rebinding UI followed in I-535
- **I-535 Rebinding UI** (F-005) — `RebindMenu` "press a key / button" screen, `listenForInput`, axis-direction overrides; platformer Settings → Controls
- **I-550 Standalone editor decision** (ADR-009 review) — done 2026-11-28: no editor; the jobs it would do are documented in the wiki page Working-Without-an-Editor. Superseded in part by ADR-027 (2026-12-06): standalone editor approved as additive; in-game devtools remain.
- **I-560 ember-spine** (ADR-021, F-007; only with a Spine license) — skipped by the developer (2026-11-28)
- **I-570 iOS decision** (ADR-019 review; spike first if pursued) — skipped by the developer (2026-11-28)
- **I-580 Project generator** — `./gradlew newGame` creates a game under `demos/` from a blank or demo template (F-027)
- **I-590 Asset tools** — `assetManifest` and `makeClips` generate the manifest and clip sets (F-028)

**Lighting (F-031, ADR-023) — approved 2026-11-29.** In this order:
- **S-05 spike** — done 2026-11-29: CPU-extruded alpha-mask shadows are fast enough with a per-light scissor; the normal pass is cheap (`spikes/S-05-lighting.md`)
- **I-700 Render passes** — done 2026-11-29: `Renderer.addPass`, `RenderPass`, `RenderPassContext`; camera finalised before passes; GL state restored; failure handling; tests with a recording `GL20`
- **I-710 Lighting core** — done 2026-11-29: `Lighting`, settings, environment and transitions, the lightmap, point and spot lights in one batched mesh, the directional light, `MULTIPLY` and `MULTIPLY_2X`, culling and budgets, bands, `LightingKit`
- **I-720 Occluders and shadows** — done 2026-11-29: `LightOccluder` shapes, the occluder index, alpha-mask shadows with penumbra fins, `BEHIND`/`FULL`, masks, the collider, tile and map adapters
- **I-730 Normal maps** — done 2026-11-29 (per texture, see F-031): normal regions on sprites and tilesets, the normal-buffer pass, N·L in the light shader (depends on S-05 part 2)
- **I-740 Diagnostics, bench and demo** — done 2026-11-29 (a real-phone run is still open: it needs a device): `LightingStats`, F3 lines, the dev-tools Lighting panel, the `LightingBench` scene, emulator debug and release runs, budgets written into F-031, the RPG demo's cellar lit (chosen 2026-11-29)
- **I-745 Box2D occluders** — done 2026-11-29 (change request to F-031): `OccludersFromRigidBodies` in `ember-box2d`; the platformer's Crates scene is lit (two lamps, crates and tiles casting shadows, a Lights toggle)
- **G-6 Lighting chapter** — draft written 2026-11-29, waiting for the developer's review: `documents/guide/06-lighting.md` and the wiki page rewritten from the delivered API

**Physics platformer (ADR-024, F-032 to F-036) — approved 2026-11-29 (Pixel Adventure art, a new demo).** In this order:
- **S-06 spike** — done 2026-11-29: feel parity within 2 %, no catching, latency not felt, 0.52 ms per step for 200 bodies on desktop (`spikes/S-06-physics-platformer.md`). Box2D motor feel and corner catching, contact latency, body and post-processing costs on the emulator
- **I-800 Motor seam** — done 2026-11-29 — `PlatformerMotor`, `CollisionMotor`, the new `PlatformerSystem` constructor; replay regression through both constructors (F-032)
- **I-810 Box2D body API and one-way fixtures** — done 2026-11-29 — velocity, impulses, forces, gravity scale, kinematic switch, contact lists, box and ray queries, `RigidBody.oneWay`, `dropThrough`, one-way tiles (F-033)
- **I-820 Box2D motor** — done 2026-11-29 (changes in F-032's change notes) — new module `kit-platformer-box2d`: `Box2dMotor`, grounding and walls from contacts, snapping, pushing, riding, ladders and ropes (F-032)
- **I-830 Joints, chains, water, breakables** — done 2026-11-29 (changes in F-033's change notes; rope grabbing in `kit-platformer-box2d`) — joint components, `Box2dChains.rope`, `Grabbable`, `Buoyancy`, `Breakable`, events, debug draw (F-033)
- **I-840 Post-processing** — done 2026-11-29 (changes in F-034's change notes; emulator run with I-870) — `renderer.post()`, stages, the built-in effects, the merged grading pass, the dev-tools Post panel, bench modes (F-034)
- **I-850 Custom sprite materials** — done 2026-11-29 (changes in F-035's change notes; emulator run with I-870) — material assets, per-sprite params, tile-layer materials, the built-in materials, `WaterReflection`, hot reload (F-035)
- **I-860 Physics platformer demo** — done 2026-11-29: `demos/demo-physics-platformer`, three levels, menus, settings (effects quality, lights), the S-06 bench scene, smoke tests per level (changes in F-036's change notes)
- **I-870 Physics platformer demo: Android and budgets** — done 2026-11-29: the API 23 emulator runs in debug and release at the frame cap in every level with every effect (F-036's performance section). Still open: completing each level by hand (keyboard, pad, touch) and a real phone, both with the developer
- **G-7 Physics platformer chapter** — draft written 2026-11-29, waiting for the developer's review: `documents/guide/07-physics-platformer.md`; wiki pages Post-Processing and Guide-Physics-Platformer added, Physics-Box2D, Kit-Platformer, Sprite-Materials, Assets, Debugging, Home, Glossary and the sidebar updated

**Stress Lab (F-037) — approved 2026-11-30 (all seven scenes; engine phase timing).** In this order:
- **I-900 Demo and measuring HUD** — done 2026-11-30 (changes in F-037's change notes; also `Renderer.renderCallsLastFrame()` and a particle reuse fix in the engine) — `World.phaseNanos` (engine), the demo module, menu, `FrameStats` (average, 1 % low, worst), the HUD, the ramp and the results log
- **I-910 Crate Drop** — done 2026-11-30 — plain and lit (lighting with shadowed lamps, post-processing)
- **I-920 Sprite Swarm** — done 2026-11-30 — animated sprites with Y-sort, rotation, textures and material options, and the raw libGDX baseline
- **I-930 Bullet Storm** — done 2026-11-30 — enemies with continuous patterns, the player ship, graze and hits
- **I-940 Particle Storm** — done 2026-11-30 — pooled particle effects
- **I-950 Everything** — done 2026-11-30 — crates, swarm, bullets and particles together, lit, with post-processing
- **I-960 ECS throughput** — done 2026-11-30 — 10,000 to 100,000 entities with three logic systems, nothing drawn
- **I-970 Measurements** — desktop done 2026-11-30 (F-037's measured results); the API 23 emulator runs every scene but held only about 37 fps that day, so no 60 fps boundary there; phone numbers still open; guide section waiting for review — release builds on desktop and the API 23 emulator; boundaries written into F-037 and a guide section

- **G-6 Guide chapters** — one chapter per adopted extra in `documents/guide/`; developer review and approval required. Drafts written 2026-11-28 (particles, materials, Box2D, gamepad, project and asset tools); waiting for review

**Approved 2026-11-30 (specs Ready with recorded decisions; ADR-025, ADR-026). Not started: development is deferred
until the developer starts it.** Order: F-039 first, then F-038 (its schedules need F-039's clock); F-040 is independent
(wave function collapse, I-1250, after the other generators):
- **F-039 Time of day, weather and seasons** — I-1100 clock and calendar (done 2026-11-30: `ember.climate` with
  `Climate`, `GameClock`, `Calendar`, the clock events, saves, real-time mode, the F3 line and rule 4c; details in
  F-039's change notes); I-1110 sky and daylight (done 2026-11-30: `Sky`, `SkyLighting`, `SkyGrade`, indoors); I-1120 weather (done 2026-11-30: `Weather`, `WeatherType`,
  the forecast, transitions, published values, ambience loops through the new `Audio.loop`); I-1130 effects (done 2026-11-30:
  `PrecipitationLayer`, lightning flash, thunder and bolt, the `Fog` grading effect, wind on swaying sprites, cloud
  shadows); I-1140 seasons (done 2026-11-30: `SeasonalTiles`, `Seasonal`, `SeasonalSystem`, map fields in
  prefabs); I-1150 demo (done 2026-11-30, changed by the developer: a new small demo `demo-climate` instead of the
  RPG demo and the physics platformer extraction, which are not done; the dev-tools Climate panel); I-1160
  measurements and docs (done 2026-11-30: the demo's Heavy mode instead of a Stress Lab option, F-039's measured
  results, guide chapter `06-climate.md` approved 2026-11-30, wiki page Climate-Day-Weather-Seasons)
- **F-038 AI behaviours** (ADR-025; includes a `Throwable` weapon kind in `kit-topdown`) — I-1000 `kit-ai` core (done 2026-11-30: `Blackboard` and layouts, `Brain`,
  sight, hearing, damage and self senses, `TileLineOfSight`, `ThinkSystem`, `AiLibrary`; F-038's change notes); I-1010 behaviour trees (done 2026-11-30: `kit.ai.tree` with composites,
  decorators, `ActionRegistry`, built-in leaves, `Mover`, `BehaviourSystem`, `TreeLibrary`); I-1020 utility AI (done 2026-11-30: `kit.ai.utility`); I-1030 squads
  and debug view (done 2026-11-30: `kit.ai.squad`, `kit.ai.debug`, overlay labels and game panels in the engine); I-1040 top-down tactics (done 2026-11-30: `kit.topdown.tactics`, map layers with `spawn = false`; the Gold in Shadows extraction not done, demos are not edited); I-1050 squad scene (done 2026-12-01: `Throwable` weapons (`ThrowDef`, `ThrowSystem`), the `throw` action, `DangerSense`, `TacticalInputs`; the squad room in the new feature demo `demo-ai` instead of `demo-shooter`, with headless soldier scenarios); I-1060 schedules (done 2026-12-01: `kit.ai.schedule` with routines, places, `ScheduleSystem`, `Residents`, saves; the `wander` leaf);
  I-1070 village scene (done 2026-12-01: in `demo-ai` instead of `demo-rpg`, three maps, eight villagers, headless day tests); I-1080 AI crowd and docs (done 2026-12-01: an AI crowd scene in `demo-ai`, measured results, guide chapter `06-ai.md` (draft), wiki page AI-Behaviours)
- **F-040 Procedural levels** (ADR-026) — I-1200 core and map building (done 2026-12-01: `kit-procgen` with grid, pipelines, seeded random, attempts, map building, TMX text; cooperative jobs instead of threads); I-1210 shape generators (done 2026-12-01: `cave`, `bsp`, `walk`, `noise`, region labelling and joining); I-1220 painting (done 2026-12-01: Wang sets from TSX text assets, bitmask tables, decoration, autotiling hand-made maps; manifest type `text`);
  I-1230 rooms (done 2026-12-01: room maps and sets, graph stitching with corridors, grid stitching with chance cells, linear chains); I-1240 placement, checks, jump reachability (done 2026-12-01: `marks`, `place`, `check`, walk and jump reachability); I-1250 wave function collapse (done 2026-12-01: `WaveCollapse` and the `wfc` step); I-1260 demos (done 2026-12-01: a new feature demo `demo-procgen` with four pipelines, 1,000-seed sweeps, the Level panel); I-1270 seed sweeps and timings (done 2026-12-01: `seedSweep` task, stored checksums, desktop and emulator timings, the same checksums on Android); I-1280 docs (done 2026-12-01: guide chapter `06-procgen.md` (draft), wiki page Procedural-Levels)

**Level generation framework (ADR-030 accepted 2026-12-09, 1A–9A; F-072 approved, nothing started).** The developer's
"Advanced Level Generator": rooms by hand or generated, node-based assembly in the editor, level files with Tiled,
run-time room-based and fully procedural generation with save and restore, as one framework on `kit-procgen`. Gap
analysis and decisions 1 to 9 in ADR-030; editor tasks in `IMPLEMENTATION_PLAN_EDITOR.md` Phase I. Each task gets its
own small feature demo (existing demos are not edited). Order (2026-12-09): F-072, F-073, F-079, F-081, F-080, then the editor (F-074 to F-076, World view), then F-077, F-078;
F-072 to F-082 are part of this framework (ADR-030 amendment 1 adds F-079 to F-082).
- **F-072 Level graphs** (Implemented 2026-12-09, approved 2026-12-09, decisions 1A–5A) — I-1400 (done 2026-12-09) `kit-procgen` package `graph`:
  `*.graph.json` (nodes with inputs, `merge`, `output`, declared parameters with `{"$": "name"}` references, bypass),
  evaluator with branch copies, random numbers keyed by node ID, `genId` on generated objects, `GraphRun`/`NodeState`
  for tools, `PipelineGraphs.convert` (same checksums as the pipeline); I-1401 (done 2026-12-09) feature demo `demo-level-graphs`,
  1,000-seed sweeps, stored checksums, desktop and emulator timings, guide `06-procgen.md` section
- **F-073 Level files and level state** (Implemented 2026-12-09; I-1410 and I-1411 done 2026-12-09) — I-1410 export as TMX (TMJ on request) that refers to the
  project's TSX files and records graph, seed and parameters in map properties (passes the editor's round-trip gate);
  `LevelState` for saves: graph or pipeline ID, seed, attempt seed (restore without the failed attempts), parameters,
  a fingerprint of the generator data, changes made in play (tiles per layer, objects removed, moved or changed by
  `genId`), an optional snapshot used when the fingerprint differs; `genId` to entity after `MapSpawner`; through
  `SaveData`/`SaveCodec` (F-013); I-1411 feature demo `demo-level-saves` (play, change, save, quit, restore; restore
  after a changed room set with and without a snapshot)
- **F-077 Room-based levels at run time** (Implemented 2026-12-13, `specs/F-077-ROOM-LEVELS.md`; guide 06 "Seamless rooms" awaits review) — I-1450 rooms with a `terrain` layer autotiled with the
  level after stitching (no seams), a `markers` layer for spawn points and points of interest, rooms generated at
  run time from a room graph (F-076's room output), several tilesets per level; I-1451 feature demo `demo-room-terrain`
  (multi-level runs, `LevelWorld`, moved to F-080 by ADR-030 amendment 1)
- **F-078 Large procedural worlds** (Implemented 2026-12-13, `specs/F-078-LARGE-WORLDS.md`; guide 06 "Large worlds" awaits review) — I-1460 `subgraph` node (a region generated by its own graph and
  size: biomes, towns inside an overworld), maps measured up to 256 x 256 on desktop and the emulator, snapshot sizes
  in saves; streamed or infinite worlds stay a non-goal (ADR-030 decision 7); feature demo `demo-overworld`
- **F-079 Map worlds** (Implemented 2026-12-09, `specs/F-079-MAP-WORLDS.md`; guide 06 §8c awaits review) — I-1470 `ember.tilemap.MapWorld`
  reads Tiled `.world` files (rooms with world positions, neighbours, exits at edges and door objects); `kit-common`
  package `world` (I-1471): current room and neighbours loaded through asset groups, scroll or fade room transitions
  inside one scene, camera bounds per room, visited rooms in saves; generated worlds use the same type through a
  builder and a `RoomMaps` hook (`LevelWorld` with `rooms_world` in F-080); I-1472 feature demo `demo-map-world`
- **F-080 Progression: locks, keys and abilities** (Implemented 2026-12-11, `specs/F-080-PROGRESSION.md`; guide 06 §8e awaits review) — I-1480 to I-1482; `requires`/`grants`
  properties, ability profiles (`kit-platformer`: `JumpReachability` with and without double jump, dash, wall jump),
  a `progression` check for hand-made and generated worlds, a `rooms_world` step (rooms on a screen-cell grid, main
  path, branches, loops, keys placed before their locks) writing a `.world` and one map per room; feature demo
  `demo-metroidvania-gen` with 1,000-seed sweeps
- **F-081 Minimaps** (Implemented 2026-12-11, `specs/F-081-MINIMAPS.md`; guide 06 §8d awaits review) — I-1485, I-1486; `kit-common` package `minimap`: map data from a `TileMap`
  or `MapWorld`, room-cell style (walls, doors, icons from tags and `markers`, unseen/seen/visited) and tile style
  (`mapColor` tile property or cell kind, hidden until explored), exploration state in `SaveData`, Scene2D corner
  minimap and full-map screen (pan, zoom, markers, legend), touch and gamepad; feature demo `demo-minimap`
- **I-1490 Docs** — guide chapter `06-procgen.md` sections per slice (written with each task) and a final review pass,
  wiki page Procedural-Levels; developer review required

### Phase 7 — Standalone editor workbench (ADR-027; active now, additive)
- **I-1300 Editor decision and foundation spec** — done 2026-12-06: ADR-027, F-041 and architecture/roadmap alignment; in-game devtools retained.
- **S-07 Standalone host spike** — done: editor and platformer dev game ran in separate windows; F1 showed and hid the in-game devtools; both apps shut down cleanly. Android and desktop release-classpath checks passed.
- **I-1310 Editor desktop host and shell** — done: standalone host lifecycle, File/View/Help shell, DPI-aware system UI font, and dockable panels that resize with the viewport (F-041).
- **I-1320 Workspace/project management** — done: recent-project persistence, repository validation, `newGame` form, generated-game discovery and the direct Gradle task runner. After restarting and reopening the persisted repository, the editor showed generated `my-game` alongside the 10 demos. Regression tests and module-dependency validation pass; the user exercised editor shutdown during an active child task (F-041).
- **I-1330 Offline ECS scene workflow** — code complete; 8 focused tests and the full 18-test editor suite pass. Manual desktop save/reopen smoke remains pending (F-042).
- **I-1331 Scene and generated-project lifecycle** — code and automated checks complete: confirm before discarding scene edits or deleting saved scene/project data; eligible generated projects move to the Recycle Bin and are removed from `settings.gradle`. Editor tests (26) and module-dependency checks pass; Android release and game release-classpath checks pass. Manual desktop confirmation/Recycling Bin smoke remains pending (F-043).
- **I-1332 Editor shell layout and exit guard** — code complete (approved 2026-12-06); 16 new tests, the full 42-test editor suite, module-dependency, Android release and game release-classpath checks pass. Desktop smoke on 2026-12-07 passed for layout, World panel, Ctrl+S, Delete, window-close and File › Exit prompts (Cancel, Discard); Save and Exit, Alt+F4 and a read-only save failure remain unverified: World panel beside Workspace, menu/shortcut scene actions, tabbed Task Output/Problems, games table, status bar and a save/discard/cancel prompt on every exit path (F-044).
- **I-1335 System Pipeline metadata** — done 2026-12-08 (F-052): read-only `World.systems(out)` and `Family.required/excluded(out)`; a `systems` request over the editor–game link; View › System Pipeline lists the linked game's systems by phase in run order with families, entity counts, disabled/paused badges and phase times. No toggle, no per-system timing.
- **I-1340 Runtime scene data** — implemented 2026-12-07 (F-045; first slice): editor scene files become versioned `scene` assets in the game, spawned by `SceneSpawner` through the component registry and prefab library; built-in demos open read-only; new `demo-scene-data` feature demo. Prefab editing, the scene sidecar and parallax move to later I-134x tasks.
- **I-1341 Scene settings** — done 2026-12-07 (F-046): optional `settings` (map, camera start/zoom/bounds, music) in the scene file, applied by `ember.scene.SceneLoader`; editor Scene Settings with manifest map/music combos and a read-only map-layer/parallax view; new `demo-scene-settings` feature demo.
- **I-1342 Play from editor** — done 2026-12-07 (F-047): Scene › Play (`F5`) saves and runs the open game's dev launcher, Stop (`Shift+F5`); hot reload restarts the current scene when its scene file changes; the blank template loads `scene.main`.
- **I-1343 Undo/redo** — done 2026-12-07 (F-048): bounded (100-step) undo/redo of every scene edit with merged typing and a saved marker; Edit menu, `Ctrl+Z` / `Ctrl+Y`; round-trip guarantee tested.
- **I-1344 Typed component fields** — done 2026-12-07 (F-049): `ComponentSchema` dev tool and per-game `componentSchema` task; typed Inspector widgets with greyed defaults (prefab values for prefab entities), per-field undo, unknown fields in Problems, raw JSON fallback.
- **I-1345 Scene preview with parallax** — done 2026-12-07 (F-050): Scene View drawing the map (runtime `TileMapRenderer`, parallax matched to the game camera), sprites and texts; pan/zoom, overlays, click to select, drag to move (one undo step); new public `FolderAssets` for tools.
- **I-1347 Multiple scenes per game in the editor** — done 2026-12-09 (F-070): a Scene list per game in the Scene panel and File › Open Scene, New/Duplicate/Rename/Delete Scene (Recycle Bin; code that names the ID listed in Problems, never edited), same-ID clashes in Problems, last scene per game remembered, Assets › Open in World; Play This Scene (`Ctrl+F5`) through the new `EngineConfig.sceneForFile` and the dev property `ember.playScene`; the blank template's `MainScene(String sceneId)`; feature demo `demo-scenes`. Lifts the one-scene limit F-042/F-045 kept for the first slice.
- **I-1348 Play targets** — done 2026-12-09 (F-071, decisions 1A–6A; requested by the developer 2026-12-09). Play runs the game docked in a Game panel by default: the game stays its own process with its window hidden, and its dev tools stream each frame over a second loopback channel (`EMBER_EDITOR_VIEW`) while the panel forwards keyboard, mouse and wheel and resizes the game to the panel; Pop out / Dock without a restart, and a Docked/Window toggle beside Play. Play on Emulator and Play on Phone (adb): start an AVD and wait for boot, `installDebug` for one device, launch, stream logcat into Task Output, Stop force-stops the app. No runtime or release-build change.
- **I-1346 Editor–game link** — done 2026-12-07 (F-051): loopback link with a token from the dev tools to the editor that started the game; Pause/Resume (`F6`), Step (`F7`), time scale; World › Live entities and a read-only live Inspector; explicit Apply to scene as one undo step.
- **Editor delivery order (2026-12-07):** I-1354 → I-1355 → I-1361 first (maps, autotile, animation), then I-1335, I-1351 to I-1353 and the rest as listed (see `IMPLEMENTATION_PLAN_EDITOR.md`).
- **I-1350 Tilemap, autotile and asset pipeline** — split into the tasks below (editor Phases D and E).
  - **I-1351 Prefab editor** — done 2026-12-08 (F-053): a Prefabs panel (tree, filter, New/Duplicate/Rename/Delete with a search of scene and map uses, Rename updating scene files), the Inspector editing a prefab with typed fields, per-prefab undo, validation against the component schema, atomic save that keeps line endings, then one Gradle run of `assetManifest`, `tiledTypes` and `componentSchema`; old-version flags; a Prefab Preview tab. Built-in demos: editable, never saved.
  - **I-1352 Asset browser and previews** — done 2026-12-08 (F-054): an Assets panel (folder tree and sortable manifest table, filters, status per file from `ManifestTool.suggest`, right-click Copy id/path, Reveal, Open with), an Asset Preview tab (texture, atlas, bitmap and FreeType fonts, sound, music, particles, text), safe import by drop or File › Import Assets… (Replace / Keep both / Skip), and a Tasks menu (Update Manifest, Make Clips…, Tiled Types). Built-in demos: browse and preview only. Atlas packing evaluated: not added (`gdx-tools` is not registered).
  - **I-1353 Asset references and project health** — done 2026-12-08 (F-055): a reference index over scenes, prefabs, clip sets, state machines, materials and Tiled files; Used by in the Asset Preview and Uses in the Inspector; a Project Health panel (missing IDs, regions and files, unreadable files, component schema, build prerequisites, assets no data file uses); Rename / Move that updates the manifest entry and JSON users byte-for-byte and lists Tiled files and code to fix by hand. Built-in demos: views only.
  - **I-1311 Editor look and feel** — done 2026-12-08 (F-068): bundled Inter, JetBrains Mono and Lucide icon fonts; dark and light themes with theme status colours; View › UI Scale (80–150 %, `Ctrl+=`/`Ctrl+-`/`Ctrl+0`); a toolbar (Save, Undo, Redo, Play, Pause, Step, Stop); the dock layout kept in `layout.ini`, theme, scale and open panels in `workspace.json`; `EditorMain --screenshot`.
  - **I-1312 Editor logging** — done 2026-12-08 (F-069): `~/.ember2d/editor/logs/editor.log` per session (10 old logs kept, 20 MB cap for INFO/DEBUG); projects, files, saves, tasks, Play and link, Problems lines and caught errors with stack traces; a frame guard that keeps the editor running after a panel error, with a dialog; Help › Open Log Folder, Copy Log Path, Verbose Logging; crash logs.
  - **I-1354 Map canvas: new maps and tilesets, layer order and parallax, TMX/TMJ editing with a round-trip gate** — done 2026-12-07 (F-056): Map tabs with the runtime map renderer, brush/eraser/rectangle/bucket/picker/select, tileset palette with `solid`/`oneWay`, Layers panel (order, render layer, parallax), Draw Order view, map properties and resize, New Map and New Tileset from Image, undo, atomic save, Open in Tiled; maps that fail the round-trip gate open read-only.
  - **I-1355 Autotile rules and terrain brush** — done 2026-12-07 (F-057): Autotile tabs for F-040 `*.autotile.json` (tileset per table remembered in the workspace file, mask pictures with missing/warning colours, tile and variant assignment with weights, `fill`, test pad, the runtime parser's problems), New Autotile Table (runs `assetManifest`), the Map tab's Terrain tool (`T`) and Layers › Re-autotile… (bitmask table or Wang set, equal to `TerrainPainter.autotile`); `tools/editor` now depends on `kit-procgen` (ARCHITECTURE.md rule 13).
  - **I-1356 Per-tile shapes: collision, occlusion, navigation** — spec F-067 approved 2026-12-07; runtime slices 1 and 2 and feature demo `demo-tile-shapes` done 2026-12-07; editor slice (Tile Shapes palette mode, View › Tile Shapes) done 2026-12-08. Tiled per-tile object groups tagged `collision`/`occluder`/`nav` become `TileMap.shapes()`; `Occluders.fromTileShapes`, `TileMap.navGrid(n)` for `PathPlanner`, `Box2dSystem.addTileShapes`, then a Tile Shapes mode in the editor palette. Kinematic slopes and a navmesh are out of scope.
- **I-1360 Animation and visual-effects tools** — split into the tasks below (editor Phase F).
  - **I-1361 Animation workbench** — done 2026-12-07 (F-058): an Animation tab for `*.clips.json` and `*.asm.json` (clip fields, events, preview; parameter, state and transition tables, a graph with box positions kept in the workspace file), checked by the game's own `AnimationLibrary` and `AsmLibrary`, a simulator that runs the game's `AsmSystem` and `AnimationSystem`, File › New Animation… and Make Clips… (runs `makeClips`); the runtime is unchanged.
  - **Sample game `demo-editor-features`** — assets done 2026-12-07 (developer-approved plan, no spec): samples for the editor from I-1354, I-1355, I-1356 and I-1361: a showcase map (parallax, opacity, render layer, objects), per-tile shapes, autotile samples for every layout (`wang16`, corner Wang set, `blob47` with variants, a 3x3 block as `blob47` with `fill`), clip sets from sheets, an atlas and an Aseprite export, and two state machines. Art from `assets-src/demo-editor-features`; `SamplesTest` checks the maps against `TerrainPainter`. The game scene that uses them comes later.
  - **I-1362 Materials and shaders** — done 2026-12-08 (F-059): Material tabs for `*.material.json` (shader pickers, uniform rows with colour or number widgets, textures, the driver compile log with Open at line, a live preview of a test card, a sprite or region, or a tile layer, kept on the last good shader), New Material from templates, Copy as New Material for built-ins, live reload of shader files, an external editor command, sprite materials in the Scene View; `MaterialLibrary.compileLog` in `ember-core`; feature demo `demo-materials`.
  - **I-1363 Lighting** — done 2026-12-08 (F-060): the scene file's optional `settings.lighting` block (`SceneLightingData` in `ember-core` data, applied by `SceneLighting`), a Lighting section in Scene Settings, a lit Scene View drawn by the runtime's sprite, map, text and lighting code (Shadows and Normals toggles), light and occluder gizmos with handles (one undo step per drag, Ctrl snaps), Add Light / Add Occluder, a Lighting panel (budgets, preview layers, seven checks also in Problems), toggles kept per game in the workspace file; feature demo `demo-lighting`.
  - **I-1364 Particles** — done 2026-12-08 (F-061): a Particle tab per `.p` file (emitter list with show/solo, every stored value as a typed field, curve and gradient editors, options, images with "Copy image here…", undo, save; demos editable but never saved), a world-unit preview at the game's scale with a grid and the view outline, six checks also in Problems, New Particle Effect… from four CC0 presets (Sparks, Smoke, Dust, Rain), an *Edit effect* link on `ParticleSource`, a Particles toggle in the Scene View kept per game; feature demo `demo-particles`.
- **I-1370 UI, input, audio and localisation tools** — split into the tasks below (editor Phase G).
  - **I-1371 UI layout data and editor** — done 2026-12-09 (F-062): `*.ui.json` layouts (manifest type `ui`) built by `ember.ui.UiLayouts` (thirteen widgets, string keys, events as `UiLayoutEvent`, nine-patches, `TabPane` tabs horizontal or vertical, vertical sliders, every problem reported together), `EngineConfig.uiReferenceHeight` for 1080p and fullscreen, `DisplaySettings` and the `fullscreen` check box action; the editor's UI Layout tab (widget palette, hierarchy with drag and drop, properties with a nine-patch split editor, a preview built by the runtime at screen profiles and languages with Interact, checks also in Problems, New UI Layout… from templates, undo, save); feature demo `demo-ui-layout`.
  - **I-1372 Input bindings and touch controls** — done 2026-12-09 (F-063). The editor's Input tab (one per game) edits contexts, actions, axes and bindings (from a list or by Listen), the touch gesture thresholds and the touch controls. It previews the controls on phone and tablet profiles with the safe area, and controls can be dragged there. Checks: the runtime's own problems (Save is blocked while there are any), conflicts within a context, and touch fit. Runtime additions: `InputBindings.inputNames()`/`keyName`, and the public `TouchControlsPlacement` that `TouchControls` now uses. Feature demo `demo-input`.
  - **I-1373 Audio panel** — done 2026-12-09 (F-064). The editor's Audio panel lists a game's sound and music assets with lengths from WAV and OGG headers, plays them at preview master/music/sfx volumes, and shows Used by (asset files, scene music, and the ID in the game's code and data files). Checks: missing files, formats libGDX cannot play, sound effects too big for Android's SoundPool, and unused assets (info). A crossfade test uses the runtime's linear fade, and Scene Settings › Music has Preview. No runtime change. Feature demo `demo-audio`.
  - **I-1374 Localisation tables** — deferred by the developer 2026-12-09: spec F-065 expanded and approved (1A–6A), then skipped before any code; not part of the Phase 7 work for now.
- **I-1380 Build and release manager** — local desktop/Android validation, packaging, version and artifact history; no publishing without a later approved task.
  - **I-1381 Build and release manager** — done 2026-12-09 (F-066; amended 2026-12-09: no false "failed" from the exit-code race, Build output in the panel, up-to-date packages kept, build leftovers deleted after every build, Tasks › Clean Build Files). The editor's Build panel runs the F-020 tasks (core tests, Construo desktop packages, Android debug/release APK and bundle) after pre-flight checks: module, version and version code, signing keys by name only (values are never read into the editor), prerequisites and Android SDK, Project Health, unsaved documents and the git commit. Games made with New Game keep each successful build in `releases/<version>/<target>/` with `release.json` (commit, SHA-256 per file, R8 `mapping.txt`, a per-target checklist); built-in demos keep nothing. Verify checksums and Reveal for past releases. The root `.gitignore` ignores `demos/*/releases/`. No runtime change.
- **G-8 Editor guide** — draft written 2026-12-07 (`documents/guide/08-editor.md`: workspace, scene entities, scene file, scene settings, Play, undo/redo; F-042 to F-048); extend with each later Phase 7 task; developer review required.

### Demo: Gold in Shadows (F-029, F-030) — approved 2026-11-28
The developer's own libGDX game, rebuilt on Ember2D. One task at a time, in this order:
- **I-600 Project and assets** — done 2026-11-28: `newGame` (blank) as `demo-gold-in-shadows`; the original art with ART-CREDITS; clip sets; generated sounds; `ConvertLevels.java` turns the ASCII levels into Tiled maps with the original auto-tiling; the reachability test
- **I-610 Field of view and fog** (F-030) — done 2026-11-28: `kit-topdown` `vision`: `VisionField`, `FogLayer`, `VisionSystem`, `HiddenInFog`
- **I-620 Player** — done 2026-11-29: movement, mouse/stick aim, the 600 RPM rifle with reload, hearts and difficulty, hit feedback, camera, HUD
- **I-630 Creatures** — done 2026-11-29: rat, slug, ghoul, cultist: behaviours, perception, alerts and noise, telegraphed attacks, drops
- **I-640 The world** — done 2026-11-29: gold, medkits, chests, key and exit door, spike traps, the three-level campaign, score and saves
- **I-650 Screens and platforms** — done 2026-11-29: title, settings (difficulty, controls), pause, level-complete, death and end screens; Android twin-stick controls; gamepad; emulator checks (API 23, debug and release); fixed the engine's touch controls drawing in a letterboxed viewport
- **I-660 Documentation** — done 2026-11-29: the demo README (how to play, how it is built, original → Ember2D class map, screenshots), the wiki guide, the F-030 wiki page

## Definition of Done
- Acceptance criteria fulfilled.
- Unit/integration tests pass; architecture tests pass; Android debug build passes (from Phase 1).
- No new dependency cycle; no new third-party dependency outside the register in `TECHNICAL_DECISIONS.md`.
- Public API documented and marked `@PublicApi`.
- Resource lifecycle validated (including Android suspend/resume where relevant).
- A demo or test proves the behaviour.
- If the task changes a public API covered by an approved guide chapter, that chapter is updated.
- No unrelated refactor.
- Specification and implementation match, or the deviation is documented and approved.
