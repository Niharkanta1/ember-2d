# F-050 — Editor Scene Preview with Parallax

- Status: Ready (approved 2026-12-07; I-1345)
- Phase: 7
- Module / package: `tools/editor`
- Depends on: ADR-027, F-004 (rendering, camera, parallax), F-009 (TileMap, TileMapRenderer), F-045,
  F-046, F-048, F-049 (optional: prefab defaults)
- Tasks: I-1345 (sixth Phase C slice)

## Change request
- **Motivation:**
  - The Phase C gate asks to "run the preview" and to preview "relative camera movement" of
    parallax layers. Today the editor shows a scene only as a list (F-042), and the map layers'
    parallax only as a read-only table (F-046).
  - Positions must be typed as numbers. Seeing the scene means pressing Play (F-047).
- **Requirement change:**
  1. A **Scene View** panel draws the open scene with Ember2D's own renderer: the map with its
     layers and parallax, and the entities' sprites and texts at their positions.
  2. **Panning and zooming** the view moves parallax layers exactly as the game camera would.
  3. **Clicking** an entity selects it. **Dragging** a selected entity moves it, as an undoable
     Position edit.
  4. The scene camera start, zoom and bounds (F-046) are drawn as overlays.
- **Affected specifications:** F-044 (default layout gets a Scene View tab in the centre), F-046
  (camera overlay), F-048 (drag is one undo step).
- **Impacted data and APIs:** none outside the editor. No format change, and no new public
  ember-core API (see Risks).
- **Risks:** the editor process now loads game textures and maps into GL. Disposal and GL errors
  must not crash the editor.
- **Tests:** `SceneViewCameraTest`, `ScenePickerTest`, `PreviewSceneBuilderTest` (headless), and a
  manual smoke test on two demos.
- **Rollout:** editor only.

## Goal
See the scene as the game draws it while editing, including parallax, and place entities by
dragging them.

## Scope
- **`SceneViewPanel`** (new class; `EditorApplication` only hosts it):
  - It renders into a libGDX `FrameBuffer` sized to the panel and shows it with `ImGui.image`.
  - It re-creates the buffer on resize.
- **`PreviewScene`** builds a disposable preview from the open `EcsSceneDocument` and the game's
  assets directory:
  - **Map:** loaded with the same `TileMap` loader and `TileMapRenderer` the runtime uses, so
    parallax factors, layer order and tile animation match.
  - **Entities:** only engine components are drawn. These are `Transform`, `Sprite` (texture or
    atlas region, flip, origin, tint) and `Text`.
    - A prefab entity uses the prefab's payloads from the component schema (F-049) when it is
      available, plus the scene's overrides.
    - An entity with nothing drawable, or with only game components, is drawn as a marker (a small
      cross and its name).
  - **Assets:** resolved through the game's `core/assets/manifest.json`, read from disk, with the
    same ids as the runtime. Missing assets draw a magenta placeholder and add a problem.
  - **Not running:** systems, animation playback, particles, lights, post-processing and game code
    are not run or loaded. The preview is a still picture of the authored state.
- **Camera:**
  - The view has its own editor camera. It starts from Scene Settings `camera.position` and `zoom`,
    or from the map centre.
  - Controls: middle-drag or Space+drag pans, the wheel zooms around the cursor, `F` frames the
    selection, and `Home` returns to the scene camera start.
  - Parallax layers move with the editor camera through `TileMapRenderer`, the same code the game
    camera drives.
- **Overlays**, each toggled from a small toolbar:
  - the virtual-resolution frame at the scene camera start;
  - the camera bounds (`"map"` or the custom rectangle);
  - a grid at the map's tile size;
  - entity markers.
- **Selection and moving:**
  - A click picks the top-most entity under the cursor. Sprites are hit by their drawn bounds, and
    markers by a fixed screen-size box.
  - The pick sets the World/Inspector selection. Dragging the selected entity updates `position`
    through `applyEdit(…, "Move Entity", "position:<id>")`, so one drag is one undo step.
  - Holding `Ctrl` snaps the position to the grid.
- **Refresh:** the preview rebuilds when the document changes, when the scene is reopened, and
  from a Refresh button. Changed texture files are picked up on Refresh. File watching is left for
  a later task.
- **Read-only demos:** the view, panning and selection work; dragging is disabled.

## Non-goals
- No game systems, scripts or custom render code in the editor. A WYSIWYG game runtime is not the
  goal; Play (F-047) is.
- No editing of map tiles (F-056), lights (F-060) or particles (F-061) here.
- No rotation or scale handles. `Transform` rotation and scale are drawn but edited in the
  Inspector.
- No change to how the game camera follows the player.

## User-facing behaviour
- **Opening `demo-scene-settings`:** the Scene View shows the map with its background layers. The
  bounds rectangle matches the map. Entity sprites sit where the game places them.
- **Panning right:** a background layer with parallax 0.5 moves at half the speed of the ground
  layer, as in the game.
- **Clicking** the sign selects it in the World panel and the Inspector. Dragging it on a
  generated game changes Position live; one `Ctrl+Z` puts it back.
- **A missing texture** shows a magenta box at the entity, and Problems shows the missing asset
  id.

## API sketch
```java
// tools/editor (package-private)
final class SceneViewPanel implements Disposable {
    void draw(EcsSceneDocument document, SceneSettingsDocument settings, Selection selection,
              boolean readOnly, Consumer<SceneEdit> edits);   // ImGui + FrameBuffer
    void rebuild(Path gameAssets, EcsSceneDocument document, ComponentSchemaDocument schema);
    void dispose();
}

final class SceneViewCamera {          // pure math, tested headless
    void pan(float screenDx, float screenDy);
    void zoomAt(float wheel, float screenX, float screenY);
    Vector2 screenToWorld(float x, float y);
    void frame(Rectangle worldBounds);
}

final class PreviewSceneBuilder {      // document + schema -> drawable list, no GL; tested headless
    static List<PreviewItem> build(EcsSceneDocument document, ComponentSchemaDocument schema,
                                   Consumer<String> problems);
}
record PreviewItem(String entityId, float x, float y, String textureOrRegion, String text, ...) { }

final class ScenePicker {              // tested headless
    static String pick(List<PreviewItem> items, Vector2 world, float markerWorldSize);
}

record SceneEdit(String entityId, float x, float y) { }
```
All drawing uses existing `ember-core` and libGDX types (`TileMap`, `TileMapRenderer`,
`SpriteBatch`, `BitmapFont`). If a needed runtime class is not public, the implementation stops
and asks rather than widening the API without approval.

## Data model
No file changes. The preview reads `manifest.json`, the scene file being edited (in memory), the
map file named by Scene Settings, and the textures, atlases and fonts referenced by sprites and
texts.

## Dependencies
None new: libGDX and ember-core are already on the editor classpath through `ember-desktop`.

## Lifecycle/resource ownership
- `SceneViewPanel` owns its `FrameBuffer`, `SpriteBatch`, fonts, and the textures and map loaded
  for the preview.
- It disposes all of them on rebuild, on scene close, on game switch and on editor exit.
- The tests check that after `dispose()` nothing stays loaded.

## Error handling
- A map, atlas or texture that fails to load gives a problem with the file and the reason. The
  rest of the scene still draws.
- An exception while drawing a frame turns the view off with "Preview stopped: <reason> —
  Refresh". The editor keeps running.

## Performance considerations
- The view is redrawn only when the camera, document, selection or panel size changes, not every
  frame.
- Textures are loaded once per rebuild. Large maps use the runtime's own culling in
  `TileMapRenderer`.

## Worked example
1. Open `demo-scene-settings` (read-only). The Scene View shows the map and entities.
2. Pan left and right and watch the parallax layers. Toggle Bounds and see the map rectangle.
3. Open a generated game with a scene, select its title entity by clicking it, and drag it 3
   tiles right with `Ctrl` held. The Inspector shows the new position.
4. `Ctrl+Z` moves it back. Save and press F5: the game shows the entity where the preview did.

## Acceptance criteria
- The map, its layer order and parallax factors look the same in the Scene View and in the game
  at the same camera position (manual check on `demo-scene-settings` and one more map demo).
- Sprites and texts appear at the positions the runtime uses. Markers show the other entities.
- Click selects, drag moves, `Ctrl` snaps, and one drag is one undo step. Read-only scenes cannot
  be dragged.
- Missing assets are reported and do not crash. Every GL resource is disposed on close.
- The editor test suite, `verifyModuleDependencies` and `:ember-android:assembleRelease` pass.

## Tests
- `SceneViewCameraTest`: pan, zoom around the cursor, screen↔world round trip, frame bounds.
- `PreviewSceneBuilderTest`:
  - inline and prefab entities with overrides;
  - markers for non-drawable entities;
  - missing asset ids reported.
- `ScenePickerTest`: top-most wins, markers are picked by screen size, empty space selects nothing.
- Manual:
  - the worked example;
  - resizing the panel;
  - switching games twice (no leaked textures in the GL debug log);
  - a demo with an atlas.

## Risks/open questions
- **Runtime classes the preview needs** (`TileMapRenderer`, the sprite drawing code) may need a
  small public constructor or method to be used outside a running `Scene`. This is found during
  implementation. Any new public ember-core API is listed back to you before it is added.
- **Exact sprite drawing:** the preview re-implements only the sprite/text drawing path, which
  could drift from the runtime's render system. Alternative: run the real render system on an
  offline `World` built from the scene. That needs the game's component classes, which the editor
  does not load. Recommendation: the simple path now; revisit if drift shows up.
- **Lighting and post effects** are not in the preview; F-059 and F-060 add their own previews.

