# F-060 — Editor Lighting Placement and Preview

- Status: Draft (awaiting approval; I-1363)
- Phase: 7 (editor Phase F)
- Module / package: `tools/editor`
- Depends on: ADR-027, F-031 (lighting: `Light`, `LightOccluder`, `Lighting`, normal maps), F-049
  (typed fields), F-050 (Scene View), F-051 (live budgets, optional)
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
- **Preview path:**
  - The preview creates a headless-style `World`, adds `Transform`, `Light`, `LightOccluder` and
    `Sprite` from the scene document's payloads (engine components only), and runs the runtime
    `Lighting` render into the F-050 FrameBuffer.
  - Game components are ignored, as in F-050.
- **Normal maps:** attached with the runtime calls (`setNormalMap`, `normalMapsFromTilesets`), as
  the game's code or the tileset properties do.
  - The game's code-based attachments cannot be seen by the editor, so tileset properties are
    applied automatically. A Lighting panel table lets the user list texture → normal map pairs for
    the preview, kept in the workspace state.
- **Gizmos and handles:** pure math in `LightGizmo`, with ImGui draw-list rendering on top of the
  view.
- **Budgets:** from `LightingStats` after each preview frame.
- **Validation:** as listed. Messages go to Problems with the entity.

## Non-goals
- No new lighting features or settings in the runtime.
- No authored ambient or time-of-day in scene files (open question).
- No `SkyLighting` or climate editing (F-039 has its own dev panel).

## User-facing behaviour
- **Toggle Lighting** on a lighting demo: the view darkens to ambient light, and the lights and
  shadows appear as in the game. Dragging a point light moves its glow, and shadows follow.
- **Add Light:** a new entity "Light" with `Transform` and `Light` appears at the view centre and
  is selected. The radius handle resizes it.

## API sketch
```java
final class LightGizmo { static float radiusFromHandle(Vector2 light, Vector2 handle); static float[] coneFromHandles(...); static boolean hitHandle(...); }
final class LightingPreview implements Disposable { void rebuild(EcsSceneDocument doc, Path assetsDir, Map<String,String> normalMaps); void render(FrameBuffer target, OrthographicCamera camera, LightingPreviewSettings settings); LightingStats stats(); }
record LightingPreviewSettings(Color ambient, boolean shadows, boolean normalMaps, boolean showNormals) { }
final class LightingValidation { static List<String> check(EcsSceneDocument doc, MapInfo map, Set<String> texturesWithNormals); }
```

## Data model
- Scene files only, through the `Light` and `LightOccluder` component payloads (F-031 fields).
- Preview-only settings (ambient and the normal-map pairs) are stored in the editor workspace,
  never in game files.

## Dependencies
None new.

## Lifecycle/resource ownership
`LightingPreview` owns its `Lighting` instance, world and buffers, and disposes them with the
Scene View.

## Error handling
- If the lighting pass fails (for example shader compile failure on the driver), Lighting turns
  off with the reason. The plain preview stays.

## Performance considerations
- The preview redraws on change.
- Budgets are those of one frame at the view size; this is stated in the panel, because game
  resolution may differ.

## Worked example
1. Open a demo with lights (read-only). Toggle Lighting, compare with F5, and note the budgets.
2. In a generated game with `Light` registered, add two lights and an occluder box, tune the radius
   with handles, undo once, save, and press F5.

## Acceptance criteria
- With Lighting on, the view matches the game for the same camera (manual side-by-side on one
  lighting demo, screenshots in the implementation notes).
- Handles edit fields undoably.
- Budgets and validation messages show.
- Read-only scenes cannot be changed.
- The editor tests, `verifyModuleDependencies` and `:ember-android:assembleRelease` pass.

## Tests
- `LightGizmoTest`: handle maths for radius and cone.
- `LightingValidationTest`: each rule.
- Manual: the worked example.

## Risks/open questions
- **Authored scene lighting** (ambient colour, shadows on or off per scene): adding a `lighting`
  block to Scene Settings (F-046) would let the editor save it and `SceneLoader` apply it. That is a
  runtime format change; approve it as part of this task or as a separate one?
- **`Light` registration:** if a game has not registered the lighting components, the Add buttons
  are disabled with "Lighting is not set up in this game (see guide chapter on lighting)".
- **Depends on F-050** reaching a world-based render path. If F-050 keeps its simple sprite path,
  this task adds the world-based path only for the lighting preview.
