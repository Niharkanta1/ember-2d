# Feature Specifications

Specifications define feature scope, behaviour, API boundaries and acceptance criteria. Each feature is implemented as small tasks against its spec. See `../SPEC_DRIVEN_WORKFLOW.md` for spec status rules: **Draft** specs define scope and must be expanded to template depth before implementation; **Ready** specs are authoritative.

| ID | Spec | Phase | Package / module | Status |
| --- | --- | --- | --- | --- |
| F-020 | Packaging and release builds (desktop, Android) | 0, 1, 3 | `ember-desktop`, `ember-android` | Desktop Ready; Android debug build done; Android release Draft |
| F-001 | Engine core and app lifecycle | 1 | `ember.app` | Ready |
| F-002 | Time, loop, timers, tweens | 1 | `ember.core` | Ready |
| F-003 | Entity component system | 1 | `ember.ecs` | Ready |
| F-019 | Events and EngineContext | 1 | `ember.event`, `ember.app` | Ready |
| F-004 | Rendering, camera, text | 1, 2, 4 | `ember.render`, `ember.camera` | Part 1 Ready; text, look-ahead, parallax, UI, safe area Draft |
| F-008 | Assets and hot reload | 1, 2, 3 | `ember.assets` | Part 1 Ready; hot reload and preloading Draft |
| F-010 | Scenes, data, prefabs, component registry | 1, 2, 3 | `ember.app`, `ember.scene`, `ember.data` | Scene lifecycle Ready; rest Draft |
| F-014 | Debug overlay and particles | 1, 6 | `ember.debug`, `ember.particles` | Overlay (Phase 1) and particles (I-510) Ready; rest Draft |
| F-022 | Android platform and touch input | 1, 2, 3 | `ember-android`, `ember.input` | Launcher Ready; rest Draft |
| F-005 | Input actions | 2, 3, 6 | `ember.input` | Ready (I-100, I-530, I-535) |
| F-006 | Physics: kinematic collision | 2 | `ember.collision` | Draft |
| F-007 | Animation and animation state machine | 2, 6 | `ember.animation` | Draft |
| F-009 | Tilemaps and entity placement (Tiled) | 2, 3 | `ember.tilemap` | Draft |
| F-018 | Editor strategy: in-game dev tools | 2 | `ember-devtools` | Draft |
| F-011 | Audio | 3 | `ember.audio` | Draft |
| F-012 | Game UI (Scene2D) | 3 | `ember.ui` | Draft |
| F-013 | Save slots, world flags, settings | 3, 5 | `ember.save` | Draft |
| F-015 | Platformer kit | 2, 3 | `kit-platformer` | Draft |
| F-021 | Common gameplay kit (incl. dialogue runner) | 4, 5 | `kit-common` | Draft |
| F-024 | Bullet kit (projectiles, bullet hell) | 4 | `kit-bullets` | Ready |
| F-025 | Localisation (string tables, language setting, translated Ink stories) | 5 | `ember-core` / `ember.i18n` | Ready |
| F-016 | Top-down movement and shooter | 4 | `kit-topdown` | Draft |
| F-017 | RPG package | 5 | `kit-topdown` | Draft |
| F-023 | Visual novel kit | 5 | `kit-novel` | Ready (I-460, I-470) |
| F-006B | Optional Box2D module | 6 | `ember-box2d` | Ready (I-500) |
| F-026 | Sprite materials: hit flash, outline, palette swap | 6 | `ember.render`, `kit-common` | Ready (I-520) |
| F-027 | Project generator (`newGame`) | 6 | `tools/new-game` | Ready (I-580) |
| F-028 | Asset tools: manifest and clip generation | 6 | `tools/asset-tools` | Ready (I-590) |
| F-029 | Gold in Shadows demo | demos | `demos/demo-gold-in-shadows` | Ready (I-600 to I-660) |
| F-030 | Field of view and fog | 6 | `kit-topdown` (`vision`) | Ready (I-610) |
| F-031 | 2D lighting: ambient, point, spot and directional lights, occluders with soft shadows, normal maps; render-pass hook | 6 | `ember-core` (`ember.light`, `ember.render`) | Ready (I-700 to I-740; ADR-023) |
| F-032 | Platformer motors: the motor seam and a Box2D motor | 6 | `kit-platformer`, new `kit-platformer-box2d` | Ready (S-06, I-800, I-820; ADR-024) |
| F-033 | Box2D body API, joints, one-way fixtures, water and breakables | 6 | `ember-box2d` | Ready (I-810, I-830; ADR-024) |
| F-034 | Post-processing: bloom, colour grading, vignette, god rays, chromatic aberration, film grain | 6 | `ember-core` (`ember.render.post`) | Ready (I-840; ADR-024) |
| F-035 | Custom sprite materials: wind, dissolve, scroll, water and reflections | 6 | `ember-core` (`ember.render`) | Ready (I-850; ADR-024) |
| F-036 | Physics platformer demo | demos | `demos/demo-physics-platformer` | Ready (I-860, I-870; ADR-024) |
| F-037 | Stress Lab: performance scenes (physics, lit physics, sprite swarm, bullet storm, particles, everything, ECS throughput) with ramps to the 60 fps boundary | demos | `demos/demo-stress-lab` | Implemented, awaiting review (I-900 to I-970) |
| F-038 | AI behaviours: blackboards, senses, utility AI, behaviour trees, schedules and routines, squads, top-down tactics | 6 | new `kit-ai`; `kit-topdown` (`tactics`) | Ready, not started (approved 2026-11-30; I-1000 to I-1080; ADR-025) |
| F-039 | Time of day, weather and seasons: game clock and calendar, sky and daylight, weather with rain, snow, fog, wind and lightning, seasonal tiles and sprites | 6 | `ember-core` (`ember.climate`), bridge in `ember.light` | Ready, not started (approved 2026-11-30; I-1100 to I-1160) |
| F-040 | Procedural level generation: caves, BSP, walkers, noise, room stitching, wave function collapse, Wang and bitmask autotiling, placement and playability checks | 6 | new `kit-procgen`; `kit-platformer` (jump reachability) | Ready, not started (approved 2026-11-30; I-1200 to I-1280; ADR-026) |
| F-041 | Standalone editor workbench foundation; additive to in-game devtools and existing tools | 7 | `tools/editor` | Ready (approved 2026-12-06; ADR-027; S-07, I-1300, I-1310) |
| F-042 | Offline ECS scene workflow in the standalone editor | 7 | `tools/editor` | Implemented (I-1330; manual desktop smoke pending) |
| F-043 | Scene and generated-project lifecycle actions in the editor | 7 | `tools/editor` | Implemented (I-1331; manual desktop smoke pending) |
| F-044 | Editor shell layout (World panel, menus, tabbed diagnostics) and unsaved-change exit guard | 7 | `tools/editor` | Ready (approved 2026-12-06; I-1332) |
| F-045 | Runtime scene data (`scene` assets, `SceneSpawner`) and editor scene files in game assets | 7 | `ember-core` (`ember.data`), `tools/asset-tools`, `tools/editor` | Implemented (I-1340, 2026-12-07) |
| F-046 | Scene settings in scene files (map, camera, music), `ember.scene.SceneLoader`, editor Scene Settings | 7 | `ember-core` (`ember.data`, `ember.scene`), `tools/editor` | Implemented (I-1341, 2026-12-07) |
| F-047 | Play from editor (Play/Stop, live scene reload on save), blank template loads `scene.main` | 7 | `tools/editor`, `ember-core` (`ember.app` hot reload), `tools/new-game` | Implemented (I-1342, 2026-12-07) |
| F-048 | Editor undo/redo for scene edits (bounded history, merged typing, saved marker), round-trip guarantee | 7 | `tools/editor` | Implemented (I-1343, 2026-12-07) |
| F-049 | Editor typed component fields (`ComponentSchema` export, typed Inspector) | 7 | `ember-core` (`ember.data`), root build, `tools/editor` | Implemented (I-1344, 2026-12-07) |
| F-050 | Editor scene preview with parallax (Scene View, select and drag) | 7 | `tools/editor`, `ember-core` (`ember.assets`) | Implemented (I-1345, 2026-12-07) |
| F-051 | Editor–game link (pause, step, time scale, live inspection, Apply to scene) | 7 | `ember-devtools`, `tools/editor` | Implemented (I-1346, 2026-12-07) |
| F-052 | System Pipeline panel (read-only system metadata) | 7 | `ember-core` (`ember.ecs`), `ember-devtools`, `tools/editor` | Implemented (approved 2026-12-07; I-1335 done 2026-12-08) |
| F-053 | Editor prefab editor | 7 | `tools/editor` | Implemented (approved 2026-12-08; I-1351 done 2026-12-08) |
| F-054 | Editor asset browser and previews | 7 | `tools/editor` | Implemented (approved 2026-12-08; I-1352 done 2026-12-08) |
| F-055 | Editor asset references and project health | 7 | `tools/editor` | Implemented (approved 2026-12-08; I-1353 done 2026-12-08) |
| F-056 | Editor map canvas (new maps and tilesets, layer order and parallax, TMX/TMJ tile editing, round-trip gate) | 7 | `tools/editor` | Implemented (I-1354, 2026-12-07) |
| F-057 | Editor autotile rules and terrain brush | 7 | `tools/editor` (uses `kit-procgen`) | Implemented (I-1355, 2026-12-07) |
| F-058 | Editor animation workbench (clips, state machines, simulator) | 7 | `tools/editor` | Implemented (I-1361, 2026-12-07) |
| F-059 | Editor materials and shaders | 7 | `tools/editor` | Approved 2026-12-08 (I-1362 in progress) |
| F-060 | Editor lighting placement and preview | 7 | `tools/editor` | Implemented (approved 2026-12-08; I-1363 done 2026-12-08) |
| F-061 | Editor particle effects (`.p`) | 7 | `tools/editor` | Implemented (approved 2026-12-08; I-1364 done 2026-12-08) |
| F-062 | UI layout data (`ember.ui.UiLayout`) and editor UI layout editor | 7 | `ember-core` (`ember.ui`, `ember.app`), `tools/asset-tools`, `tools/editor` | Implemented (approved 2026-12-08; I-1371 done 2026-12-09) |
| F-063 | Editor input bindings and touch controls | 7 | `tools/editor`, `ember-core` (`ember.input`) | Implemented (approved 2026-12-09; I-1372 done 2026-12-09) |
| F-064 | Editor audio panel | 7 | `tools/editor` | Implemented 2026-12-09 (I-1373) |
| F-065 | Editor localisation tables | 7 | `tools/editor` | Deferred 2026-12-09 (expanded, approved 1A–6A; not started) |
| F-066 | Editor build and release manager | 7 | `tools/editor` | Implemented 2026-12-09 (I-1381) |
| F-068 | Editor look and feel (fonts, icons, dark and light themes, UI scale, toolbar, layout memory) | 7 | `tools/editor` | Implemented (approved 2026-12-08; I-1311 done 2026-12-08) |
| F-069 | Editor logging (session log files, error capture, keep running after a drawing error) | 7 | `tools/editor` | Implemented (approved 2026-12-08; I-1312 done 2026-12-08) |
| F-070 | Editor multiple scenes per game (scene list, new/rename/duplicate/delete, Play This Scene) | 7 | `tools/editor`, `ember-core` (`ember.app`), `tools/new-game` | Implemented (approved 2026-12-09; I-1347 done 2026-12-09) |
| F-071 | Editor play targets: docked game view, emulator and phone | 7 | `tools/editor`, `ember-devtools` | Implemented 2026-12-09 (I-1348) |
| F-067 | Per-tile collision, occlusion and navigation shapes | 7 | `ember-core` (`tilemap`, `light`), `ember-box2d`, `tools/editor` | Implemented (approved 2026-12-07; runtime slices 2026-12-07, editor slice 2026-12-08; I-1356) |
| F-072 | Level graphs: node-based level generation data (`*.graph.json`) and its evaluator (ADR-030) | 6 | `kit-procgen` (`graph`), `demo-level-graphs` | Implemented (approved 2026-12-09, decisions 1A–5A; I-1400 and I-1401 done 2026-12-09); guide 06 §8a awaits review |
| F-073 | Level files and level state: export generated levels as Tiled maps, save and restore them in play (ADR-030 4A, 6A) | 6 | `kit-procgen` (`state`), `demo-level-saves` | Implemented (decisions 1A–7A; I-1410 and I-1411 done 2026-12-09); guide 06 §8b awaits review |
| F-074 | Editor: map objects and room authoring (object tools, Room view, Room Set tab) | 7 | `tools/editor` (`map`, `levelgen`) | Implemented 2026-12-12 (I-1420, I-1421); guide 08 "Map objects", "Rooms", "Room sets" await review |
| F-075 | Editor: Level Graph tab and live preview (`StepInfo`, node canvas, Play this seed) | 7 | `tools/editor` (`levelgen`), `kit-procgen` | Implemented 2026-12-12 (I-1430 `StepInfo`, Level Graph tab; I-1431 preview, `StepSetup`, `DevLevel`, Play this seed, demo-graph-preview); guide 08 "Level graphs" and 06-procgen section 7 await review |
| F-076 | Editor: Bake to Map, Bake to Room, pinned edits (`*.level.json`) | 7 | `tools/editor` (`levelgen`), `kit-procgen` (`state`, `rooms`), `demo-bake` | Implemented 2026-12-13 (I-1440 Bake to Map; I-1442 `connectors` step, room header, Bake to Room; I-1444 `PinnedLevel`, pinned levels in a Map tab); guide 08 "Baking" and "Pinned levels" and 06-procgen await review |
| F-077 | Room-based levels at run time: seamless `terrain`, `markers`, generated rooms, several tilesets | 6 | `kit-procgen`, `demo-room-terrain`, `tools/editor` (Room Set tab) | Implemented 2026-12-13 (I-1450, I-1451); guide 06-procgen "Seamless rooms" awaits review |
| F-078 | Large procedural worlds: `subgraph` regions, 256 x 256 measured, snapshot sizes | 6 | `kit-procgen`, `demo-overworld` | Implemented 2026-12-13 (I-1460, I-1461); guide 06-procgen "Large worlds" awaits review |
| F-079 | Map worlds: Tiled `.world` files, rooms, exits, doors, room transitions, visited rooms | 6 | `ember-core` (`tilemap`), `kit-common` (`world`), `demo-map-world` | Implemented 2026-12-09 (I-1470 to I-1472); guide 06 §8c awaits review |
| F-080 | Progression: locks, keys, abilities; `rooms_world` generated worlds; `LevelWorld` | 6 | `kit-procgen` (`world`, `state`), `kit-platformer`, `kit-common`, `demo-metroidvania-gen` | Implemented 2026-12-11 (I-1480 to I-1482); guide 06 §8e awaits review |
| F-081 | Minimaps: room-cell and tile styles, exploration saves, corner minimap and full map | 6 | `kit-common` (`minimap`), `kit-procgen`, `demo-minimap` | Implemented 2026-12-11 (I-1485, I-1486); guide 06 §8d awaits review |
| F-082 | Editor: World view for `.world` files (arrange, exits and gating, checks, minimap preview) | 7 | `tools/editor` (`levelgen`, `map`), `kit-procgen` (`StepRegistry` profiles), `demo-world-view` | Implemented 2026-12-13 (I-1441); guide 08 "Worlds" and 06-procgen await review |

Not yet written (Phase 6 candidates): gamepad details (in F-005), Spine adapter details (in F-007, ADR-021).

File names are kept from revision 1 for continuity: `F-006-PHYSICS.md` now specifies kinematic collision, `F-014-PARTICLES-DEBUG.md` covers the debug overlay and the particle wrapper, and `F-018-EDITOR.md` specifies the in-game dev tools, which remain alongside the standalone editor in F-041. Revision 1 versions are in `../old-files/specs/`.
