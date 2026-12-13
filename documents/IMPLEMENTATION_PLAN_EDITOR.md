# Ember2D Editor — Implementation Plan

**Status:** The developer approved phased implementation on 2026-12-06, with the existing
in-game developer tools retained. Phase A documentation is complete; its standalone-host spike
remains in progress before the editor shell proceeds.

## 1. Recommendation

Make the editor a first-class, top-level Ember2D workbench built on the existing framework,
runtime systems and tools—not a replacement for them. Build a standalone, desktop-only
authoring application in a tools layer. Use a libGDX desktop viewport with Dear ImGui panels,
reusing the existing desktop/devtools integration where it fits. Keep the editor and its
dependencies out of `ember-core`, games, Android builds and release runtimes. Continue to use
Ember2D's existing runtime formats and APIs rather than creating a parallel engine or a
proprietary level format.

The existing in-game `ember-devtools` remain a supported, separate live-debugging workflow.
Keep its F1 panels, inspector, event/metrics views, hot reload and runtime controls; do not
remove, replace or require the standalone editor to run them. The editor should complement
them by opening projects, authoring content, launching a dev build and making the existing
in-game tools available during play. Tiled, Aseprite, Inky, the libGDX particle editor and the
existing Gradle/CLI tools also remain valid workflows and should be integrated where useful,
not forcibly replaced.

Deliver this in small, usable releases: first project open/create, asset browsing, an ECS-aware
scene workflow, preview and reliable saving; then the requested authoring tools; finally guided
build and release management. New framework work should be prioritized by what the editor and
its demo fixtures need, adding only the runtime APIs required to support those workflows. The
editor should invoke and report existing Gradle tasks rather than reimplement packaging.

This changes the current decision in [ADR-009](adr/ADR-009-TOOLING.md) and the non-goal in
[VISION.md](VISION.md). Those decisions must be explicitly reviewed and amended before
implementation.

## Execution status

- **Phase A documentation:** complete — ADR-027, F-041 and the architecture, tooling, test and
  roadmap references are aligned. I-1300 is complete.
- **Phase A host spike:** S-07 complete. The `tools/editor` LWJGL3/ImGui host starts and shuts
  down cleanly; a separate platformer dev game ran beside it, and F1 opened and hid its existing
  devtools.
- **Phase B shell:** I-1310 complete. The app has a File/View/Help menu, system UI font with
  DPI-aware scaling, and dockable Workspace, Scene, Inspector, Task Output and Problems panels
  that resize with the main viewport. Project and task workflows remain I-1320.
- **Workspace management:** I-1320 complete. Versioned recents, repository validation, generated
  game discovery, project creation through `newGame`, and a direct Gradle-wrapper task runner with
  bounded output/cancellation are implemented. The repository-root `run-editor.bat` launcher is
  available on Windows. UI testing exposed that generated games such as `my-game` were omitted
  because discovery and run validation only accepted `demo-*` names; both now accept valid game
  names. After restarting and opening the persisted repository, the editor displayed `my-game`
  alongside the 10 demos. The user also exercised editor shutdown during an active child task; its
  final process state was not reported.
- **Audit:** the editor is isolated in `tools/editor`, and no existing in-game devtools code was
  changed. `:tools:editor:classes`, `:tools:editor:run`, `:demos:demo-platformer:desktop:verifyReleaseClasspath`
  and `:ember-android:assembleRelease` pass. The Android release runtime and desktop demo release
  runtime contain no ImGui dependency. The game log recorded `Dev tools ready`, `Shut down` and
  `Exited`; the editor run task also completed successfully after its window closed.
  `:tools:editor:test` passes 9 tests, including workspace round-trip/corruption handling and
  recent removal, project-root validation/game discovery, and direct argument construction
  without shell interpolation. `verifyModuleDependencies` passes with the editor limited to
  desktop and build-tool dependencies. The IDE launch task could not resolve its bare
  `gradlew.bat` command; the repository-root `run-editor.bat` successfully launched the current
  build. A visual smoke check confirmed readable Segoe UI text and docked panels filling the
  maximized work area. Opening the repository and launching a demo through the editor succeeded;
  final task state was not observed in the UI. After the generated-game fix, reopening the saved
  repository displayed `my-game` in the UI. `:tools:editor:test` passes 10 tests, including
  generated-game discovery and run eligibility; `verifyModuleDependencies` passes for 64 projects.
  Active-child shutdown was exercised by the user, but the child's final process state was not
  reported.

## 2. Existing system

The framework already has useful editor foundations, but not an integrated authoring application:

| Area | Existing foundation | Current gap |
| --- | --- | --- |
| Runtime inspection | `ember-devtools` has ImGui panels, live component inspection, hot reload status and “Copy as prefab JSON” (F-018). | It attaches to a running game; it remains the in-game debugger, while project/content authoring is added by the standalone editor. |
| Tilemaps | Tiled TMX/TMJ loading, rendering, collision, object placement and generated prefab types (F-009). Render layers support parallax. | Map and tileset authoring currently happens in Tiled; no in-framework paint or autotile workflow. |
| Prefabs/scenes | Versioned JSON prefabs, component registry, Tiled overrides and scene sidecar data (F-010). | No dedicated form editor or visual scene-composition workflow. |
| Animation | Runtime clips, Aseprite import and animation state machines (F-007); `makeClips` generates clip sets (F-028). | No timeline, clip preview or state-machine authoring view. |
| Materials/effects | Sprite and tile-layer materials and render passes/post-processing exist (F-026, F-034, F-035). | No material/shader editor, parameter preview or shader diagnostics workflow. |
| Lighting | 2D lights, occluders, shadows, normal maps and diagnostics are implemented (F-031). | No visual light/occluder authoring or per-scene lighting preview controls. |
| Particles | `ember.particles` wraps libGDX `ParticleEffect`/`.p` and pools effects (F-014). | Effects are authored externally; no Ember2D particle authoring UI. |
| UI | Runtime UI uses Scene2D, `Skin`, and Ember2D widgets (F-012). | Layouts and screens are assembled in code; no UI designer or serialized layout contract. |
| Input/audio/localisation | Input actions, touch controls, audio playback/settings and localisation data have runtime foundations (F-005, F-011, F-022, F-025). | No integrated binding/touch-layout editor, audio preview/mixer view or translation workflow. |
| Project creation | `tools/new-game` provides `newGame` templates for games under this repository (F-027). | It does not manage arbitrary projects outside the repository or provide a workspace UI. |
| Asset utilities | `tools/asset-tools` generates manifests and animation clips (F-028); `tiledTypes` generates Tiled custom types. | These are command-line/Gradle workflows, not a unified asset browser or authoring workspace; atlas packing is still external. |
| Builds and releases | Gradle tasks create desktop packages and Android APK/AAB; versions and signing are build-configured (F-020). | There is no project-level release dashboard, build history or guided release checklist. Publishing is not automated. |

These are documented foundations and current repository components, not a claim that every
platform or release workflow has been validated for an editor.

## 3. Product goals and boundaries

### Goals

- Create, open, switch and validate Ember2D projects from a workspace view.
- Author and preview scenes, parallax layers, prefabs, tilemaps/autotile rules, animation,
  materials/shaders, lighting, particle effects, Scene2D UI layouts, input bindings and touch
  controls.
- Browse and validate assets, including material/shader dependencies, atlas inputs, audio and
  localisation content.
- Give developers a familiar scene-tree, inspector, asset-browser, viewport and play/pause/step
  workflow while representing Ember2D's actual ECS rather than pretending it is a
  GameObject/Node inheritance tree.
- Keep saved project content versioned, human-readable, diffable and loadable by the runtime.
- Provide undo/redo for editor-authored changes, clear validation errors, autosave/recovery, and
  safe handling of external tools and build processes.
- Make ECS structure and system execution order visible during authoring and preview.
- Run existing tests, desktop packaging and Android release tasks with visible progress and
  actionable output.
- Keep authoring tools desktop-only and optional; games remain buildable without the editor.

### Boundaries

- No new runtime dependency on editor UI, desktop backends, filesystem APIs or editor services.
- Do not remove or fold away `ember-devtools`; it remains independently usable in desktop
  development runs, and its release/Android exclusion guarantees remain in force.
- Do not force users to switch from Tiled or existing CLI/Gradle workflows when those tools
  already serve the task. The editor is an umbrella workbench and integration point.
- No replacement for libGDX, Tiled's map format, Scene2D, the `.p` particle format or Gradle
  packaging.
- No visual scripting, general-purpose game engine features, or Android editor.
- Initial release management is local build, validation and artifact organization. Store uploads,
  code signing/notarization and automated public releases are later work, not assumed.

## 4. Proposed architecture

- Add a desktop-only application under `tools/editor/` (exact Gradle project wiring to be decided).
- Use Java 17 and the repository's existing Gradle conventions and registered dependencies.
- Host the editor UI and game preview in one desktop application/window. First run a time-boxed
  integration spike: the existing `DevTools.wrap(EmberGame)` is for an already-running game and
  may not be a suitable editor host as-is.
- Reuse `ember-core` for preview/runtime behavior and existing content readers. Reuse or extract
  only the small ImGui, input-routing and inspection pieces that are genuinely shared; do not make
  runtime modules depend on editor code.
- Keep `ember-devtools` as the in-game, live-runtime toolset. The standalone editor may launch a
  dev build with devtools enabled and may coordinate with it through an explicitly designed
  integration, but neither application is a prerequisite for the other. Do not duplicate or
  regress existing F-018 panels as a side effect of editor work.
- Use a workspace/project service for project discovery, validation, recent projects and task
  execution. Keep project files on disk authoritative; the editor's index/cache is disposable.
- Use a dockable layout with scene/asset navigation, a central viewport, an inspector and a
  bottom diagnostics/task area. Support searchable commands and familiar keyboard shortcuts.
- Separate authoring state from runtime preview. Unsaved authored changes are explicit; play,
  pause, single-step and stop must not silently write runtime mutations back to source assets.
- Build scene and ECS views from real scene/world/component/system metadata. Do not invent
  parent-child transform semantics or system dependencies that Ember2D does not define.
- Use atomic writes, versioned schemas, backups/recovery for unsaved work, and visible errors.
  Never silently rewrite unknown fields or discard content after a parse/validation failure.
- Run Gradle tasks as child processes with explicit project roots, captured output, cancellation
  where safe, and no shell-string interpolation of project-controlled values. Do not store
  signing credentials in project files or editor logs.
- Keep new editor formats small and documented. Prefer existing runtime formats; any required new
  format must have a runtime loader, migration policy and tests before the editor depends on it.

### Project dependency modes

Project creation outside the Ember2D checkout is a change from F-027's current scope. Resolve how
generated projects consume Ember2D before broadening that tool:

1. **Repository-linked development:** project uses a local Ember2D checkout via Gradle composite
   build or equivalent. Useful for framework development, but not a self-contained consumer
   project.
2. **Published artifacts:** project depends on versioned Ember2D artifacts. Requires an approved
   publication/repository strategy, version policy and compatibility support.

Do not silently copy engine source into new projects. The editor may support repository-linked
projects first; independent projects should wait for an explicit distribution decision.

### ECS-oriented authoring UX

Borrow useful familiarity from Unity/Godot without copying their object model:

- **Scene/World panel:** show the current scene's entities in a searchable, sortable list. Group
  by real metadata such as Tiled layer, tag or prefab when available. Entity IDs, names, tags and
  components remain discoverable. Show a parent/child tree only if an explicit relationship
  component/API exists; otherwise keep the view flat or use non-semantic groups.
- **Inspector:** select an entity and add/remove registered components, edit supported fields,
  see validation messages, and distinguish prefab defaults, map overrides and runtime-only
  values. Reuse component-registry metadata and existing devtools inspection where appropriate.
- **System Pipeline panel:** show systems in their registered execution order, in lanes for
  `input`, `fixed`, `update`, `late` and `render`; show each system's phase and declared family
  (required/excluded components) where exposed. A selection can show which entities match that
  family. Do not permit drag-reordering or imply dependency edges unless the runtime gains an
  approved data-driven ordering contract.
- **Runtime view:** show the running scene/world, current phase and relevant debug overlays; allow
  play, pause, one-step and stop. Edits made during runtime are temporary unless an explicit,
  validated apply/save action supports that field.
- **Prefab workflow:** make “create prefab from selected entity” and “apply/revert instance
  overrides” visible, while preserving the existing prefab/Tiled data model.

This is a visualization and authoring layer over Ember2D's ECS, not a new ECS implementation.
The early spike must confirm the minimum read-only metadata required for the pipeline panel
without adding cost to ordinary runtime builds.

## 5. Delivery phases

Each phase ends with a reviewable, usable increment. Task IDs and spec numbers are assigned after
approval; do not treat this proposal as a substitute for Ready feature specs or developer sign-off.

**Editor-first milestones:** deliver an Editor Alpha after Phase B plus the minimum of Phase C:
open an existing demo or create a blank project, browse assets, inspect a scene's entities and
components, preview/run the project, and save safely. Do not wait for all authoring tools before
shipping that vertical slice. Complete the scene/ECS workflow next, then tilemap/prefab and
specialist content tools, and finally release management.

### Phase A — Approve the product and de-risk the host

1. Amend ADR-009 to supersede its “no standalone editor” decision with the approved additive
   workbench direction. Preserve the in-game devtools, Tiled, external art tools and CLI workflows.
2. Decide project dependency mode, first supported desktop OS, and what “maintain releases” means
   for the first editor release.
3. Spike a desktop editor window with an Ember2D scene preview, ImGui panels, keyboard/mouse
   capture, resize/high-DPI behavior and clean disposal. Verify the editor can load a demo without
   changing the game's runtime dependencies.
4. Define the project file/schema policy, UI-layout representation, material/shader editing
   limits, and how editor changes map to Tiled and existing runtime formats.
5. Decide how the ECS pipeline panel obtains phase/order/family information without introducing
   runtime overhead or unsupported system-order mutation.
6. Update ADR-009, `VISION.md`, `ROADMAP.md`, F-018 and the affected feature specs; add editor
   feature specs with acceptance criteria and API/data sketches.

**Gate:** approved architecture and file-format decisions; a measured, disposable host spike with
no runtime dependency leakage.

### Phase B — Editor shell and project/workspace management

- Create a workspace/project browser: recent projects, open existing project, create from a
  template, rename display metadata, remove from recents, and reveal/open project folders.
- Expand the F-027 generator only after the dependency mode is decided. Validate inputs and
  destinations before writing; report all validation failures; never overwrite an existing
  project silently.
- Detect required tools/JDK/Android SDK and show project/build health. Provide project settings
  for package, display name, virtual resolution, asset roots and target platforms where supported.
- Add an asset browser with filtering, file-type previews where practical, import/copy behavior,
  and access to existing manifest/clip/Tiled-type generation tasks.
- Add task output, diagnostics, cancellation rules and a clear “open in external tool” action.
- Establish the dockable layout, command search, keyboard shortcuts, window/layout persistence,
  status bar, unsaved-change indicator and error/notification model.
- Add a project-health view for missing assets, invalid schemas, unsupported features and build
  prerequisites.

- **I-1311 (spec F-068 Implemented; done 2026-12-08):** look and feel —
  bundled UI and monospace fonts, icons, dark and light themes, UI scale, toolbar, layout memory.
- **I-1312 (spec F-069 Implemented; done 2026-12-08):** session log files
  under `~/.ember2d/editor/logs/`, error capture with stack traces, keep running after a drawing error.
  Both come before I-1362 (next in the Phase F order).

**Gate:** create and reopen a project, build/run its blank template, and recover cleanly from
invalid metadata or a failed Gradle task.

### Phase C — Scene, ECS and parallax workflow

- Define a versioned scene manifest that composes existing content: map, scene-sidecar settings,
  asset groups, render layers, camera bounds, parallax factors, music, UI layout and explicitly
  registered systems/options.
- Provide scene/entity navigation (a tree only where relationships are explicit), selection,
  property inspector, scene preview, play/stop and reload workflow.
- Support creating/editing parallax layer entries and previewing their relative camera movement.
- **I-1330 (implementation complete; manual smoke pending):** offline ECS scene document and
  editable flat entity/component panels, as specified by F-042. Eight focused tests and the full
  18-test editor suite pass. Do not imply parent/child relationships.
- **I-1331 (code and automated checks complete; manual desktop smoke pending):** confirmed
  close/discard and saved-scene deletion, plus safe deletion of `newGame`-generated projects to
  the Recycle Bin. Preserve unmarked projects and unrelated `settings.gradle` entries (F-043).
  The 26-test editor suite, module-dependency check, Android release build and game release
  classpath check pass.
- **I-1332 (code and automated checks complete; manual desktop smoke pending):** reorganize the shell to the approved workbench
  layout (World panel, File/Scene menus and shortcuts, tabbed Task Output/Problems, games table,
  status bar) and guard every exit path against discarding unsaved scene edits (F-044).
- **I-1340 (implemented 2026-12-07; F-045):** first Phase C slice — the runtime loads the scene the
  editor saves (`scene` manifest type, `ember.data.SceneSpawner`); scene files live in the game's
  assets; built-in demos are read-only in the editor (F-045). Decided 2026-12-07: runtime loading
  first; scene files in game assets for generated games only.
- **I-1341 (done 2026-12-07; F-046):** scene settings — map, camera start/zoom/
  bounds and music in the scene file, applied by `ember.scene.SceneLoader`; editor Scene Settings
  with manifest-driven combos and a read-only map-layer/parallax view (parallax stays in Tiled).
  Chosen 2026-12-07 over undo/redo, play-from-editor and typed component fields.
- **I-1342 (done 2026-12-07; F-047):** play from editor — Play (`F5`) saves and runs the
  open game, Stop (`Shift+F5`), saving while playing restarts the running scene (dev hot reload);
  the blank template loads `scene.main`. Chosen 2026-12-07 over undo/redo, typed component fields
  and a parallax preview.
- **I-1343 (done 2026-12-07; F-048):** undo/redo — a bounded 100-step history of scene
  edits (entities, Inspector, components, Scene Settings), typing merged per field, undo back to the
  saved state clears "unsaved"; round-trip guarantee (component payloads kept, unknown keys rejected,
  never dropped) tested. Chosen 2026-12-07 as the next Phase C gate item.
- **I-1335 (spec F-052 Ready, approved 2026-12-07):** read-only `World.systems(out)` and
  `Family.required/excluded(out)`; a System Pipeline panel fed over the editor–game link (needs
  I-1346).
- **I-1344 (done 2026-12-07; F-049):** typed component fields — `ComponentSchema` dev tool and a
  `:demos:<game>:core:componentSchema` task injected by the root build (setup class from the game's
  `tiledTypes` task, else the one `ComponentSetup` in its sources); typed Inspector widgets with
  greyed defaults (prefab values for prefab entities), per-field undo, unknown fields in Problems,
  raw JSON fallback; the schema rebuilds on open when missing or stale, and on Refresh schema.
- **I-1345 (done 2026-12-07; F-050):** Scene View — map (real `TileMapRenderer`; parallax layers
  shifted to where the game camera puts them) and engine-component sprites/texts in a FrameBuffer;
  pan/zoom, frame/bounds/grid/marker overlays, click to select, drag to move (one undo step, `Ctrl`
  snaps); assets through the new public `FolderAssets`; resolution from the game's sources, editable
  and remembered per game.
- **I-1347 (done 2026-12-09; F-070, decisions 1A–6A):** multiple scene files per game — a Scene
  combo in the Scene panel and File › Open Scene (save/discard/cancel before switching),
  New/Duplicate/Rename/Delete Scene (Recycle Bin; code references listed in Problems, never edited),
  same-ID clashes in Problems, last scene per game in the workspace file, Assets › Open in World,
  `EditorMain --scene <id>`; Play This Scene (`Ctrl+F5`) via `EngineConfig.sceneForFile` and the dev
  property `ember.playScene`; new feature demo `demo-scenes`; editor guide §6a.
- **I-1348 (spec F-071, approved 2026-12-09, done 2026-12-09):** play targets — the game docked in a
  Game panel (frames streamed by the dev tools over `EMBER_EDITOR_VIEW`, input forwarded, the game
  resized to the panel, Pop out / Dock, Docked/Window toggle remembered in `play.json`); Play on
  Emulator and Play on Phone (start an AVD, boot wait, `installDebug` with `ANDROID_SERIAL`, launch,
  logcat in Task Output, Stop force-stops the app). `EditorMain --play-docked`. Guide: chapter 08
  section 14 (awaits review).
- **I-1346 (done 2026-12-07; F-051):** editor–game link — Play opens a loopback listener with a
  random token and passes `EMBER_EDITOR_LINK`; the dev tools connect back and run the editor's
  commands at the start of each frame. Pause/Resume (`F6`), Step (`F7`), time scale (0.1–4×); World ›
  Live entities; a read-only live Inspector refreshed at 10 Hz; "Apply to scene" matched by name,
  writing only changed values as one undo step.
- **Package layout (developer request, 2026-12-07; no behaviour change):** `tools/editor` moved from one
  flat package to feature packages under `dev.ember2d.editor` — `app`, `project`, `scene`, `sceneview`,
  `play` — with one-way dependencies (`app` → features → `project`); tests mirror them. Done before
  I-1354, whose classes go in `dev.ember2d.editor.map`.
- Add play/pause/step/stop and make runtime edits visibly temporary unless the editor offers an
  explicit apply action for the relevant field.
- Keep custom game behavior in registered components/systems and existing code; do not serialize
  arbitrary Java class names or rely on reflection outside `ember.data`.
- Use a bounded undo/redo command history for supported scene edits. Preserve unsupported or
  unknown scene fields when round-tripping.

**Gate:** edit a scene and parallax settings, save/reopen without data loss, run the preview, and
verify that the game runtime loads the same scene definition.

**Delivery order (developer decision, 2026-12-07):** maps, autotile and animation come first,
because they decide whether the editor is worth using for making games:
1. I-1354 (F-056, amended: New Map, New Tileset from Image, layer order, render layer and
   parallax), 2. I-1355 (F-057), 3. I-1361 (F-058). Then I-1335 (F-052), I-1351 to I-1353
(F-053 to F-055), and the rest of Phase F onwards in their listed order. F-056 and F-058 no longer
need the asset browser (F-054).

### Phase D — Prefabs and asset pipeline

- Build a schema-driven prefab editor using the component registry and its field metadata.
- Support create, duplicate, rename, edit defaults, validate, preview and save; include prefab
  version and migration diagnostics.
- Reuse the devtools component inspector and prefab serialization only where their behavior
  matches an authoring workflow. Keep Tiled instance overrides and generated custom types working.
- Provide field-level errors and distinguish editable fields from read-only/unsupported values.
- Make asset references navigable in both directions (asset to users and entity/material to
  dependencies), report missing/unused assets, and provide safe previews for textures, atlases,
  fonts, audio, maps, JSON and particle effects.
- Integrate existing manifest, clip and Tiled-type generation. Evaluate an atlas-packing
  integration as a separate task; do not implement a packer unless existing tools prove
  inadequate.
- **I-1351 (spec F-053, done 2026-12-08):** prefab editor — create/duplicate/rename/delete,
  typed fields (F-049), validation with file and field, save runs `assetManifest` and `tiledTypes`,
  rename/delete list users in scenes and maps.
- **I-1352 (spec F-054, done 2026-12-08):** asset browser, previews per type, safe import,
  Tasks menu; atlas packing evaluated only (`gdx-tools` is not registered).
- **I-1353 (spec F-055, done 2026-12-08):** reference index (used by / uses), Project Health
  panel, reference-safe asset rename (JSON users updated, maps and code reported).

**Gate:** a prefab created or edited in the editor loads in the runtime and Tiled; round-trip tests
show no lost fields; invalid component values identify the file and field.

### Phase E — Tilemap and autotile authoring

- Keep TMX/TMJ and Tiled tileset conventions as the interchange/source-of-truth formats. Do not
  introduce a competing tilemap format.
- Add a map canvas for selecting tilesets, painting/erasing, selecting regions, managing layers,
  collision properties and map metadata. Use existing `TileMap`/Tiled loaders for preview.
- Add autotile rule setup using a versioned, documented rule definition. Start with a clearly
  specified Wang/bitmask workflow; reuse the existing `kit-procgen` concepts where applicable
  rather than duplicating their runtime behavior.
- Make painting deterministic and undoable. Validate tile IDs, tileset bounds, collision settings
  and rule completeness before save/export.
- If direct Tiled-compatible writing cannot preserve the supported format safely, keep Tiled as
  the editor of record and provide a guided integration instead of a lossy partial writer.
- **I-1354 (done 2026-12-07; F-056, amended and approved 2026-12-07; first in the delivery order):**
  New Map with layer presets, New Tileset from Image, layer order / render layer / parallax with a
  Draw Order view, and the map canvas — lossless TMX/TMJ document, a
  round-trip gate (maps that cannot be written back unchanged open read-only with "Open in Tiled"),
  tile tools, layers, collision tile properties, undo; go/no-go reported after the gate.
  **Slice 1 done 2026-12-07 (model, no UI), go/no-go: GO** — every demo and fixture map passes
  the gate except `infinite.tmx` and `iso.tmx` (read-only with the right reason); CSV, base64,
  zlib and gzip round-trip. Package `dev.ember2d.editor.map` (with `io` for the lossless XML/JSON
  trees). **Slice 2 done 2026-12-07:** Map tabs (`File › Open Map`, Scene Settings "Edit map")
  drawn with the runtime `TileMapRenderer` (parallax as in the Scene View, "Parallax off" toggle),
  tools B/E/R/G/I/M with X/Y/Z brush transforms and copy/cut/paste/delete, tileset palette with
  `solid`/`oneWay`, Layers panel (editor-only eye and lock, drag to reorder, render layer combo,
  parallax presets), Draw Order view ("assumed order"), map properties with resize and anchor,
  New Map and New Tileset from Image (runs `assetManifest`), atomic save with the shared-tileset
  warning, Open in Tiled (`tiled` on PATH or a path kept in the workspace file), exit and tab-close
  guards. Built-in demo maps are read-only. `map` now also uses `sceneview` (camera, preview
  renderer, parallax match) and `project` (preview resolution).
- **I-1355 (done 2026-12-07; F-057, expanded and approved 2026-12-07; second in the delivery order):**
  autotile rule editor for F-040 `*.autotile.json` (validated by `TerrainPainter`), test pad,
  terrain brush with the runtime painter. Package `dev.ember2d.editor.autotile` (table document,
  mask rules, history, Autotile tab, New Autotile Table); in `map`, `TerrainBrush` (Terrain tool
  `T`) and `Reautotile` (Layers › Re-autotile…, bitmask table or Wang set). The tileset of each
  table is remembered in the workspace file. `map` now also uses `autotile`; `tools/editor` depends
  on `kit-procgen` (ARCHITECTURE.md rule 13).
- **I-1356 (F-067 approved 2026-12-07; runtime slices and `demo-tile-shapes` done 2026-12-07, editor slice pending):** per-tile collision, occluder and nav
  shapes. Runtime slices first (`ember-core` `TileMap.shapes()`, `Occluders.fromTileShapes`,
  `TileMap.navGrid(n)`; then `ember-box2d` `Box2dSystem.addTileShapes`); until then shapes are drawn in
  Tiled's Tile Collision Editor. The editor slice adds a Tile Shapes mode to the Map tab's tileset palette
  (rectangle, polygon, ellipse, use checkboxes, snapping) and View › Tile Shapes. Proposed order: after
  I-1361.

**Gate:** create and edit a representative map, apply autotile rules, reopen it in Tiled, load it
through Ember2D and verify tile positions, layers, animation and collision.

### Phase F — Animation and visual-effects workbench

- **Animation:** preview clips and frame timing; edit animation-state-machine states,
  transitions, conditions and parameters using the existing JSON contract. Keep `makeClips` as
  the initial import/generation path; add atlas/slicing workflow only with a tested import/export
  contract.
- **Materials/shaders:** edit registered material parameters, inspect inputs and apply presets;
  provide source editing or external-editor handoff, hot reload, compile diagnostics and a
  preview using the actual runtime renderer. Include sprite, tile-layer and post-processing
  use-cases. Begin with templates and parameter controls, not node-graph shader authoring.
- **Lighting:** place/configure supported lights and occluders, preview normal maps and shadows,
  inspect relevant budgets and surface validation/diagnostic output. Use the actual runtime
  lighting implementation.
- **Particles:** author/preview libGDX `.p` effects. Prefer embedding or invoking the existing
  particle editor if integration is supported; otherwise deliver an Ember2D preview, presets and
  parameter editing without changing the file format. Validate referenced images and runtime
  scale.
- Keep each tool scoped to the current runtime API; do not promise editing a feature whose
  serialization/runtime contract is not approved.
- **I-1361 (spec F-058 expanded and approved 2026-12-07; done 2026-12-07; third in the delivery order):** clip and ASM editors with preview and a
  simulator driven by the runtime state machine.
- **I-1362 (spec F-059 Approved 2026-12-08, options 1A–7A; done 2026-12-08, feature demo `demo-materials`):** material editor, runtime-renderer preview,
  external shader editing with compile diagnostics, templates.
- **I-1363 (spec F-060 Approved 2026-12-08, decisions 1A–6A; done 2026-12-08, feature demo `demo-lighting`):**
  lighting in the Scene View with the runtime `Lighting`, gizmos, budgets, validation; authored scene
  lighting is the scene file's `settings.lighting` block.
- **I-1364 (spec F-061 Approved 2026-12-08, decisions 1A, 2A, 3A, 4A, 5B, 6A, 7A; done 2026-12-08, feature demo `demo-particles`):** `.p` editor using libGDX's own load/save,
  preview, presets, validation.

**Gate:** authored clips, materials, lighting and particle effects preview in a demo and survive
save/reopen; runtime and editor previews agree on the rendered result; shader/asset failures are
visible and do not break ordinary game builds.

### Phase G — UI, input, audio and localisation tools

- **UI:** add a constrained visual layout editor for existing Scene2D widgets and skins. Before
  implementation, approve whether layouts are versioned data loaded by a small `ember.ui`
  adapter or emitted as Java source. Do not build a parallel widget system or silently change
  runtime behavior.
- **Input/touch:** edit action bindings, contexts and touch-control layouts using existing input
  contracts; preview touch targets and safe areas for supported screen profiles.
- **Audio:** preview sound/music assets, inspect references, and configure supported scene/music
  and volume settings without replacing the runtime audio API.
- **Localisation:** edit and compare string tables, show missing/unused keys, and preview
  translated UI/dialogue text.
- Keep the initial widget/input palette intentionally small; extend from demo use.
- **I-1371 (spec F-062, approved 2026-12-08, done 2026-12-09):** `*.ui.json` data built by
  `ember.ui.UiLayouts` (small fixed widget set, nine-patches, tabs, vertical sliders, `uiReferenceHeight`,
  the `fullscreen` action), the UI Layout tab with profile and language previews, and the feature demo
  `demo-ui-layout`. Guide: chapter 03 *Layouts from data* and chapter 08 section 11d (await review).
- **I-1372 (spec F-063, approved 2026-12-09, done 2026-12-09):** the Input tab for `input.json`:
  contexts, actions, axes, bindings by list or Listen, touch thresholds and controls, conflicts, the
  runtime's problems, and a touch preview on phone/tablet profiles with safe areas and drag to move.
  Runtime: `TouchControlsPlacement`, `InputBindings.inputNames()`/`keyName`. Feature demo `demo-input`.
  Guide: chapter 08 section 11e (awaits review).
- **I-1373 (spec F-064, approved 2026-12-09, done 2026-12-09):** the Audio panel: sound and music
  list with WAV/OGG header lengths, playback with preview category volumes, Used by (assets, scene
  music, code and data files), checks (missing, unplayable format, large sound effect, unused), a
  crossfade test with the runtime's fade, and Preview in Scene Settings › Music. No runtime change.
  Feature demo `demo-audio`. Guide: chapter 08 section 11f (awaits review).
- **I-1374 (deferred 2026-12-09; spec F-065 expanded and approved 1A–6A, no code):** string tables grid, checks, Add Language, CSV
  export/import with diff.

**Gate:** editor-authored UI, input and localisation data behave the same in a desktop preview and
an Android build; unsupported widgets/settings are reported rather than silently discarded.

### Phase H — Build and release manager

- Present supported Gradle actions: tests/validation, desktop package targets, Android debug and
  release APK/AAB tasks.
- Validate version name/code, signing configuration presence, target SDK/toolchain, generated
  keep rules and release classpath before starting packaging.
- Show build logs and failures; identify outputs and retain release artifacts with version,
  target, timestamp, checksums and any required Android R8 mapping file.
- Keep credentials outside project files and logs; use Gradle properties/environment or the
  platform's secure credential store. Never generate or upload a signing key on the user's behalf.
- Provide a release checklist and artifact directory/history. Store/itch/GitHub upload, code
  signing/notarization, installers and automated release publishing require separate approval and
  platform-specific follow-up specs.
- **I-1381 (spec F-066, approved 2026-12-09, done 2026-12-09; amended 2026-12-09 with build cleanup and fixes):** Build panel over the F-020 tasks,
  pre-flight checks (signing presence by key name only), `releases/<version>/<target>/` with
  `release.json` and SHA-256, R8 mapping kept, checklist, Verify and Reveal; built-in demos keep
  nothing. Guide: chapter 08 section 11g (awaits review).

**Gate:** produce and verify a local desktop package and Android release artifact using the
existing Gradle tasks; the editor reports failure accurately, keeps required mapping files, and
does not expose secrets.

### Phase I — Level generation tools (ADR-030 accepted 2026-12-09; specs F-074, F-075, F-076, F-082 Ready 2026-12-09; F-074 implemented 2026-12-12; F-075 implemented 2026-12-12; F-076 implemented 2026-12-13; F-082 implemented 2026-12-13)

The editor half of the level generation framework (gap analysis and decisions in ADR-030; run-time tasks F-072,
F-073, F-077, F-078 in `IMPLEMENTATION_PLAN.md`). Rooms stay Tiled maps, generated levels are baked to ordinary
Tiled maps, and every preview runs the game's own `kit-procgen` code, so the editor and the game give the same level
for a seed. Built-in demos: editable, never saved. Package `dev.ember2d.editor.levelgen` (plus object tools in `map`).

- **I-1420 Map objects (F-074, done 2026-12-11):** object layers in the Map tab: add, select, move and resize points
  and rectangles, class from the game's prefabs, properties typed by the component schema (F-049), object references,
  undo, written through the lossless map document (round-trip gate unchanged). Lifts "placing and editing Tiled
  objects stay in Tiled" (guide 08 §9) for points and rectangles; polygons, polylines and templates stay in Tiled.
- **I-1421 Room authoring (F-074, done 2026-12-12; Room view and New Room in `map`, Room Set tab in `levelgen`):** a Room view of a map: connector tool (rectangles on an edge with `side`), map
  properties `tags`, `weight`, `min`, `max`, `difficulty`, `empty = floor`, the `chance` layer, the `markers` layer;
  `Room.fromMap` problems in Problems; openings drawn on the canvas; a Room Set tab for `*.rooms.json` (rooms,
  overrides, counts) with a stitched preview by the runtime stitchers; New Room from a template size.
- **I-1430 Level Graph tab (F-075, done 2026-12-12; game steps listed and accepted unchecked until I-1431 loads the game's registry):** a node canvas for `*.graph.json` drawn by the editor like the
  state-machine graph (ADR-030 decision 8A): palette of node types from the game's `StepRegistry`, drag to connect,
  bypass, parameter forms from `StepInfo` (added to `kit-procgen`), the graph's declared parameters, undo, atomic save,
  Problems from `LevelGraph.parse`; New Level Graph from templates (dungeon, cave, platformer rooms, overworld) and
  Open as Graph for `*.gen.json` pipelines (`PipelineGraphs.convert`).
- **I-1431 Graph preview (F-075, done 2026-12-12; drawn with ImGui draw lists, the game's steps loaded by Build, feature demo `demo-graph-preview`):** the level drawn with the runtime map renderer for a seed (typed, New seed,
  Again), attempts and the failing node with its reason, each node's own result on click (`NodeState`), node times,
  parameter sliders; Play with this seed (the dev property passes graph ID, seed and parameters to the game).
- **I-1440, I-1442, I-1444 Bake and customise (F-076, done 2026-12-13; pinned levels edited in a Map tab on a working map, saved as a diff; feature demo `demo-bake`):** Bake to Map (a TMX in the game's `maps/` that refers to its
  TSX files, F-073's export, then `assetManifest`; it opens in a Map tab and in Tiled); Bake to Room (a graph whose
  output has a `connectors` node becomes a room map for room sets: procedurally generated rooms); pinned edits
  (`*.level.json`: graph, seed, parameters and the designer's changes in F-073's change format, applied after
  generation, editable on the canvas) if ADR-030 decision 5A is approved.
- **I-1441 World view (F-082, done 2026-12-13; ADR-030 amendment 1, accepted 2026-12-09; settings in the game's `editor-settings.json`; feature demo `demo-world-view`):** a tab for Tiled `.world` files: rooms
  on a screen-cell grid drawn by the runtime map renderer, drag to move (snapped), New Room in an empty cell, exits
  and `requires` gating drawn, the progression check's problems, a minimap preview with the game's own `minimap`
  code; Open in Tiled.

**Gate:** author a room set by hand and with Bake to Room, assemble a level in the Level Graph tab, preview it for
several seeds, bake one to a map, edit it in the Map tab and in Tiled, and load the same level in the game (checksum
and spawned objects equal to the preview). Guide chapter `08-editor.md` gains sections for map objects, rooms, level
graphs and baking (developer review required).

## 6. Cross-cutting quality requirements

- Editor failures are visible and actionable; malformed project content is not replaced with
  success-shaped defaults.
- Writes are atomic and preserve unknown fields where possible. Backups and recovery cover
  interrupted saves and process termination.
- Undo/redo is tested for each supported editing operation; save/reopen and external-tool
  round-trips are part of acceptance, not optional manual checks.
- Headless tests cover project/schema validation, serialization, migrations, autotile rules,
  command history and task argument construction. Desktop integration tests cover preview,
  input capture, resource disposal and graphics resize/context behavior as applicable.
- Existing architecture tests and release-classpath checks must confirm editor-only dependencies
  never reach `ember-core`, Android, or packaged game releases.
- Visual authoring tools must preview using the same runtime code/data path as the game. A
  screenshot of a separate approximation is not sufficient acceptance evidence.
- The ECS view reflects registered entities, components, systems, phases and families; it does
  not imply inheritance, parentage or ordering dependencies not present in the model.
- All editor-created project output remains buildable on Android when the project selects Android.
- Keep guide chapters current with delivered behavior; a roadmap phase gate also needs the
  developer-reviewed guide chapter required by `ROADMAP.md`.

### Context and phase handoff

Use the repository's spec-driven workflow one approved task at a time. Avoid carrying entire
specifications, logs or source files from one phase to the next:

1. Keep this plan as the phase index; keep detailed contracts in their feature spec/ADR and code.
2. At a phase start, load the shared architecture/workflow/test constraints and only the
   feature specs, code and tests needed for the active task. Reuse established context within
   that phase; do not reread unrelated completed feature material.
3. End each phase with a compact handoff recorded in the task/PR summary or a brief status update
   here: completed task IDs, changed files, approved decisions/contracts, exact checks/results,
   unresolved risks and the next task's required reading.
4. The next phase reads that handoff plus its own required sources; it verifies current source
   files rather than treating a summary as authoritative. Keep the handoff factual and link to
   canonical docs instead of copying them.
5. If a phase changes an API, schema, decision or dependency, update the canonical spec/ADR and
   this plan's phase status before moving on. Do not infer approval from a completed phase.

## 7. Decisions required before implementation

1. Amend ADR-009 to record the approved standalone-editor direction and explicitly preserve
   `ember-devtools`, Tiled and the existing CLI workflows as complementary tools.
2. Choose repository-linked projects first, or approve a publication strategy for independent
   projects.
3. Confirm the editor's initial desktop OS(s) and whether Linux/macOS are release-one requirements.
4. Define “maintain releases”: local build/archive only, or include publishing to a named service.
5. Approve the scene-manifest and UI-layout approaches before any runtime format/API is added.
6. Confirm whether tile painting must be native in the first usable release or whether a Tiled
   integration workflow is acceptable as an intermediate milestone.
7. Approve the ECS panel's initial read-only system-order/family view and confirm no system
   reordering is required until an explicit runtime contract exists.
8. Decide the initial depth of shader authoring: source editor/handoff plus material parameters
   is recommended; a node graph is not part of the initial scope.
9. Confirm whether audio/input/localisation tools belong in the first full editor release or a
   follow-up after the scene/content workflow.

## 8. Risks and mitigations

| Risk | Mitigation |
| --- | --- |
| Editor scope becomes a general-purpose engine project. | Ship phase gates; prioritize Ember2D-specific workflows and keep the first widget/tool palettes limited. |
| A custom map/UI format fragments runtime content. | Prefer Tiled and Scene2D formats; require explicit schema approval and runtime round-trip tests for any new format. |
| ImGui/devtools code is too game-attached to host an authoring application. | Run the Phase A spike before choosing module boundaries; extract only proven shared desktop code. |
| ECS visuals imply scene-tree or execution semantics the runtime does not have. | Show real entities and system metadata; use flat/grouped entities and ordered phase lanes until a parent/order contract exists. |
| Shader, lighting and other visual previews diverge from shipped rendering. | Preview through the same runtime renderer and validate generated content in a demo/build. |
| Projects outside this repository cannot resolve Ember2D cleanly. | Decide composite-build vs published-artifact support before expanding project creation. |
| Gradle tasks or signing fail in opaque ways. | Capture structured task output and provide preflight checks; never hide the underlying build failure. |
| Editing risks corrupting project files or losing work. | Atomic writes, backups, recovery, schema validation and undo/redo tests are baseline requirements. |

## 9. Related source documents and code

- [ADR-009](adr/ADR-009-TOOLING.md), [ADR-027](adr/ADR-027-EDITOR-WORKBENCH.md), [F-018](specs/F-018-EDITOR.md), [F-041](specs/F-041-EDITOR-WORKBENCH.md), [F-027](specs/F-027-PROJECT-GENERATOR.md), [F-028](specs/F-028-ASSET-TOOLS.md)
- [F-005](specs/F-005-INPUT.md), [F-007](specs/F-007-ANIMATION.md), [F-009](specs/F-009-TILEMAP.md), [F-010](specs/F-010-SCENE-PREFAB.md), [F-011](specs/F-011-AUDIO.md), [F-012](specs/F-012-UI.md)
- [F-014](specs/F-014-PARTICLES-DEBUG.md), [F-020](specs/F-020-PACKAGING.md), [F-025](specs/F-025-LOCALISATION.md), [F-026](specs/F-026-MATERIALS.md), [F-031](specs/F-031-LIGHTING.md), [F-034](specs/F-034-POST-PROCESSING.md), [F-035](specs/F-035-SPRITE-MATERIALS.md)
- [ARCHITECTURE.md](ARCHITECTURE.md), [ROADMAP.md](ROADMAP.md), [IMPLEMENTATION_PLAN.md](IMPLEMENTATION_PLAN.md), [SPEC_DRIVEN_WORKFLOW.md](SPEC_DRIVEN_WORKFLOW.md)
- Existing implementations: `ember-devtools/`, `tools/new-game/`, `tools/asset-tools/`, `ember-core` packages `tilemap`, `data`, `render`, `scene`, `particles` and `ui`.
