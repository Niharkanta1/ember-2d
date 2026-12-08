# F-060 — Editor Lighting Placement and Preview

- Status: Implemented (approved 2026-12-08, decisions 1A–6A; I-1363 done 2026-12-08)
- Phase: 7 (editor Phase F)
- Module / package: `tools/editor` — new `dev.ember2d.editor.lighting`; `sceneview` (the Lighting
  toggle and gizmos), `app` (panel, menus, Add buttons), `scene` (Scene Settings lighting block);
  with decision 1, a small public addition in `ember-core` `dev.ember2d.data` / `dev.ember2d.light`;
  a new feature demo `demos/demo-lighting` (decision 5)
- Depends on: ADR-027, F-031 (lighting: `Light`, `LightOccluder`, `Lighting`, normal maps), F-046
  (Scene Settings, decision 1), F-049 (typed fields), F-050 (Scene View), F-048 (undo), F-068 (theme),
  F-069 (log)
- Tasks: I-1363 (third Phase F slice)

## Change request
- **Motivation:** The Phase F plan asks to "place/configure supported lights and occluders, preview
  normal maps and shadows, inspect relevant budgets and surface validation/diagnostic output",
  using "the actual runtime lighting implementation". Lights are scene entities with `Light` and
  `LightOccluder` components. Today they are placed by typing numbers, and seen only in the game.
- **Requirement change:**
  1. The **Scene View** (F-050) gets a **Lighting** toggle. It renders the scene through the
     runtime `Lighting` pass, with ambient light, point, spot and directional lights, shadows from
     occluders, and normal maps per texture as the runtime attaches them.
  2. **Gizmos:**
     - point light: radius circle;
     - spot light: cone with inner and outer angle;
     - occluders: their shapes.
     - Dragging a handle edits `radius` or the angles as undoable edits (merge key per field).
  3. **Add Light / Add Occluder** buttons create an entity at the view centre with the component
     and its defaults.
  4. A **Lighting panel** shows:
     - the preview's ambient colour and time-of-day settings (preview-only, see Risks);
     - the **budgets** from `LightingStats` (lights drawn, shadow casters, occluders, passes);
     - validation, such as lights outside the map, shadow layers with no occluders, or a texture
       without a normal map while normal mapping is on.
  5. **Normal map preview:** a toggle draws the normal map instead of the albedo, to check
     alignment.
- **Affected specifications:** F-050 (lighting render path), F-031 (no change).
- **Impacted data and APIs:** scene files only, through the existing components. If ambient or
  global lighting settings should be authored per scene, that is a scene format change to F-046.
  It is an open question, not part of this task.
- **Risks:** `Lighting` needs a GL context and a `World` with the light components. The preview
  builds its own world from the scene document, using engine component classes only.
- **Tests:** `LightGizmoTest` (handle math), `LightingValidationTest`, and a manual side-by-side
  with a lighting demo.
- **Rollout:** editor only.

## Goal
Place and tune lights where they will be seen, with the same shading and shadows as the game.

## Scope
### What the runtime already gives (F-031; read, not changed except decision 1)
- **Components:** `Light` (type `POINT`/`SPOT`, colour, intensity, radius, falloff, angle,
  innerAngle, outerAngle, offset, castShadows, sourceRadius, shadowLayers, priority, height,
  enabled) and `LightOccluder` (shape `BOX`/`POLYGON`/`POLYLINE`/`CIRCLE`, box, points, radius,
  mode, layers, isStatic, enabled). Games register them with `LightingKit.register(registry)`.
- **`Lighting(world, renderer, time, settings)`** + `attach(sprites)`: a render pass builds the
  lightmap; a `LayerContent` in `SpriteRenderSystem` composites it at the start of
  `LightingSettings.compositeLayer` (default `"lighting"`); layers from there on are unlit.
- **`LightingEnvironment`:** ambient colour and intensity, and the sun (`DirectionalLight`).
- **Normal maps:** `setNormalMap(assets, textureId, normalMapId)` and the tileset property
  `normalMap` through `normalMapsFromTilesets(map, assets)`; `LightingSettings.normalMaps` on.
- **`LightingStats`:** lights, visible, drawn, culled, overBudget, shadowed, shadowsOverBudget,
  segmentsTested, shadowQuads, fins, staticSegments, drawCalls, lightmap size, buildMillis.

### 1. Scene lighting block (decision 1, recommended A)
- Scene Settings (F-046) gain an optional `lighting` object. Version stays 1; files without it are
  unchanged and load as before. Keys (all optional):
  ```json
  "lighting": {
    "ambient": "#4a4670ff", "ambientIntensity": 1,
    "sun": { "enabled": false, "color": "#fff2d9ff", "intensity": 0.6, "angle": 225,
             "castShadows": true, "shadowLength": 1, "elevation": 0.6 },
    "normalMaps": true, "bands": 0, "mode": "MULTIPLY", "lightmapScale": 1,
    "compositeLayer": "lighting",
    "normalMapPairs": { "tex.bricks": "tex.bricks_n" }
  }
  ```
- **Runtime (`ember-core`, small and public):** `SceneSettings.lighting()` returns a
  `SceneLighting` or null. `SceneLighting.settings()` gives a new `LightingSettings`;
  `SceneLighting.apply(Lighting, Assets)` sets the environment and the normal-map pairs. The game
  still creates `Lighting` itself (explicit, as today):
  ```java
  SceneLighting sl = loaded.settings().lighting();
  lighting = new Lighting(world, r, time, sl == null ? new LightingSettings() : sl.settings());
  if (sl != null) sl.apply(lighting, assets);
  ```
  Unknown keys inside `lighting` are problems, like the other settings blocks.
- **Editor:** Scene Settings shows a collapsible **Lighting** section (ambient colour picker and
  intensity, sun fields, normal maps on/off, bands, mode, lightmap scale, composite layer, the
  normal-map pairs table). Each change is one undo step (F-048). "Remove lighting block" deletes it.

### 2. Lighting preview in the Scene View (decision 2, recommended A)
- The toolbar gets **Lighting** (off by default; remembered per game in `workspace.json`). Off: the
  current F-050 path, unchanged. On: a second, world-based path draws the same view:
  - `LightingWorld` builds a runtime `World` from the scene document: for each entity, the engine
    components the runtime registers (`Transform`, `Sprite`, `Text`, `Light`, `LightOccluder`),
    prefab fields first and the scene's fields over them (as F-050). Values are set with the
    runtime's field setter, so they mean what they mean in the game. Game components are skipped.
  - The runtime `TileMapRenderer`, `SpriteRenderSystem`, `TextRenderer` and `Lighting` draw into the
    F-050 frame buffer through `PassRenderer`, an editor `Renderer` like `PreviewRenderer` that also
    runs render passes with a `RenderPassContext` (the view camera and the buffer size).
  - The world is rebuilt when the document, the lighting block or the assets change; moving the
    camera only redraws.
  - `u_time` and the clock are still at 0 (F-050 still picture). Flicker and animation are not
    shown.
- **Render layers (decision 3, recommended A):** the preview uses the layers F-050 already
  derives (the map's `renderLayer` properties and `world`, in Tiled order), with the composite
  layer appended at the end if missing. The Lighting panel shows that list and lets you edit it per
  game (kept in `workspace.json`), for games whose code sets other layers.
- **Normal maps:** tileset `normalMap` properties and the block's `normalMapPairs`, exactly as the
  game applies them through decision 1. **Show normals** draws each lit texture's normal map
  instead of the albedo (the runtime's normal batch swap), to check alignment.
- **Shadows** toggle: preview-only, turns `castShadows` off for every light in the preview world.

### 3. Gizmos and handles (decision 4, recommended A)
- Drawn on top of the view with the ImGui draw list, for every entity with a `Light` or
  `LightOccluder` (selected: bright; others: dim; toggle **Light gizmos** in the toolbar):
  - point light: a circle at `radius`, a small circle at `sourceRadius`, a handle on the circle;
  - spot light: the `outerAngle` cone edges to `radius`, the `innerAngle` edges dashed, a direction
    handle at the tip and two angle handles;
  - occluders: the outline in world space (box, circle, polygon, polyline) after the entity's
    rotation; box corner handles and a circle radius handle.
- Dragging a handle of the selected entity edits the field (`radius`, `angle`, `innerAngle`,
  `outerAngle`, `box`, `LightOccluder.radius`). One drag is one undo step (merge key per entity and
  field, as F-050's move). `Ctrl` snaps radius to 0.25 units and angles to 5 degrees.
- Polygon and polyline points are shown, and edited in the Inspector (no vertex dragging).
- Built-in demos (`demo-*`): handles can be dragged, nothing is saved (the demo editing rule).

### 4. Add Light / Add Occluder
- **Scene › Add Light** and **Add Occluder** (also toolbar buttons in the Scene View): a new
  entity "Light" (or "Occluder") at the view centre with `Transform` and the component at the
  runtime defaults (point light, radius 4; box occluder 1×1), selected, one undo step.
- Off, with the tooltip "Lighting is not set up in this game: register LightingKit (see the
  lighting chapter)", when the game's component schema has no `Light`/`LightOccluder`.

### 5. Lighting panel
- A tab beside Problems: **Budgets** from `LightingStats` after the last preview frame (with the
  note "one frame at the view size; the game's resolution may differ"), the preview layers, and
  the **validation** list. Validation messages also go to Problems, with the entity's name.
- **Validation rules (`LightingValidation`):**
  1. A light whose circle (position + offset, radius) does not touch the map: "outside the map".
  2. A shadow-casting light whose `shadowLayers` share no bit with any occluder's `layers` (and the
     map has no occluder tile shapes): "casts no shadows: no occluder on its layers".
  3. A spot light with `innerAngle > outerAngle`, or `radius <= 0`, or intensity outside 0..4.
  4. A bad occluder: polygon with fewer than 3 points, polyline fewer than 2, box with zero size,
     circle radius <= 0 (the runtime would warn once and skip it).
  5. Normal maps on and a texture drawn in a lit layer without a normal map (one line listing the
     textures).
  6. More lights or shadowed lights in the view than `maxLights` / `maxShadowedLights`.
  7. The composite layer is not among the preview layers.
- If the lighting pass fails (driver shader error, missing layer), Lighting turns off with the
  reason in the panel and Problems; the plain view stays.

### 6. Demo (decision 5, recommended A)
- New feature demo `demos/demo-lighting` (made with `newGame`): a small dark room map with a
  tileset that has a normal map (`normalMap` tileset property), a scene file with three point
  lights, a spot light, box, circle and polyline occluders and a `lighting` block, and
  `MainScene` code that creates `Lighting` from the block. Existing demos stay unchanged.

## Non-goals
- No new lighting features in the runtime; only the scene `lighting` block (decision 1).
- No `SkyLighting`, climate or time-of-day editing (decision 6); the sun is the block's fixed values.
- No animated preview (flicker, moving lights); the Scene View stays a still picture.
- No light baking, no per-tile light editing, no occluder vertex dragging.
- `demo-climate`, `demo-tile-shapes` and the other demos create lighting in code; their Scene View
  preview shows their lights only where the scene file or its prefabs hold them.

## User-facing behaviour
- Open `demo-lighting`, Scene View, press **Lighting**: the room darkens to the ambient colour; the
  lights, shadows and normal-mapped bricks appear as in the game (F5).
- Select the spot light: its cone and handles show; drag the tip to turn it; `Ctrl+Z` turns it back.
- Scene › Add Light: "Light" appears at the view centre; drag its ring to resize it; the Inspector
  shows the new radius.
- Lighting panel: "drawn 4, shadowed 4, draw calls 7, 1.2 ms" and, after moving a light far out,
  "Light 'Lamp 3' is outside the map".

## API sketch
```java
// ember-core, dev.ember2d.data (decision 1)
public final class SceneSettings { /* existing */ public SceneLighting lighting(); }   // null without a block
// ember-core, dev.ember2d.light (decision 1)
public final class SceneLighting {
    public static SceneLighting parse(JsonValue block, String where, List<String> problems);
    public LightingSettings settings();                  // a new instance each call
    public LightingEnvironment environment();            // ambient and sun as written
    public Map<String, String> normalMapPairs();         // texture ID -> normal map ID, in file order
    public void apply(Lighting lighting, Assets assets); // environment + pairs
}

// tools/editor, dev.ember2d.editor.lighting
public record SceneLightingDocument(String ambient, float ambientIntensity, SunDocument sun,
        boolean normalMaps, int bands, String mode, float lightmapScale, String compositeLayer,
        Map<String, String> normalMapPairs, Map<String, JsonValue> extra) {
    static SceneLightingDocument parse(JsonValue block);  String toJson();   // order kept, unknown keys kept
}
public final class LightingWorld implements Disposable {          // the preview world
    public void rebuild(EcsSceneDocument doc, ComponentSchemaDocument schema, Assets assets, PrefabSource prefabs);
    public World world();  public List<String> problems();
}
public final class PassRenderer implements Renderer { /* PreviewRenderer + addPass/removePass and running passes */ }
public final class LightingPreview implements Disposable {
    public LightingPreview(Path assetsDir);
    public void render(FrameBuffer target, OrthographicCamera view, LightingPreviewOptions options);
    public LightingStats stats();  public String failure();       // null when it drew
}
public record LightingPreviewOptions(boolean shadows, boolean showNormals, List<String> layers) { }
public final class LightGizmo {                                    // pure maths, no GL
    static float radiusFromHandle(Vector2 centre, Vector2 handle);
    static float angleFromHandle(Vector2 centre, Vector2 handle);   // degrees, 0 right, 90 up
    static float halfAngleFromHandle(Vector2 centre, float direction, Vector2 handle);
    static List<Handle> handles(Light light, Vector2 position, float rotation);
    static List<Handle> handles(LightOccluder occluder, Vector2 position, float rotation);
    static Handle hit(List<Handle> handles, Vector2 world, float pickRadius);
    record Handle(String field, Vector2 position) { }
}
public final class LightingValidation {
    static List<LightingProblem> check(List<LightEntity> lights, List<OccluderEntity> occluders,
            Rectangle mapBounds, boolean mapHasTileOccluders, LightingSettings settings,
            Set<String> texturesWithoutNormals, List<String> layers);
}
public record LightingProblem(String entityId, String entityName, String message) { }
public final class LightingPanel { /* budgets, layers, validation */ }
```

## Data model
- Scene file: the optional `settings.lighting` object above (decision 1). Written by the editor in
  the key order shown; unknown keys inside it kept. Colours as `"#rrggbbaa"`.
- Light and occluder data: the existing `Light` and `LightOccluder` component payloads.
- `workspace.json`, per game (editor only): `sceneViewLighting` (bool), `lightGizmos` (bool),
  `lightingLayers` (list of names, only when changed from the derived list).

## Dependencies
- None new.

## Lifecycle/resource ownership
- `LightingPreview` owns its `World`, `SpriteRenderSystem`, `TextRenderer`, `TileMapRenderer`,
  `Lighting` and `PassRenderer`; it is created when Lighting is first turned on and disposed when
  the Scene View closes, the game changes or Lighting is turned off.
- Assets come from the Scene View's `FolderAssets` (shared; not disposed by the preview).

## Error handling
- Lighting pass exceptions are caught once per rebuild: Lighting turns off with the reason, logged
  (F-069) with the stack trace; the plain view keeps drawing.
- A bad `lighting` block: the parse problems show in Problems and in Scene Settings; the preview
  uses the defaults for the bad keys; the file is still saved with the unknown keys kept.
- A component payload the runtime field setter rejects: that entity is skipped in the preview with
  a problem naming the entity and field.

## Performance considerations
- The preview world is rebuilt only when the document or assets change (generation counters), not
  per frame; a scene of 500 entities and 100 lights rebuilds in under 50 ms (checked in a test with
  a timing log, not asserted).
- Drawing happens only when the view, the world or the options change (F-050's draw key).
- Budgets are one frame at the view size; the panel says so.

## Worked example
1. `./gradlew :tools:editor:run`, open `demo-lighting`, Scene View, press **Lighting**.
2. Compare with F5: same ambient, lights, shadows and bricks for the same camera.
3. Select "Spot", drag the tip handle 45 degrees up, `Ctrl+Z`.
4. In a game made with New Game and `LightingKit.register`: Scene › Add Light twice, Add Occluder,
   drag the ring to radius 6, set ambient to `#30304aff` in Scene Settings › Lighting, save, F5.

## Acceptance criteria
- Lighting on matches the game for the same camera on `demo-lighting` (editor `--screenshot` with
  the Scene View lit and the game's `ember.screenshotAt` shot, compared by eye; both in the
  implementation notes).
- Handles edit fields as single undo steps; built-in demos never save.
- Budgets and all seven validation rules show, in the panel and in Problems.
- The scene `lighting` block round-trips byte for byte when unchanged; files without it are
  unchanged by the editor and the runtime.
- The editor, `ember-core` and demo tests, `verifyModuleDependencies`,
  `:ember-android:assembleRelease` and the demo's Android build pass.

## Tests
- `ember-core`: `SceneLightingTest` (parse, defaults, problems for bad keys and values, `apply` sets
  the environment and pairs, headless); `SceneSpawnerTest` additions (a block, no block).
- Editor: `SceneLightingDocumentTest` (round trip, key order, unknown keys), `LightGizmoTest`
  (radius, direction and half-angle handles; rotation and offset; hit testing), `LightingValidationTest`
  (each rule, and no false positives on `demo-lighting`), `LightingWorldTest` (headless: prefab +
  scene fields, game components skipped, bad payloads reported), `PassRendererTest` (passes run in
  order, removal), Scene Settings draw test with the Lighting section.
- Demo: `demo-lighting` smoke test (scene loads headless, lights and occluders spawn, the block
  parses, every normal map pair is in the manifest).
- GL check: an editor `--screenshot` run with `--scene-view-lighting` and a game screenshot run.
- Manual (listed as not run): handle feel, normal-map alignment by eye, Android device run.

## Risks/open questions — decisions for approval
1. **Authored scene lighting.**
   - Option A (**recommended**): the optional `settings.lighting` block with `SceneLighting` in
     `ember-core` (public, documented, tested). The editor saves what the preview shows, and the
     game applies the same values with two lines, so the side-by-side matches.
   - Option B: no runtime change; ambient, sun and normal-map pairs are preview-only settings in
     `workspace.json`. The preview can drift from the game's code.
2. **Render path.**
   - Option A (**recommended**): a second, world-based path used only while Lighting is on, built
     from runtime classes; the F-050 path stays as it is.
   - Option B: move the whole Scene View to the world-based path (one path, larger change to F-050,
     more risk to its picking and overlays).
3. **Render layers for the preview.**
   - Option A (**recommended**): the F-050 derived list plus the composite layer at the end,
     editable per game in the Lighting panel.
   - Option B: add a `layers` list to the scene `lighting` block (a game-wide code setting stored
     per scene).
4. **Handle scope.**
   - Option A (**recommended**): radius, spot direction and angles, box corners, circle radius;
     polygon/polyline points shown only.
   - Option B: also drag, add and remove polygon points.
5. **Demo.**
   - Option A (**recommended**): new feature demo `demos/demo-lighting`.
   - Option B: no demo; the guide uses a game made with New Game.
6. **Sun and time of day.**
   - Option A (**recommended**): the sun's fixed values from the block only; no time-of-day slider.
   - Option B: a preview-only time-of-day slider driving `SkyLighting` (F-039).

## Implementation notes (I-1363, 2026-12-08)
Where the code differs from the API sketch above:
- **The block's data is `dev.ember2d.data.SceneLightingData`,** not `SceneLighting`: architecture rule 4b lets
  no engine package but `app` depend on `ember.light`, so `SceneSettings.lighting()` returns plain values (`mode`
  as a string checked against `MULTIPLY`/`MULTIPLY_2X`). `dev.ember2d.light.SceneLighting` is a static helper:
  `settings(block)`, `environment(block, env)` and `apply(block, lighting, assets)`; a null block means the
  defaults. Both are `@PublicApi`.
- **Unknown keys in the lighting block are refused, not kept.** The runtime reports them as problems; the editor
  refuses to open the scene with a message naming the key, as it already does for unknown keys in `camera` and
  `music`. Unchanged files round-trip with the same values and key order (the store re-encodes the whole file, as
  for every scene).
- **Editor types:** `SceneLightingDocument` is a record of nullable values (null = not written, the runtime
  default) with a nested `Sun`; `LightingWorld.build(document, prefabComponents, listed)` is a static factory
  (a runtime `World` cannot remove systems, so each rebuild is a new world); `LightingPreview.prepare(key,
  worlds, options, layers, ...)` rebuilds only when the key (document, schema, asset version, options, layers,
  pixels per unit) changes; `LightingPreview.Options(shadows, showNormals)` has no layers (they are an argument).
- **Gizmo maths is `LightGizmos`,** not `LightGizmo`: gizmo shapes come from the preview world, handles are
  `RADIUS`, `OUTER`, `INNER`, `BOX_CORNER`, `CIRCLE_RADIUS`. A spotlight's tip handle sets `radius` and `angle`
  together ("drag the tip to turn it"). A drag writes the field into the entity's scene payload, adding the
  component as an override when it only comes from the prefab; the merge key is entity + handle.
- **Show normals** swaps each texture for its normal map in a `SpriteBatch` subclass and turns the lighting
  environment off for that picture.
- **Preview layers:** the composite layer is added last when the list lacks it, so with the derived list every
  layer is lit; rule 7 says so and points to the panel's layer field. Rule 5 only counts textures drawn in layers
  before the composite layer.
- **Add Light / Add Occluder** write the component as `{}` (the runtime defaults) at the view centre snapped to
  0.25 units; the tooltip when the schema lacks them is the spec's text.
- **`EditorMain --scene-view-lighting`** (with `--screenshot`) turns the lit preview on, waits for running tasks
  (the component schema) and writes `scene-view-lit.png` with the Scene View in front.
- **Scene View Home** now waits until the panel is at least 32 px in each direction; the lit screenshot run showed
  that a first frame before docking set the furthest zoom.
- **`workspace.json`** keeps `sceneViewLighting` per game root as `{ "sceneViewLighting", "lightGizmos",
  "lightingLayers" }`.
- **GL check (2026-12-08):** the game (`ember.screenshotAt`) and the editor's lit Scene View of `demo-lighting`
  show the same ambient, coloured lights, crate shadow and normal-mapped floor; the editor run also showed the
  cones, radii and occluder outlines. Both pictures were compared by eye, not by pixels.

