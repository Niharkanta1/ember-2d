# F-046 — Scene Settings: Map, Camera and Music in Scene Files

- Status: Implemented (approved 2026-12-07; I-1341 done 2026-12-07)
- Amended 2026-12-08 (developer request): built-in `demo-*` games are **editable but never saved**. Every edit,
  undo and preview works; Save, Ctrl+S and actions that create files are off, and demo edits never prompt on
  close or exit. See the F-045 amendment. Notes below that say "read-only" for demos record the earlier rule.
- Phase: 7
- Module / package: `ember-core` / `ember.data` and new `ember.scene`; `tools/editor`
- Depends on: ADR-027, F-008, F-009, F-010, F-011 (audio), F-045
- Tasks: I-1341 (second Phase C slice; the systems list, render layers, UI layout and the editor
  preview stay in later I-134x tasks)

## Change request
- **Motivation:** F-045 made the editor's scene file a runtime asset, but it only holds entities.
  The level sidecar F-010 describes (map, camera bounds, music) is still written in each scene's
  code, so the editor cannot author a level and the Phase C gate ("edit a scene and parallax
  settings … the game runtime loads the same scene definition") is not met.
- **Requirement change:** Add an optional `settings` object to the scene file: the Tiled map to
  load, the camera start, zoom and bounds, and the music to play. A new runtime helper,
  `ember.scene.SceneLoader`, applies a scene file in one call: map, map objects, scene entities,
  camera, music. The editor gets a Scene Settings section that offers the game's manifest map and
  music IDs and shows the map's layers and their parallax factors read-only.
- **Affected specifications:** F-010 (the Draft "level sidecar" item is delivered inside the scene
  file instead of a separate `level1.scene.json` sidecar; asset group and systems stay out),
  F-045 (format gains `settings`; `SceneSpawner` validates it), F-009 (parallax stays authored in
  Tiled; the editor only displays it).
- **Impacted data and APIs:** Scene format stays `version` 1 with a new optional top-level key (see
  Data model). New public `ember.data.SceneSettings`, `SceneSpawner.settings(String)`, new package
  `ember.scene` with `SceneLoader` and `LoadedScene`. Existing scene files (only
  `demo-scene-data`'s) stay valid unchanged.
- **Risks:** a map in an asset group the scene did not load; see Error handling and Risks.
- **Tests:** headless `ember-core` tests, editor tests, a new feature demo on desktop and the
  Android emulator.
- **Rollout:** Additive. Scenes that build their level in code are unchanged.

## Goal
A level is authored in the editor: pick the map, set where the camera starts and what it may show,
pick the music. The game applies all of it, plus the entities from F-045, with one call.

## Scope
1. **Format:** optional top-level `settings` in `*.scene.json` with `map`, `camera` and `music`
   (Data model).
2. **Validation** (`ember.data.SceneSpawner`): `settings` is validated with the rest of the file;
   every problem is reported together in the same `SceneDataException`. `settings(sceneId)`
   returns the validated `SceneSettings` without spawning.
3. **Applying** (`ember.scene.SceneLoader`), in this order:
   1. `map`: `TileMap.load`, a `TileMapRenderer` attached to the given `SpriteRenderSystem`, and
      the map's objects spawned with `MapSpawner` (exactly what scenes do in code today).
   2. The scene file's entities (`SceneSpawner.spawn`).
   3. `camera`: the rig's position and zoom; bounds (`"map"` or a rectangle) set on every
      `CameraFollow` in the world whose `bounds` is unset.
   4. `music`: `Audio.playMusic(id, fade, loop)`.
   The result (`LoadedScene`) gives the map (for collision and other code), the spawned map and
   scene entities, and the resolved camera bounds (for `CameraFollow`s added later in code).
4. **Editor — Scene Settings** (in the Scene panel, for the open ECS World):
   - Map: a combo of the game's `map` manifest entries plus "(none)". Below it, the map's asset
     group with the hint to return it from `assetGroup()` when it is not `global`.
   - Map layers (read-only): each tile, object, image and group layer of the selected TMX or TMJ
     file with its parallax factors and offsets, read from the file. Parallax stays edited in
     Tiled (F-009); the panel says so.
   - Camera: "Set start position" with x, y; zoom; bounds = none / map / custom (x, y, width,
     height).
   - Music: a combo of the game's `music` manifest entries plus "(none)", fade seconds, loop.
   - Changes mark the scene dirty and are saved with it; read-only for built-in demos (F-045).
   - The editor reads the game's `core/assets/manifest.json` and map file as plain data; it loads
     no game classes.
5. **Feature demo** (demo policy): a new `demo-scene-settings` created with `newGame`. Its scene file
   sets a small Tiled map with a parallax background layer, camera bounds `"map"` and a short music
   loop; the player marker moves with the arrow keys/touch and the camera follows inside the map.

## Non-goals
- Asset group, enabled systems, render layers and UI layout in the scene file (later I-134x tasks;
  the asset group is chosen before a scene's assets load, so it stays in `Scene.assetGroup()`).
- Editing parallax, layers or tiles in the editor (Phase E; Tiled stays the map editor).
- Collision setup from the map: game-specific (`kit-*` or code) and done with `LoadedScene.map()`.
- Previewing or running the scene in the editor; hot reload of scene files; undo/redo.
- A separate sidecar file next to the map (F-010's original wording); one scene file holds both.

## User-facing behaviour
- **Game code:**
  ```java
  protected String assetGroup() { return "level1"; }          // the map's group (editor shows it)
  protected void enter(EngineContext context) {
      SpriteRenderSystem sprites = ...;  world().addSystem(sprites);
      LoadedScene level = new SceneLoader(context.assets(), context.prefabs(), context.renderer(),
              context.audio(), context.time()).load(world(), "scene.level1", sprites);
      collision.addTileGrid(level.map().collision(), 0);       // game-specific, optional
  }
  ```
- A scene file without `settings` behaves exactly as in F-045 through either class.
- Camera position unset: the rig is left where it is. Zoom unset: unchanged. Bounds unset: no
  `CameraFollow` is changed and `cameraBounds()` is null.
- Music unset: music already playing continues (scenes that share a track do not restart it).
- **Editor:** the Scene panel shows Scene Settings under the scene summary; combos list manifest IDs
  of the right type; an ID in the file that is no longer in the manifest is shown as
  "missing: <id>" and kept until changed.

## API sketch
```java
package dev.ember2d.data;

/** The validated `settings` of a scene file (F-046); every part is optional (null = not set). */
@PublicApi public final class SceneSettings {
    public String map();                 // manifest ID of a map, or null
    public Vector2 cameraPosition();     // copy, or null
    public Float cameraZoom();           // or null
    public boolean cameraBoundsFromMap();
    public Rectangle cameraBounds();     // custom rectangle copy, or null
    public String music();               // manifest ID of music, or null
    public float musicFade();            // seconds, default 0
    public boolean musicLoop();          // default true
}

@PublicApi public final class SceneSpawner {          // F-045, extended
    public SceneSettings settings(String sceneId);    // validates the whole file; spawns nothing
    public IntArray spawn(World world, String sceneId); // unchanged; now also validates settings
}
```
```java
package dev.ember2d.scene;   // new; ARCHITECTURE rule 4: may use any ember-core package except app

/** Applies a scene file: map, map objects, entities, camera, music (F-046). */
@PublicApi public final class SceneLoader {
    public SceneLoader(Assets assets, PrefabLibrary prefabs, Renderer renderer, Audio audio, Time time);
    public LoadedScene load(World world, String sceneId, SpriteRenderSystem sprites);
}

@PublicApi public final class LoadedScene {
    public SceneSettings settings();
    public TileMap map();             // null without a map
    public IntArray mapEntities();    // spawned from the map's objects (empty without a map)
    public IntArray entities();       // spawned from the scene file, in file order
    public Rectangle cameraBounds();  // resolved ("map" → the map's bounds), or null
}
```
Editor (tool-internal): `EcsSceneDocument` gains a `SceneSettingsDocument settings` (null when
unset); a `GameManifest` reader lists `(id, type, group, path)` from `manifest.json`; a `MapLayers`
reader lists `(name, kind, parallaxX, parallaxY, offsetX, offsetY)` from TMX (XML) or TMJ (JSON).

## Data model
```json
{
  "version": 1,
  "settings": {
    "map": "map.level1",
    "camera": { "position": [10, 6], "zoom": 1, "bounds": "map" },
    "music": { "id": "music.theme", "fade": 1.5, "loop": true }
  },
  "entities": [ ... as F-045 ... ]
}
```
- `settings` (optional object): keys `map`, `camera`, `music`; others are errors.
- `map`: non-blank string, a manifest ID.
- `camera` (optional object): `position` (`[x, y]` or `{x, y}`), `zoom` (number > 0), `bounds`
  (`"map"` — requires `map` — or `[x, y, width, height]` with width and height > 0); others are errors.
- `music` (optional object): `id` (required non-blank manifest ID), `fade` (number ≥ 0, default 0),
  `loop` (boolean, default true); others are errors.
- **Version stays 1.** `settings` is a new optional key; the only scene file in the repository
  stays valid. Files with `settings` are rejected by the F-045 reader (unknown key) — acceptable
  because no Ember2D release has shipped that reader.
- The editor writes `settings` only when something is set, after `version` and before `entities`.

## Dependencies
- New package `ember.scene` depends on `data`, `tilemap`, `camera`, `audio`, `render`, `ecs`,
  `assets`, `core` (allowed by ARCHITECTURE rule 4). No package depends on it except `ember.app`
  (not needed in this task). The package-rule tests are updated if they enumerate packages.
- `ember.data` gains `com.badlogic.gdx.math` types only (already used). No new libraries.
- Editor: libGDX `XmlReader`/`JsonReader` (already on its classpath) for TMX/TMJ; no game classes.

## Lifecycle/resource ownership
- `SceneLoader` is stateless beyond its collaborators. The `TileMap` comes from `Assets` (owned by
  the asset group); the `TileMapRenderer` is owned by the `SpriteRenderSystem` it is attached to,
  as today. Entities belong to the world. Music is owned by `Audio`.
- `LoadedScene` holds references only; nothing in it needs disposing.

## Error handling
- Settings problems join the same `SceneDataException` as entity problems (file and key named):
  unknown keys, wrong types, `zoom` ≤ 0, bad rectangle, `bounds: "map"` without `map`, unknown map
  or music ID (not in the manifest).
- Map in the manifest but its group not loaded: `SceneLoader.load` throws
  `IllegalStateException("Map map.level1 is not loaded: return its asset group \"level1\" from
  assetGroup()")` before anything is spawned. (`Assets.isLoaded`; the group name comes from the
  map's manifest entry when available, otherwise the message omits it.)
- Map loading errors (`TileMap.load`) and `MapSpawner` problems propagate unchanged, before scene
  entities are spawned.
- Editor: a missing or unreadable manifest/map file shows a Problems entry and empty combos/layer
  list; the scene file is still editable and saved unchanged for those keys.

## Performance considerations
- One extra validation pass over a small object; map loading costs as today. No per-frame cost.
- Android: no reflection added; no new assets formats.

## Worked example
1. In the editor, for a generated game: choose Map `map.level1` (the panel shows its group
   `level1` and its layers, e.g. `sky` with parallax 0.3, 1), Camera bounds "map", Music
   `music.theme` with fade 1.5, then save. (`demo-scene-settings` is a built-in demo, so its file
   is written by hand in the same format, as in F-045.)
2. The scene file gets the `settings` block shown above; the game's scene code calls
   `SceneLoader.load(...)`; the map draws with its parallax background, the music fades in, the
   camera follows the player and stops at the map's edges.

## Acceptance criteria
- A scene file's map, camera and music settings are applied by `SceneLoader` in the order above;
  scene files without `settings` behave as in F-045.
- Invalid settings fail with one `SceneDataException` together with entity problems; nothing is
  spawned and no map is loaded.
- A map whose group is not loaded fails with the message naming the group, before any spawn.
- The editor lists the game's map and music IDs, shows the selected map's layers with parallax
  factors read-only, saves the settings and reopens them unchanged; built-in demos stay read-only.
- `demo-scene-settings` runs on desktop and the Android emulator (minified release): map with
  parallax background, camera bounded by the map, music playing.
- `verifyModuleDependencies`, package-rule tests and `:ember-android:assembleRelease` pass.

## Tests
- `ember-core` (headless): `SceneSettingsTest` / additions to `SceneSpawnerTest` — every settings
  form and default, every error, settings and entity errors reported together, `settings()` spawns
  nothing. `SceneLoaderTest` with fakes (assets, audio, renderer rig): order of map spawn and scene
  spawn, camera position/zoom, bounds `"map"` and custom applied only to unset `CameraFollow`s,
  music called with id/fade/loop, no music call when unset, unloaded map group message. (Map
  loading uses a small TMX test fixture if `TileMap` can be built headless; otherwise the map path
  is covered by the demo's smoke test and the desktop/emulator runs — decided during
  implementation and reported.)
- `tools/editor`: settings round-trip in the store (all fields, absent block not written), manifest
  reader (types, groups, missing file), map-layer reader for TMX and TMJ parallax/offset defaults.
- `demo-scene-settings`: headless smoke test of its scene file (settings and entities validate,
  map/music IDs in its manifest) plus the architecture test.
- Checks: `:ember-core:test`, `:tools:editor:test`, the demo's tests and `verifyReleaseClasspath`,
  `verifyModuleDependencies`, `:ember-android:assembleRelease`, the demo's Android release build;
  manual desktop and emulator runs.

## Risks/open questions
- **Asset group stays in code.** The editor shows the map's group and the exact `assetGroup()`
  line; a scene that forgets it gets the clear error above. Putting the group in the file needs a
  pre-load read of the scene file and is left for the systems/asset-group slice.
- **Scene format version:** kept at 1 (see Data model). If you prefer a strict bump to version 2
  with a 1 → 2 migration, say so before approval.
- **Demo assets:** the demo needs a small tileset image and a music loop. Plan: generate both with a
  script under `assets-src/demo-scene-settings/` (as `demo-platformer` does for sounds), credited in
  `ART-CREDITS.txt`; no third-party assets.
- **New demo vs extending `demo-scene-data`:** the demo policy says new features get their own demo,
  so this adds `demo-scene-settings`.
- **Guide:** the scene-settings workflow goes into the G-8 editor guide chapter with F-045 (drafted 2026-12-07 in `guide/08-editor.md`).

## Implementation notes (I-1341)
- `ember-core`: `SceneSettings` (`@PublicApi`, immutable, copies on read) and
  `SceneSpawner.settings(sceneId)` in `ember.data`. Settings and entities are read and validated
  together, so one `SceneDataException` lists every problem in the file. The format version stays 1.
- New package `ember.scene` (tier 5): `SceneLoader(assets, prefabs, renderer, audio, time)` and
  `LoadedScene` (settings, map, map entities, scene entities, camera bounds). Order: validate →
  map group check → `TileMap.load` + `MapSpawner` → `SceneSpawner.spawn` → `TileMapRenderer`
  attached to the given `SpriteRenderSystem` → camera position/zoom → bounds on every `CameraFollow`
  whose `bounds` is null → `playMusic(id, fade, loop)`.
- `SceneLoaderTest` loads the real `assets-test/maps/test-map.tmx` headless (via `HeadlessGdx` and
  `RenderTestKit`), so the map path is covered by unit tests, not only by the demo.
- `tools/editor`: `SceneSettingsDocument` (part of `EcsSceneDocument`) is read and written by
  `EcsSceneDocumentStore`. The `settings` block is left out when empty, and defaults (fade 0,
  loop true) are not written. `GameManifest` reads the game's `manifest.json` (ID, type, first
  group). `MapLayers` reads TMX/TMJ layers, including groups, with their effective parallax. The
  Scene panel's Scene Settings section has:
  - map and music combos built from the manifest;
  - the map's asset group with the exact `assetGroup()` hint;
  - a read-only layer/parallax table;
  - camera start, zoom and bounds (none, map or custom).

  Problems lists "Scene Settings: …" for bounds "map" without a map.
- `demo-scene-settings` (created with `newGame`, blank template). `assets-src/demo-scene-settings/make_assets.py`
  generates the tileset, the sky image, `level1.tmx` and the music loop:
  - `level1.tmx` is 64×14 tiles: a sky image layer at parallax 0.15, hills at 0.5, ground, and two
    `flag` prefab objects;
  - the music loop is `theme.wav`.

  `scenes/main.scene.json` sets the map, camera start (10, 7), bounds `"map"` and music with a
  1.5 s fade, plus the Player prefab and a Sign. `MainScene` returns `"level1"` from `assetGroup()`
  and creates the camera's `CameraFollow` before `SceneLoader.load`, so the map bounds are applied
  to it; `WalkerSystem` moves the player with the `move` axis, and the touch joystick drives it on
  Android.

### Deviations
- **Unloaded-map message names the map, not the group.** The `Assets` API has no ID → group
  lookup, so the message is "Map `<id>` of scene `<scene>` is not loaded: return its asset group
  from assetGroup() (the editor's Scene Settings shows it)". The editor shows the group itself.
- **Demo scene written by hand.** As in F-045, `demo-*` games are read-only in the editor, so
  `main.scene.json` was written by hand in the runtime format. The editor was checked on the demo
  in read-only mode: map combo, group hint, layer/parallax table, camera and music values.
- **Settings tests live in `SceneSpawnerTest`** (no separate `SceneSettingsTest`), as the spec
  allowed.
